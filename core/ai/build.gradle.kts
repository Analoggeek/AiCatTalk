plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    // @Serializable classes live here (AiApi.kt); without the compiler plugin the
    // generated .serializer() does not exist and CloudAiClient cannot compile.
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.aicattalk.core.ai"
    compileSdk = 34
    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // android.util.Log is unmocked in JVM unit tests and throws
        // "not mocked" — which would break every failure path that logs.
        unitTests.isReturnDefaultValues = true
    }
    // The .tflite model is optional at build time: the app detects its presence
    // at runtime and degrades gracefully (see docs/MODEL_CARD.md).
    androidResources { noCompress += "tflite" }
}

dependencies {
    api(project(":core:model"))
    api(project(":domain"))
    implementation(project(":core:common"))
    implementation(project(":core:audio"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.annotation)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.tflite.runtime)
    implementation(libs.tflite.support)
    implementation(libs.hilt.android)
    // @Inject is used directly; javax.inject only reaches us transitively through
    // Hilt today, which is exactly the kind of declaration that breaks silently.
    implementation(libs.javax.inject)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit4)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
