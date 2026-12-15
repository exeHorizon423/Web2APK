# Web2APK — On-Device HTML to APK Builder (No PC Required)

**Web2APK** is a native Android application built with Kotlin and Jetpack Compose that converts `index.html`, multi-file web projects, `.zip` bundles, or pasted HTML/CSS/JS directly into **signed, installable Android `.apk` files on your phone** — 100% offline, with **no PC or cloud build server required**.

---

## Key Features

- **100% On-Device APK Compilation (Zero PC)**
  - Compiles binary `AndroidManifest.xml` (AXML) and `resources.arsc` directly in memory.
  - Packages a standalone WebView runtime (`classes.dex`) compiled from `WebAppActivity.java`.
  - Aligns `resources.arsc` uncompressed on a **4-byte boundary** (required for Android 11+ / API 30+).
  - Signs output APKs using **RSA-2048** with both **JAR v1** (`MANIFEST.MF`, `CERT.SF`, `CERT.RSA`) and **APK Signature Scheme v2**.
- **Flexible Web Source Input**
  - **Pick `index.html`**: Import a single `.html` / `.htm` file via Android Storage Access Framework (SAF).
  - **Import Web Folder**: Bundle an entire project directory (`index.html`, CSS, JS, images, fonts, JSON) while preserving relative paths.
  - **Import `.zip` Bundle**: Unpack and bundle a zipped static site automatically.
  - **Built-in Code Editor & Starter Templates**: Edit HTML directly with monospace `JetBrains Mono` or start from ready-to-build templates (*Pulse Counter*, *Focus Timer*, *Neon Catcher*, *Blank HTML5*).
- **Virtual HTTPS Origin (`https://app.local/`)**
  - Generated APKs serve bundled `assets/` over `https://app.local/` via `WebViewClient.shouldInterceptRequest`, enabling ES6 `<script type="module">`, `fetch()`, `localStorage`, and relative paths offline without `file://` CORS errors.
- **Live Preview + JS Console**
  - Test your HTML/CSS/JS inside an interactive sandboxed WebView with a live JavaScript console inspector before building.
- **App Customization & Distribution**
  - Custom app name, package ID (auto-suggested & validated), version name/code, custom photo icon picker or monogram presets, screen orientation, status bar color, fullscreen mode, and optional Android permissions (`INTERNET`, `CAMERA`, `LOCATION`, `VIBRATE`).
  - **Install APK**, **Save to Downloads**, and **Share APK** directly from the app or the **Built APKs** history tab.
- **Signing Keystore Manager**
  - Persistent on-device PKCS#12 RSA-2048 keystore with SHA-256 fingerprint inspection and customizable certificate identity (`CN`, `O`, `C`).

---

## Project Structure

