plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

fun gitOutput(vararg args: String): String? = runCatching {
    providers.exec { commandLine("git", *args) }.standardOutput.asText.get().trim()
}.getOrNull()

// versionCode follows the commit count; versionName follows the latest git tag (or short hash).
val gitCommitCount = gitOutput("rev-list", "--count", "HEAD")?.toIntOrNull() ?: 1
val gitSha = gitOutput("rev-parse", "HEAD") ?: ""
val gitVersionName = gitOutput("describe", "--tags", "--always", "--abbrev=0")?.ifEmpty { null } ?: "dev"

android {
    namespace = "com.dre698.yuki.player"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.dre698.yuki.player"
        minSdk = 26
        targetSdk = 37
        versionCode = gitCommitCount
        versionName = gitVersionName
        // The commit this build was made from, so the updater can list what changed since.
        buildConfigField("String", "GIT_SHA", "\"$gitSha\"")
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("KEYSTORE_PATH")
            if (keystorePath != null) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // Signed with the release keystore on CI; falls back to the debug key for local builds.
            signingConfig = if (System.getenv("KEYSTORE_PATH") != null) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES", "META-INF/CONTRIBUTORS.md", "META-INF/NOTICE.md")
            pickFirsts += listOf("META-INF/LICENSE", "META-INF/LICENSE.md", "META-INF/LICENSE.txt", "META-INF/NOTICE", "META-INF/NOTICE.txt")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.material.icons.extended)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.glance.appwidget)

    implementation(libs.androidx.palette.ktx)
    implementation(libs.material.kolor)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.newpipe.extractor)
    implementation(libs.kuromoji.ipadic)
    implementation(libs.taglib)
    implementation(libs.reorderables)
    implementation(libs.smooth.corner.rect.android.compose)
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    testImplementation(libs.junit)
}
