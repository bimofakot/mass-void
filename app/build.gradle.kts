import java.io.StringReader
import java.util.Properties

val versionPropsText = providers
  .fileContents(rootProject.layout.projectDirectory.file("version.properties"))
  .asText
  .get()
val versionProps = Properties().apply { load(StringReader(versionPropsText)) }

val appVersionMajor = versionProps.getProperty("VERSION_MAJOR")?.trim()?.toInt()
  ?: error("VERSION_MAJOR tidak ditemukan di version.properties")
val appVersionMinor = versionProps.getProperty("VERSION_MINOR")?.trim()?.toInt()
  ?: error("VERSION_MINOR tidak ditemukan di version.properties")
val appVersionPatch = versionProps.getProperty("VERSION_PATCH")?.trim()?.toInt()
  ?: error("VERSION_PATCH tidak ditemukan di version.properties")
val appVersionBuild = versionProps.getProperty("VERSION_BUILD")?.trim()?.toInt() ?: 0

val computedVersionCode =
  (appVersionMajor * 1_000_000) +
    (appVersionMinor * 10_000) +
    (appVersionPatch * 100) +
    appVersionBuild
val computedVersionName = "$appVersionMajor.$appVersionMinor.$appVersionPatch"
plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.androidx.room3)
}

android {
  namespace = "com.massbim.massvoid"
  compileSdk { 
        version = release(37) { 
            minorApiLevel = 2 
        } 
    }

  defaultConfig {
    applicationId = "com.massbim.massvoid"
    minSdk = 26
    targetSdk = 37
    versionCode = computedVersionCode
    versionName = computedVersionName

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  androidResources {
    localeFilters += listOf("in", "id", "en")
  }

  signingConfigs {
    create("release") {
      val keystorePath =
        System.getenv("KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
          ?: System.getenv("KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
          ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword =
        System.getenv("SIGNING_STORE_PASSWORD")?.takeIf { it.isNotBlank() }
          ?: System.getenv("KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
          ?: System.getenv("STORE_PASSWORD")
      keyAlias =
        System.getenv("SIGNING_KEY_ALIAS")?.takeIf { it.isNotBlank() }
          ?: System.getenv("KEY_ALIAS")?.takeIf { it.isNotBlank() }
          ?: "upload"
      keyPassword =
        System.getenv("SIGNING_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
          ?: System.getenv("KEY_PASSWORD")
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      vcsInfo { include = false }
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = true
    buildConfig = true
  }

  testOptions {
    unitTests {
      isIncludeAndroidResources = true
    }
  }

  dependenciesInfo {
    includeInApk = false
    includeInBundle = false
  }
}

kotlin {
  compilerOptions {
    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    freeCompilerArgs.add("-Xreturn-value-checker=check")
  }
}

room3 {
  schemaDirectory("$projectDir/schemas")
}

dependencies {
  implementation(libs.massbim.core.common)
  implementation(libs.massbim.core.network)
  implementation(libs.massbim.core.update)
  implementation(libs.massbim.core.ui)
  
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.core.splashscreen)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)

  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.foundation.layout)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)

  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.navigation3.ui)

  implementation(libs.androidx.room3.runtime)
  implementation(libs.androidx.sqlite.framework)
  ksp(libs.androidx.room3.compiler)

  implementation(libs.androidx.datastore.preferences)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)

  implementation(libs.coil.compose)
  implementation(libs.androidx.glance.appwidget)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.shizuku.api)
  implementation(libs.shizuku.provider)

  testImplementation(libs.junit)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.androidx.core)
  testImplementation(libs.robolectric)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.androidx.room3.testing)
  testImplementation(libs.androidx.compose.ui.test.junit4)

  debugImplementation(libs.androidx.compose.ui.tooling)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
}
