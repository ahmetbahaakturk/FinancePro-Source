import java.net.URI
import java.security.MessageDigest
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val personalNames = listOf("AUTH_URL", "PAYMENTS_URL", "OWNER_EMAIL")
val supplied = personalNames.associateWith { suffix ->
    val name = "FINANCEPRO_PERSONAL_$suffix"
    providers.gradleProperty(name).orElse(providers.environmentVariable(name)).orNull
}

// Never complete a partial external configuration with another installation's local settings.
val personalSettings = if (supplied.values.any { it != null }) supplied else {
    val local = Properties()
    val file = rootProject.file(".env")
    if (file.isFile) file.bufferedReader().use { local.load(it) }
    personalNames.associateWith { local.getProperty("FINANCEPRO_PERSONAL_$it") }
}

fun personalBase(name: String): String {
    val base = personalSettings[name].orEmpty().trim().trimEnd('/')
    val uri = runCatching { URI(base) }.getOrNull() ?: return ""
    if (uri.scheme != "https" || uri.host == null || uri.userInfo != null ||
        uri.query != null || uri.fragment != null || uri.port !in -1..65535 || uri.port == 0
    ) return ""
    return base
}

val authBase = personalBase("AUTH_URL")
val paymentsBase = personalBase("PAYMENTS_URL")
val owner = personalSettings["OWNER_EMAIL"].orEmpty().trim().lowercase()
val ownerDigest = if (owner.matches(Regex("""[^\s@]+@[^\s@]+"""))) {
    MessageDigest.getInstance("SHA-256").digest(owner.toByteArray()).joinToString("") { "%02x".format(it) }
} else ""

val configured = authBase.isNotEmpty() && paymentsBase.isNotEmpty() && ownerDigest.isNotEmpty()
fun personalField(value: String) = if (configured) "\"$value\"" else "\"\""

android {
    namespace = "com.finanstakip.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.financepro.budget"
        minSdk = 28
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "edition"
    productFlavors {
        create("public") {
            dimension = "edition"
            isDefault = true
        }
        create("personal") {
            dimension = "edition"
            applicationIdSuffix = ".personal"
            buildConfigField("String", "PERSONAL_AUTH_URL", personalField(authBase))
            buildConfigField("String", "PERSONAL_PAYMENTS_URL", personalField(paymentsBase))
            buildConfigField("String", "PERSONAL_OWNER_DIGEST", personalField(ownerDigest))
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    bundle {
        language {
            enableSplit = false
        }
    }
}

dependencies {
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
