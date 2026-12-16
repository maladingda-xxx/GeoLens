import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val localConfig = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val amapKey = localConfig.getProperty("AMAP_KEY").orEmpty().trim()
require(amapKey.isEmpty() || amapKey.matches(Regex("[a-zA-Z0-9]{32}"))) {
    "Check AMAP_KEY in local.properties"
}

android {
    namespace = "com.example.geolens"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.geolens"
        minSdk = 24
        targetSdk = 37
        versionCode = 7
        versionName = "1.4.1"
        manifestPlaceholders["amapKey"] = amapKey
        buildConfigField("boolean", "HAS_AMAP", amapKey.isNotEmpty().toString())
        val service = providers.gradleProperty("geoLensService").orElse("").get()
        require(service.isEmpty() || service.matches(Regex("https://[A-Za-z0-9.-]+(:[0-9]+)?(/[A-Za-z0-9._~-]+)*/?"))) {
            "geoLensService must be a public HTTPS base URL without secrets"
        }
        buildConfigField("String", "SERVICE_URL", "\"$service\"")
        buildConfigField("boolean", "LAB", "false")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            if (providers.gradleProperty("geoLensLab").orNull == "true") {
                buildConfigField("boolean", "LAB", "true")
            }
            if (providers.gradleProperty("geoLensUsb").orNull == "true") {
                android.sourceSets.getByName("debug").res.srcDir(rootProject.file("gateway/.local/res"))
                versionNameSuffix = "-usb"
            }
        }
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    // Compress native inference libraries in the universal, directly shared APK.
    packaging.jniLibs.useLegacyPackaging = true
    buildFeatures {
        buildConfig = true
        compose = true
    }
}

dependencies {
    implementation(libs.amap)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.savedstate)
    implementation(libs.coroutines.android)
    testImplementation(libs.coroutines.test)
    implementation(project(":core:domain"))
    implementation(project(":core:data"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
