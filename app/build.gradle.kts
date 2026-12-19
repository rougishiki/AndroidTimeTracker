import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val releaseProperties = Properties().apply {
    rootProject.file("keystore/signing.properties").takeIf { it.isFile }?.inputStream()?.use(::load)
}

fun releaseValue(property: String, variable: String): String? =
    providers.environmentVariable(variable).orNull ?: releaseProperties.getProperty(property)

android {
    namespace = "com.timetrack.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.timetrack.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 16
        versionName = "2.2.2"
        testInstrumentationRunner = "com.timetrack.app.BackupSmokeRunner"
        vectorDrawables { useSupportLibrary = true }
    }

    signingConfigs {
        create("personalRelease") {
            storeFile = rootProject.file(releaseValue("storeFile", "TIMETRACK_KEYSTORE") ?: "keystore/timetrack.jks")
            storePassword = releaseValue("storePassword", "TIMETRACK_STORE_PASSWORD")
            keyAlias = releaseValue("keyAlias", "TIMETRACK_KEY_ALIAS")
            keyPassword = releaseValue("keyPassword", "TIMETRACK_KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName("personalRelease")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    sourceSets.getByName("androidTest").assets.srcDir("schemas")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

ksp {
    // Room writes the schema of each database version to app/schemas. That JSON
    // is committed, so a migration can be diffed against the schema Room
    // actually expects instead of being hand-written and hoped for. Without it
    // neither @AutoMigration nor migration tests are possible.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.kotlinx.coroutines.android)

    debugImplementation(libs.androidx.ui.tooling)

    testImplementation(libs.junit)
}
