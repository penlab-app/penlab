import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
}

// The shared PenLab signing key lives OUTSIDE the repo, so every maintainer's build installs over
// every other's (Android refuses an update signed with a different key). Point PENLAB_KEYSTORE at
// a keystore.properties file (storeFile, storePassword, keyAlias, keyPassword), or keep it at
// ~/.config/penlab/keystore.properties. Without it, builds fall back to the local debug key.
val penlabKeyProps = Properties().apply {
  val f = file(System.getenv("PENLAB_KEYSTORE") ?: "${System.getProperty("user.home")}/.config/penlab/keystore.properties")
  if (f.exists()) f.inputStream().use { load(it) }
}

// Version from git. versionCode = commits on this branch, so it only goes up (Android refuses a lower
// one). versionName comes from the newest release tag (tools/release.sh makes `v0.1.0`): a build AT
// the tag is exactly "0.1.0", which is what Obtainium and the in-app updater compare with the
// release; a build N commits later is "0.1.0+N.<hash>" (build metadata, ignored when comparing).
// Without tags or git (a source zip) it is "0.0.0+<count>.<hash>".
fun git(vararg args: String): String? =
  providers.exec { commandLine("git", *args); isIgnoreExitValue = true }.standardOutput.asText.orNull?.trim()?.takeIf { it.isNotEmpty() }
val gitCount = git("rev-list", "--count", "HEAD")?.toIntOrNull() ?: 1
val gitHash = git("rev-parse", "--short", "HEAD") ?: "dev"
val gitVersionName: String = run {
  val described = git("describe", "--tags", "--long", "--match", "v[0-9]*") // v0.1.0-3-gabc1234
  val m = described?.let { Regex("""^v(\d+\.\d+\.\d+(?:-[0-9A-Za-z.]+)?)-(\d+)-g([0-9a-f]+)$""").find(it) }
  when {
    m == null -> "0.0.0+$gitCount.$gitHash"
    m.groupValues[2] == "0" -> m.groupValues[1]
    else -> "${m.groupValues[1]}+${m.groupValues[2]}.${m.groupValues[3]}"
  }
}

android {
  namespace = "dev.penlab.app"
  compileSdk = 36
  defaultConfig {
    applicationId = "dev.penlab.app"
    minSdk = 30
    targetSdk = 36
    versionCode = gitCount
    versionName = gitVersionName
    // Optional single-ABI filter (e.g. -Ppenlab.abi=arm64-v8a) for compact wireless deploys
    // without AGP's android:testOnly flag; normal builds stay universal.
    providers.gradleProperty("penlab.abi").orNull?.takeIf { it.isNotBlank() }?.let { abi ->
      ndk { abiFilters += abi }
    }
    // Optional id suffix (e.g. -Ppenlab.idSuffix=.fresh) for a throwaway copy that installs beside the real app,
    // to test a true first run without clearing anyone's data. Never hand such a build out.
    providers.gradleProperty("penlab.idSuffix").orNull?.takeIf { it.isNotBlank() }?.let { applicationIdSuffix = it }
    // The release QA suite (app/src/androidTest, docs/develop/qa.md). Its runner refuses to start unless the app under
    // test is the side-by-side copy dev.penlab.app.qa, so it can never touch the real app's notebooks.
    testInstrumentationRunner = "dev.penlab.app.qa.QaRunner"
  }

  signingConfigs {
    if (penlabKeyProps.getProperty("storeFile") != null) {
      create("penlab") {
        storeFile = file(penlabKeyProps.getProperty("storeFile"))
        storePassword = penlabKeyProps.getProperty("storePassword")
        keyAlias = penlabKeyProps.getProperty("keyAlias")
        keyPassword = penlabKeyProps.getProperty("keyPassword")
      }
    }
  }
  val shared = signingConfigs.findByName("penlab")

  buildTypes {
    // Debug and release both use the shared key when it's present, so they install over each other.
    debug {
      if (shared != null) signingConfig = shared
    }
    // The build for daily use: optimised by R8 and not debuggable, which makes Compose and
    // the ink code noticeably faster than a debug build.
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      signingConfig = shared ?: signingConfigs.getByName("debug")
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = false
    shaders = false
  }

  testOptions {
    // Local tests run on the JVM against android.jar stubs: let android.util.Log and RectF be
    // harmless no-ops instead of throwing, so plain logic that logs can be tested.
    unitTests.isReturnDefaultValues = true
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

kotlin {
  jvmToolchain(17)
}

// Instrumented tests install and run on a device. They are only allowed against the .qa copy (own app id, own data):
// a plain debug build is dev.penlab.app, signed like the real app, and would install over it. tools/qa.sh passes the
// suffix; anything else stops here before touching a device.
val qaSuffix = providers.gradleProperty("penlab.idSuffix").orNull
tasks.matching { it.name.startsWith("connected") || (it.name.startsWith("install") && it.name.contains("AndroidTest")) }.configureEach {
  doFirst {
    if (qaSuffix != ".qa") throw GradleException("Instrumented tests run only on the .qa copy: use tools/qa.sh (or -Ppenlab.idSuffix=.qa).")
  }
}

dependencies {
  // The plugin API (plain data + interfaces); built-in plugins depend on this alone.
  implementation(project(":plugin-api"))
  // The bridge to plugin APPS (AIDL, wire format, helpers), shared with them.
  implementation(project(":plugin-sdk"))

  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // On-device handwriting recognition for search (free, nothing leaves the tablet)
  implementation(libs.mlkit.digital.ink)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.phosphor.icon)
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  // JSON tests need the real org.json (android.jar's is a stub).
  testImplementation(libs.org.json)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Ink: low-latency stylus strokes (Jetpack Ink) + pen motion prediction
  implementation(libs.androidx.ink.authoring)
  implementation(libs.androidx.ink.brush)
  implementation(libs.androidx.ink.geometry)
  implementation(libs.androidx.ink.rendering)
  implementation(libs.androidx.ink.strokes)
  implementation(libs.androidx.input.motionprediction)

}