```text
Web2APK/
├── app/
│   ├── build.gradle.kts                  # App config + compileWebRuntimeDex task (javac + d8)
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml       # App permissions & FileProvider configuration
│       │   ├── assets/
│       │   │   └── apk_template/
│       │   │       └── classes.dex       # Compiled WebAppActivity Dalvik bytecode
│       │   ├── java/com/example/
│       │   │   ├── MainActivity.kt       # Navigation shell (NavigationBar / NavigationRail)
│       │   │   ├── data/
│       │   │   │   └── ApkStorageRepository.kt
│       │   │   ├── engine/
│       │   │   │   ├── ApkBuilderEngine.kt       # ZIP aligner + v1/v2 APK signer
│       │   │   │   ├── ApkModels.kt
│       │   │   │   ├── BinaryManifestEncoder.kt  # Binary AXML AndroidManifest encoder
│       │   │   │   ├── DerEncoder.kt             # ASN.1 DER encoder for X.509 & PKCS#7
│       │   │   │   ├── HtmlTemplates.kt
│       │   │   │   ├── ResourcesArscEncoder.kt   # Binary resources.arsc encoder
│       │   │   │   ├── SigningKeyManager.kt      # RSA-2048 PKCS#12 keystore manager
│       │   │   │   └── WebSourceImporter.kt      # SAF HTML / multi-file / folder / ZIP importer
│       │   │   └── ui/
│       │   │       ├── Web2ApkViewModel.kt
│       │   │       ├── screens/
│       │   │       │   ├── AppsScreen.kt         # Built APKs history & actions
│       │   │       │   ├── BuilderScreen.kt      # Editor, importer, config & build console
│       │   │       │   ├── SigningScreen.kt      # Certificate inspector & theme settings
│       │   │       │   └── WebPreviewDialog.kt   # Live WebView preview + JS console
│       │   │       └── theme/
│       │   │           ├── Color.kt
│       │   │           ├── Theme.kt
│       │   │           └── Type.kt
│       │   └── res/
│       │       ├── drawable/             # Hero banner, empty-state art, adaptive launcher layers
│       │       ├── font/                 # Space Grotesk, Plus Jakarta Sans, JetBrains Mono
│       │       ├── mipmap-*/             # Adaptive & legacy launcher icons
│       │       ├── values/               # strings.xml, colors.xml, themes.xml
│       │       └── xml/                  # file_paths.xml, backup & extraction rules
│       ├── template/
│       │   └── java/com/web2apk/runtime/
│       │       └── WebAppActivity.java   # Standalone WebView runtime compiled into classes.dex
│       └── test/java/com/example/
│           ├── ApkBuilderVerificationTest.kt  # Verifies ZIP alignment, JAR v1, aapt2 & apksigner v2
│           ├── ExampleRobolectricTest.kt
│           └── ExampleUnitTest.kt
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
├── build.gradle.kts
├── gradle.properties
├── metadata.json
├── settings.gradle.kts
└── README.md
```

---

## Requirements & Build Instructions

### Prerequisites
- **Android Studio** (Meerkat / Narwhal or newer) or **JDK 17+** with **Android SDK** (API 36 + Build Tools).
- Note: The Gradle task `:app:compileWebRuntimeDex` automatically compiles `app/src/template/java/com/web2apk/runtime/WebAppActivity.java` using `javac` and Android SDK `d8` before packaging the app.

### Build & Run
```bash
# 1. Clone the repository
git clone https://github.com/<your-username>/Web2APK.git
cd Web2APK

# 2. Build the debug APK
./gradlew :app:assembleDebug

# 3. Run the APK compiler verification test (validates aapt2 & apksigner v2)
./gradlew :app:testDebugUnitTest --tests "com.example.ApkBuilderVerificationTest"
```

### GitHub Actions CI
This repository includes `.github/workflows/android-build.yml`, which automatically sets up JDK 17 + Android SDK 36, generates/decodes `debug.keystore`, runs `ApkBuilderVerificationTest`, builds `app-debug.apk`, and uploads it as a downloadable GitHub Actions Artifact on every push or manual workflow run.

---

## Tech Stack
- **Language:** Kotlin + Java (standalone runtime template)
- **UI:** Jetpack Compose, Material Design 3, Navigation Compose
- **Persistence:** DataStore Preferences + Local JSON & File Storage
- **Security & Packaging:** Pure-Kotlin Binary AXML/ARSC encoders, Aligned ZIP writer, PKCS#12 RSA-2048, JAR v1 & APK Signature Scheme v
- 
## LICENSE
**[LICENSE](https://github.com/exeHorizon423/Web2APK/blob/main/LICENSE)**



<h2 align="center">📸 Screenshots</h2>

<p align="center">
  <img src="screenshots/main-builder.jpg" width="48%">
  <img src="screenshots/app-identity.jpg" width="48%">
  <img src="screenshots/runtime-configuration.jpg" width="48%">
  <img src="screenshots/built-apks.jpg" width="48%">
  <img src="screenshots/apk-signing.jpg" width="48%">
</p>
