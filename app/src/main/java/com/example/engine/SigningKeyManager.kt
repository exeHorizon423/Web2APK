package com.example.engine

import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class SigningCredentials(
    val privateKey: PrivateKey,
    val certificate: X509Certificate,
    val info: SigningCertificateInfo,
)

/**
 * Manages the on-device RSA-2048 signing keypair stored in PKCS#12 format
 * and produces PKCS#7 SignedData blocks for APK v1 JAR signatures.
 */
object SigningKeyManager {

    private const val KEYSTORE_FILENAME = "web2apk_signing.p12"
    private const val KEY_ALIAS = "web2apk"
    private val KEYSTORE_PASS = "web2apk_local_store".toCharArray()

    private const val OID_SHA256_WITH_RSA = "1.2.840.113549.1.1.11"
    private const val OID_RSA_ENCRYPTION = "1.2.840.113549.1.1.1"
    private const val OID_SHA256 = "2.16.840.1.101.3.4.2.1"
    private const val OID_DATA = "1.2.840.113549.1.7.1"
    private const val OID_SIGNED_DATA = "1.2.840.113549.1.7.2"
    private const val OID_COMMON_NAME = "2.5.4.3"
    private const val OID_ORGANIZATION = "2.5.4.10"
    private const val OID_COUNTRY = "2.5.4.6"

    fun getOrCreateCredentials(
        filesDir: File,
        commonName: String = "Web2APK Builder",
        organization: String = "On-Device Studio",
        country: String = "US",
    ): SigningCredentials {
        val keystoreFile = File(filesDir, KEYSTORE_FILENAME)
        if (keystoreFile.exists()) {
            try {
                val ks = KeyStore.getInstance("PKCS12")
                FileInputStream(keystoreFile).use { ks.load(it, KEYSTORE_PASS) }
                val key = ks.getKey(KEY_ALIAS, KEYSTORE_PASS) as? PrivateKey
                val cert = ks.getCertificate(KEY_ALIAS) as? X509Certificate
                if (key != null && cert != null) {
                    return SigningCredentials(key, cert, extractInfo(cert))
                }
            } catch (_: Exception) {
                // Regenerate if corrupted
            }
        }
        return regenerateCredentials(filesDir, commonName, organization, country)
    }

    fun regenerateCredentials(
        filesDir: File,
        commonName: String = "Web2APK Builder",
        organization: String = "On-Device Studio",
        country: String = "US",
    ): SigningCredentials {
        val keyGen = KeyPairGenerator.getInstance("RSA")
        keyGen.initialize(2048, SecureRandom())
        val keyPair = keyGen.generateKeyPair()

        val now = Date()
        val years25 = Date(now.time + 25L * 365L * 24L * 3600L * 1000L)
        val cert = createSelfSignedCertificate(
            keyPair = keyPair,
            commonName = commonName.ifBlank { "Web2APK Builder" },
            organization = organization.ifBlank { "On-Device Studio" },
            country = country.take(2).uppercase(Locale.US).ifBlank { "US" },
            notBefore = now,
            notAfter = years25,
        )

        val ks = KeyStore.getInstance("PKCS12")
        ks.load(null, null)
        ks.setKeyEntry(KEY_ALIAS, keyPair.private, KEYSTORE_PASS, arrayOf(cert))
        filesDir.mkdirs()
        val keystoreFile = File(filesDir, KEYSTORE_FILENAME)
        FileOutputStream(keystoreFile).use { ks.store(it, KEYSTORE_PASS) }

        return SigningCredentials(keyPair.private, cert, extractInfo(cert))
    }

    fun extractInfo(cert: X509Certificate): SigningCertificateInfo {
        val encoded = cert.encoded
        val sha256 = MessageDigest.getInstance("SHA-256").digest(encoded)
            .joinToString(":") { "%02X".format(it) }
        val sha1 = MessageDigest.getInstance("SHA-1").digest(encoded)
            .joinToString(":") { "%02X".format(it) }

        val dn = cert.subjectX500Principal.name
        val cn = parseDnField(dn, "CN") ?: "Web2APK Builder"
        val org = parseDnField(dn, "O") ?: "On-Device Studio"
        val c = parseDnField(dn, "C") ?: "US"

        return SigningCertificateInfo(
            commonName = cn,
            organization = org,
            country = c,
            sha256Fingerprint = sha256,
            sha1Fingerprint = sha1,
            validUntilMillis = cert.notAfter.time,
        )
    }

