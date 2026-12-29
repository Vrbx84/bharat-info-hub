import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun readConfigValue(envKey: String, propKey: String = envKey): String {
    val fromEnv = System.getenv(envKey)?.trim().orEmpty()
    if (fromEnv.isNotEmpty()) return fromEnv
    val fromGradle = (project.findProperty(propKey) as? String)?.trim().orEmpty()
    if (fromGradle.isNotEmpty()) return fromGradle
    return localProps.getProperty(propKey)?.trim().orEmpty()
}

fun escapeForBuildConfig(value: String): String =
    value.replace("\\", "\\\\").replace("\"", "\\\"")

val dataGovInApiKey = readConfigValue("DATA_GOV_IN_API_KEY", "data.gov.in.api.key")
    .ifEmpty { readConfigValue("DATA_GOV_IN_API_KEY", "DATA_GOV_IN_API_KEY") }

val releaseKeystoreFile = rootProject.file("release.keystore")
val hasReleaseKeystore = releaseKeystoreFile.exists()
val releaseStorePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")?.trim().orEmpty()
val releaseKeyAlias = System.getenv("RELEASE_KEY_ALIAS")?.trim().orEmpty()
val releaseKeyPassword = System.getenv("RELEASE_KEY_PASSWORD")?.trim().orEmpty()

val isReleaseBuildRequested = gradle.startParameter.taskNames.any {
    it.contains("Release", ignoreCase = true)
}

if (hasReleaseKeystore && isReleaseBuildRequested) {
    val missing = buildList {
        if (releaseStorePassword.isEmpty()) add("RELEASE_KEYSTORE_PASSWORD")
        if (releaseKeyAlias.isEmpty()) add("RELEASE_KEY_ALIAS")
        if (releaseKeyPassword.isEmpty()) add("RELEASE_KEY_PASSWORD")
    }
    if (missing.isNotEmpty()) {
        throw GradleException(
            "release.keystore exists but required signing env vars are missing/blank: ${missing.joinToString(", ")}"
        )
    }
}

android {
    namespace = "com.bharatinfohub.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bharatinfohub.app"
        minSdk = 24
        targetSdk = 35
        versionCode = (project.findProperty("appVersionCode") as? String)?.toIntOrNull() ?: 1
        versionName = (project.findProperty("appVersionName") as? String)?.takeIf { it.isNotBlank() } ?: "1.0.0"

        buildConfigField(
            "String",
            "DATA_GOV_IN_API_KEY",
            "\"${escapeForBuildConfig(dataGovInApiKey)}\""
        )
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        noCompress += "gz"
    }

    signingConfigs {
        if (hasReleaseKeystore &&
            releaseStorePassword.isNotEmpty() &&
            releaseKeyAlias.isNotEmpty() &&
            releaseKeyPassword.isNotEmpty()
        ) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            signingConfig = if (hasReleaseKeystore && signingConfigs.findByName("release") != null) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.xerial:sqlite-jdbc:3.47.1.0")
}
