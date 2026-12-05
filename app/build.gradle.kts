import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

/**
 * Reads configuration from (in order) the environment or local.properties / gradle.properties.
 * Nothing secret is ever hardcoded into the APK: only the *endpoint* and *model* are baked in,
 * and only when explicitly provided. The API key is never compiled in — the user enters it in
 * Settings (stored encrypted via the Android Keystore), or a CI secret injects it at install time.
 */
fun secret(name: String, default: String = ""): String {
    val fromEnv = System.getenv(name)
    if (!fromEnv.isNullOrBlank()) return fromEnv
    // Signing lives in keystore.properties, everything else may sit in
    // local.properties (both git-ignored). docs/SIGNING.md documents both.
    for (fileName in listOf("keystore.properties", "local.properties")) {
        val file = rootProject.file(fileName)
        if (!file.exists()) continue
        val props = Properties()
        file.inputStream().use { props.load(it) }
        props.getProperty(name)?.takeIf { it.isNotBlank() }?.let { return it }
    }
    return project.findProperty(name)?.toString() ?: default
}

android {
    namespace = "com.aicattalk.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.aicattalk.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "com.aicattalk.app.HiltTestRunner"
        vectorDrawables { useSupportLibrary = true }

        // Non-secret defaults for the AI endpoint. Empty => offline/hybrid mode until configured.
        buildConfigField("String", "DEFAULT_AI_BASE_URL", "\"${secret("CATTALK_AI_BASE_URL")}\"")
        buildConfigField("String", "DEFAULT_AI_MODEL", "\"${secret("CATTALK_AI_MODEL", "gpt-4o-mini")}\"")
        // Never populated in committed sources. Present only to support CI-injected builds.
        buildConfigField("String", "DEFAULT_AI_KEY", "\"\"")
    }

    signingConfigs {
        create("release") {
            val storeFile = secret("CATTALK_RELEASE_STORE_FILE")
            if (storeFile.isNotBlank() && file(storeFile).exists()) {
                this.storeFile = file(storeFile)
                storePassword = secret("CATTALK_RELEASE_STORE_PASSWORD")
                keyAlias = secret("CATTALK_RELEASE_KEY_ALIAS")
                keyPassword = secret("CATTALK_RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            val storeFile = secret("CATTALK_RELEASE_STORE_FILE")
            if (storeFile.isNotBlank() && file(storeFile).exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/LICENSE*"
        }
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.isReturnDefaultValues = true
    }
    androidResources { noCompress += "tflite" }
    lint {
        abortOnError = false
        checkReleaseBuilds = true
    }
}

dependencies {
    implementation(project(":domain"))
    implementation(project(":data"))
    implementation(project(":core:common"))
    implementation(project(":core:model"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))
    implementation(project(":core:audio"))
    implementation(project(":core:ai"))
    implementation(project(":feature:home"))
    implementation(project(":feature:translator"))
    implementation(project(":feature:conversation"))
    implementation(project(":feature:catprofile"))
    implementation(project(":feature:soundlibrary"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:subscription"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.hilt.android)
    // @Inject is used directly; javax.inject only reaches us transitively through
    // Hilt today, which is exactly the kind of declaration that breaks silently.
    implementation(libs.javax.inject)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.accompanist.permissions)
    implementation(libs.coil.compose)

    testImplementation(libs.junit4)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.work.testing)

    // Instrumented tests compile against library classes directly, because
    // `implementation` dependencies of the app module are not exported.
    androidTestImplementation(project(":core:audio"))
    androidTestImplementation(project(":core:model"))
    androidTestImplementation(project(":domain"))
    androidTestImplementation(project(":data"))
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.kotlinx.coroutines.android)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
