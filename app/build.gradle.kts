import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.web2apk.kxmpzq"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Compile the standalone WebAppActivity runtime template into assets/apk_template/classes.dex
val sdkDirectoryProvider = androidComponents.sdkComponents.sdkDirectory

val compileWebRuntimeDex by tasks.registering {
  val templateSource = file("src/template/java/com/web2apk/runtime/WebAppActivity.java")
  val classesOutDir = layout.buildDirectory.dir("intermediates/web_runtime_classes")
  val dexOutDir = file("src/main/assets/apk_template")
  val dexOutFile = file("src/main/assets/apk_template/classes.dex")
  val sdkDirProp = sdkDirectoryProvider

  inputs.file(templateSource)
  outputs.file(dexOutFile)

  doLast {
    val sdkDir = sdkDirProp.get().asFile
    val platformsDir = File(sdkDir, "platforms")
    val androidJar = platformsDir.listFiles()
      ?.filter { it.isDirectory && File(it, "android.jar").exists() }
      ?.sortedByDescending { it.name }
      ?.firstOrNull()
      ?.let { File(it, "android.jar") }
      ?: error("No android.jar found in ${platformsDir.absolutePath}")

    val buildToolsDir = File(sdkDir, "build-tools")
    val isWindows = System.getProperty("os.name").lowercase().contains("win")
    val d8Name = if (isWindows) "d8.bat" else "d8"
    val d8Executable = buildToolsDir.listFiles()
      ?.filter { it.isDirectory && File(it, d8Name).exists() }
      ?.sortedByDescending { it.name }
      ?.firstOrNull()
      ?.let { File(it, d8Name) }
      ?: error("No $d8Name found in ${buildToolsDir.absolutePath}")

    val classesDirFile = classesOutDir.get().asFile
    classesDirFile.deleteRecursively()
    classesDirFile.mkdirs()
    dexOutDir.mkdirs()

    val javacExec = File(System.getProperty("java.home"), if (isWindows) "bin/javac.exe" else "bin/javac").absolutePath
    val javacProcess = ProcessBuilder(
      javacExec,
      "--release", "8",
      "-cp", androidJar.absolutePath,
      "-d", classesDirFile.absolutePath,
      templateSource.absolutePath
    ).redirectErrorStream(true).start()
    val javacOut = javacProcess.inputStream.bufferedReader().readText()
    if (javacProcess.waitFor() != 0) {
      error("javac failed:\n$javacOut")
    }

    val classFiles = classesDirFile.walkTopDown()
      .filter { it.isFile && it.extension == "class" }
      .map { it.absolutePath }
      .toList()
    if (classFiles.isEmpty()) error("No class files generated for WebAppActivity")

    val d8Args = mutableListOf(
      d8Executable.absolutePath,
      "--release",
      "--min-api", "24",
      "--lib", androidJar.absolutePath,
      "--output", dexOutDir.absolutePath
    )
    d8Args.addAll(classFiles)
    val d8Process = ProcessBuilder(d8Args).redirectErrorStream(true).start()
    val d8Out = d8Process.inputStream.bufferedReader().readText()
    if (d8Process.waitFor() != 0) {
      error("d8 failed:\n$d8Out")
    }
  }
}

tasks.named("preBuild") {
  dependsOn(compileWebRuntimeDex)
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