    private fun parseDnField(dn: String, key: String): String? {
        val prefix = "$key="
        return dn.split(",")
            .map { it.trim() }
            .firstOrNull { it.startsWith(prefix, ignoreCase = true) }
            ?.substring(prefix.length)
            ?.trim()
    }

    private fun createSelfSignedCertificate(
        keyPair: java.security.KeyPair,
        commonName: String,
        organization: String,
        country: String,
        notBefore: Date,
        notAfter: Date,
    ): X509Certificate {
        val serial = BigInteger(63, SecureRandom()).abs().max(BigInteger.ONE)

        val nameSeq = DerEncoder.sequence(
            DerEncoder.set(
                DerEncoder.sequence(DerEncoder.oid(OID_COMMON_NAME), DerEncoder.utf8String(commonName))
            ),
            DerEncoder.set(
                DerEncoder.sequence(DerEncoder.oid(OID_ORGANIZATION), DerEncoder.utf8String(organization))
            ),
            DerEncoder.set(
                DerEncoder.sequence(DerEncoder.oid(OID_COUNTRY), DerEncoder.printableString(country))
            ),
        )

        val sigAlgId = DerEncoder.sequence(
            DerEncoder.oid(OID_SHA256_WITH_RSA),
            DerEncoder.nullValue(),
        )

        val validity = DerEncoder.sequence(
            formatAsn1Time(notBefore),
            formatAsn1Time(notAfter),
        )

        // SubjectPublicKeyInfo is already DER-encoded by Java KeyPair.public.encoded
        val spki = keyPair.public.encoded

        val tbsCert = DerEncoder.sequence(
            DerEncoder.explicitTag(0, DerEncoder.integer(2)), // v3
            DerEncoder.integer(serial),
            sigAlgId,
            nameSeq, // issuer
            validity,
            nameSeq, // subject
            spki,
        )

        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(keyPair.private)
        signer.update(tbsCert)
        val sigBytes = signer.sign()

        val certDer = DerEncoder.sequence(
            tbsCert,
            sigAlgId,
            DerEncoder.bitString(sigBytes),
        )

        val factory = CertificateFactory.getInstance("X.509")
        return factory.generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
    }

    private fun formatAsn1Time(date: Date): ByteArray {
        val cal = java.util.Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.time = date
        val year = cal.get(java.util.Calendar.YEAR)
        return if (year in 1950..2049) {
            val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            DerEncoder.utcTime(fmt.format(date))
        } else {
            val fmt = SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            DerEncoder.generalizedTime(fmt.format(date))
        }
    }

    /**
     * Builds a PKCS#7 ContentInfo wrapping SignedData (CERT.RSA) for JAR v1 signing.
     */
    fun createPkcs7SignatureBlock(
        signatureFileBytes: ByteArray,
        credentials: SigningCredentials,
    ): ByteArray {
        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(credentials.privateKey)
        signer.update(signatureFileBytes)
        val sigBytes = signer.sign()

        val certEncoded = credentials.certificate.encoded
        val certFactory = CertificateFactory.getInstance("X.509")
        val parsedCert = certFactory.generateCertificate(ByteArrayInputStream(certEncoded)) as X509Certificate

        // Extract exact Issuer DER bytes and SerialNumber from X509Certificate TBS
        val issuerDer = parsedCert.issuerX500Principal.encoded
        val serialInt = DerEncoder.integer(parsedCert.serialNumber)
        val issuerAndSerial = DerEncoder.sequence(issuerDer, serialInt)

        val sha256AlgId = DerEncoder.sequence(
            DerEncoder.oid(OID_SHA256),
            DerEncoder.nullValue(),
        )
        val rsaAlgId = DerEncoder.sequence(
            DerEncoder.oid(OID_RSA_ENCRYPTION),
            DerEncoder.nullValue(),
        )

        val signerInfo = DerEncoder.sequence(
            DerEncoder.integer(1), // version
            issuerAndSerial,
            sha256AlgId,
            rsaAlgId,
            DerEncoder.octetString(sigBytes),
        )

        val signedData = DerEncoder.sequence(
            DerEncoder.integer(1), // version
            DerEncoder.set(sha256AlgId), // digestAlgorithms
            DerEncoder.sequence(DerEncoder.oid(OID_DATA)), // contentInfo (detached)
            DerEncoder.explicitTag(0, certEncoded), // certificates
            DerEncoder.set(signerInfo), // signerInfos
        )

        return DerEncoder.sequence(
            DerEncoder.oid(OID_SIGNED_DATA),
            DerEncoder.explicitTag(0, signedData),
        )
    }
}
