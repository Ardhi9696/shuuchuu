plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.sqldelight)
}

android {
    namespace = "com.shuuchuu.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.shuuchuu.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 11
        versionName = "1.0.10"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    // Signing release (M5): kredensial TIDAK pernah masuk repo. Nilai
    // dibaca dari gradle property / environment lokal pembangun:
    // SHUUCHUU_KEYSTORE_PATH, SHUUCHUU_KEYSTORE_PASSWORD,
    // SHUUCHUU_KEY_ALIAS, SHUUCHUU_KEY_PASSWORD. Tanpa nilai itu (mis.
    // CI) build release tetap jalan sebagai unsigned. Lihat
    // docs/RELEASING.md.
    val releaseKeystorePath = providers.gradleProperty("SHUUCHUU_KEYSTORE_PATH").orNull
        ?: System.getenv("SHUUCHUU_KEYSTORE_PATH")
    if (!releaseKeystorePath.isNullOrBlank()) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseKeystorePath)
                storePassword = providers.gradleProperty("SHUUCHUU_KEYSTORE_PASSWORD").orNull
                    ?: System.getenv("SHUUCHUU_KEYSTORE_PASSWORD")
                keyAlias = providers.gradleProperty("SHUUCHUU_KEY_ALIAS").orNull
                    ?: System.getenv("SHUUCHUU_KEY_ALIAS")
                keyPassword = providers.gradleProperty("SHUUCHUU_KEY_PASSWORD").orNull
                    ?: System.getenv("SHUUCHUU_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // M5 hardening: R8 minify + shrink resources aktif.
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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
        jniLibs {
            // Dua .so AndroidX ini memang tidak bisa di-strip AGP dan
            // selama ini dipaket apa adanya; nyatakan eksplisit agar
            // stripReleaseDebugSymbols tidak memperingatkan tiap build.
            keepDebugSymbols += setOf(
                "**/libandroidx.graphics.path.so",
                "**/libdatastore_shared_counter.so",
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        // KT-73255: qualifier Hilt (@ApplicationContext) pada parameter
        // konstruktor property diterapkan ke parameter + field, perilaku
        // yang akan jadi default Kotlin berikutnya.
        freeCompilerArgs.add("-Xannotation-default-target=param-property")
    }
}

sqldelight {
    databases {
        create("ShuuchuuDatabase") {
            packageName.set("com.shuuchuu.app.data.db")
            // Schema changes must ship with migrations that reproduce the
            // latest schema; verified from day one (spec Doc 04 §4.9).
            verifyMigrations.set(true)
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.foundation)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    // WorkManager is wired (HiltWorkerFactory) in M0; the first worker
    // (daily usage rollup) arrives in M4.
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    implementation(libs.androidx.datastore.preferences)

    implementation(libs.sqldelight.runtime)
    implementation(libs.sqldelight.android.driver)
    implementation(libs.sqldelight.coroutines)

    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.sqldelight.sqlite.driver)
    testImplementation(libs.kotlinx.coroutines.android)
}
