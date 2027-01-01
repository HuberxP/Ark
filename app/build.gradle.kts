plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val compilacion = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

android {
    namespace = "com.huberxp.ark"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.huberxp.ark"
        minSdk = 29
        targetSdk = 35
        versionCode = compilacion
        versionName = "1.0.$compilacion"
    }
    // La llave fija llega por variables de entorno (secretos de GitHub) y nunca se guarda en el repo.
    // Sin ella se firma con una llave temporal: la app funciona, pero no se instala encima de otra version.
    signingConfigs {
        val llave = System.getenv("ARK_LLAVE")
        if (!llave.isNullOrBlank()) {
            getByName("debug") {
                storeFile = file(llave)
                storePassword = System.getenv("ARK_LLAVE_CLAVE")
                keyAlias = "ark"
                keyPassword = System.getenv("ARK_LLAVE_CLAVE")
            }
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    val camerax = "1.5.1"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-video:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("androidx.camera:camera-effects:$camerax")

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0")
}
