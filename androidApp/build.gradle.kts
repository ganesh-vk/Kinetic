import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

val unsignedReleaseChecks = providers.gradleProperty("kineticUnsignedReleaseChecks").orNull == "true"
// Beta builds install alongside the release app with their own data.
val betaBuild = providers.gradleProperty("kineticBeta").orNull == "true"
val signingPropertiesFile = providers.gradleProperty("kineticSigningProperties").orNull?.let(::file)
    ?: rootProject.file("signing.properties")
val signingPropertiesResult = runCatching {
    signingPropertiesFile.takeIf { !unsignedReleaseChecks && it.isFile }?.let { file ->
        Properties().apply { file.inputStream().use(::load) }
    }
}
val signingProperties = signingPropertiesResult.getOrNull()
val requiredSigningProperties = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
val missingSigningProperties = requiredSigningProperties.filter { signingProperties?.getProperty(it).isNullOrBlank() }
val releaseStoreFile = signingProperties
    ?.getProperty("storeFile")
    ?.takeIf(String::isNotBlank)
    ?.let(signingPropertiesFile.parentFile::resolve)
val releaseSigningConfigurationError = when {
    unsignedReleaseChecks -> "unsigned release checks cannot package a production release"
    !signingPropertiesFile.isFile -> "${signingPropertiesFile.absolutePath} does not exist"
    signingPropertiesResult.isFailure ->
        "${signingPropertiesFile.absolutePath} could not be read: ${signingPropertiesResult.exceptionOrNull()?.message}"
    missingSigningProperties.isNotEmpty() ->
        "${signingPropertiesFile.absolutePath} is missing: ${missingSigningProperties.joinToString()}"
    releaseStoreFile?.isFile != true -> "the configured storeFile does not exist: ${releaseStoreFile?.absolutePath}"
    else -> null
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.detekt)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}

dependencies {
    implementation(projects.shared)
    implementation(projects.composeApp)

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.koin.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

android {
    namespace = "app.kinetic.workout"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    experimentalProperties["android.experimental.r8.dex-startup-optimization"] = true

    defaultConfig {
        applicationId = "app.kinetic.workout"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = providers.gradleProperty("kineticVersionCode").orElse("1").get().toInt()
        require(versionCode in 1..2100000000) { "kineticVersionCode must be between 1 and 2100000000" }
        versionName = providers.gradleProperty("kineticVersionName").orElse("0.1.0").get()
        if (betaBuild) applicationIdSuffix = ".beta"
        manifestPlaceholders["appLabel"] = if (betaBuild) "Kinetic Beta" else "Kinetic"
    }
    splits {
        abi {
            // One APK per ABI; Android Studio deploys already target a single ABI. AABs are unaffected.
            isEnable = providers.gradleProperty("android.injected.build.abi").orNull == null
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
            isUniversalApk = false
        }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildFeatures {
        buildConfig = true
    }
    val releaseSigningConfig = signingProperties?.takeIf { releaseSigningConfigurationError == null }?.let { properties ->
        signingConfigs.create("release") {
            storeFile = releaseStoreFile
            storePassword = properties.getProperty("storePassword")
            keyAlias = properties.getProperty("keyAlias")
            keyPassword = properties.getProperty("keyPassword")
        }
    }
    buildTypes {
        debug {
            buildConfigField("Boolean", "IS_DEV", "true")
        }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            releaseSigningConfig?.let { signingConfig = it }
            buildConfigField("Boolean", "IS_DEV", "false")
        }
        create("nonProduction") {
            initWith(getByName("release"))
            applicationIdSuffix = ".nonproduction"
            versionNameSuffix = "-nonproduction"
            signingConfig = null
            matchingFallbacks += listOf("release")
            buildConfigField("Boolean", "IS_DEV", "true")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

gradle.taskGraph.whenReady {
    if (
        releaseSigningConfigurationError != null &&
        allTasks.any {
            it.project == project && it.name in setOf(
                "assembleRelease", "bundleRelease", "packageRelease", "packageReleaseBundle",
                "validateSigningRelease", "installRelease",
            )
        }
    ) {
        throw GradleException(
            "Cannot build a production release because signing is not configured: " +
                "$releaseSigningConfigurationError. Configure signing.properties or use a nonProduction task.",
        )
    }
}
