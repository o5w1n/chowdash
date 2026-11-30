import java.util.Properties

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
}

val localProps = Properties().apply {
    val propsFile = rootProject.file("local.properties")
    if (propsFile.exists()) {
        propsFile.inputStream().use(::load)
    }
}

fun configProp(key: String, defaultValue: String): String =
    (localProps.getProperty(key)
        ?: providers.gradleProperty(key).orNull
        ?: defaultValue).trim()

fun String.asBuildConfigLiteral(): String =
    "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.chowdash.core.supabase"
    compileSdk = 35

    defaultConfig {
        minSdk = 26

        buildConfigField(
            "String",
            "CHOWDASH_SUPABASE_URL",
            configProp("CHOWDASH_SUPABASE_URL", "http://10.0.2.2:54321").asBuildConfigLiteral(),
        )
        buildConfigField(
            "String",
            "CHOWDASH_SUPABASE_PUBLISHABLE_KEY",
            configProp("CHOWDASH_SUPABASE_PUBLISHABLE_KEY", "").asBuildConfigLiteral(),
        )
        buildConfigField(
            "String",
            "CHOWDASH_PAYSTACK_CALLBACK_URL",
            configProp("CHOWDASH_PAYSTACK_CALLBACK_URL", "").asBuildConfigLiteral(),
        )
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(project(":core:model"))
    api(platform(libs.supabase.bom))
    api(libs.supabase.auth)
    implementation(libs.supabase.postgrest)
    implementation(libs.supabase.realtime)
    implementation(libs.supabase.functions)
    implementation(libs.supabase.storage)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
