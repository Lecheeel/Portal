import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.artifact.SingleArtifact
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.jetbrains.kotlin.serialization)
    alias(libs.plugins.jetbrains.kotlin.compose)
}

val releaseVersionName = providers.gradleProperty("APP_VERSION_NAME").orElse("2.3.5")
val releaseVersionCode = providers.gradleProperty("APP_VERSION_CODE").orElse("1790000107").map(String::toInt)
val revision = providers.gradleProperty("BUILD_REVISION").orElse("unknown")
val openCellIdKey = providers.environmentVariable("OPENCELLID_API_KEY")
    .orElse(providers.fileContents(rootProject.layout.projectDirectory.file("local.properties")).asText.map { text ->
        Properties().apply { text.reader().use(::load) }.getProperty("OPENCELLID_API_KEY", "")
    })
    .orElse("")
require(releaseVersionName.get().matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+(?:-(?:beta|canary|rc)\\.[0-9]+)?"))) { "APP_VERSION_NAME must be major.minor.patch with optional -beta.N, -canary.N, or -rc.N" }
require(releaseVersionCode.get() in 1..2_100_000_000) { "Invalid APP_VERSION_CODE" }
require(revision.get().matches(Regex("[A-Za-z0-9._-]{1,64}"))) { "Invalid BUILD_REVISION" }

android {
    namespace = "com.system.location.service"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    buildToolsVersion = "37.0.0"
    ndkVersion = "30.0.16248370"

    defaultConfig {
        applicationId = "com.system.location.service"
        minSdk = 29
        targetSdk = 37
        versionCode = releaseVersionCode.get()
        versionName = releaseVersionName.get()
        buildConfigField("String", "GIT_REVISION", "\"${revision.get()}\"")

        testInstrumentationRunner = "com.system.location.service.PortalTestRunner"
        testInstrumentationRunnerArguments["timeout_msec"] = "90000"

//        val googleServicesFile = project.file("google-services.json")
//        if (!googleServicesFile.exists()) {
//            throw GradleException("在 CI 环境中必须提供 google-services.json 文件!")
//        }

        manifestPlaceholders["BUGLY_APPID"] = "222f9ef298"
        manifestPlaceholders["AMAP_ANDROID_KEY"] =
            System.getenv("AMAP_ANDROID_KEY") ?: ""

        val tencentKey = System.getenv("TENCENT_MAP_KEY") ?: ""
        require(tencentKey.matches(Regex("[A-Za-z0-9-]*"))) { "Invalid TENCENT_MAP_KEY" }
        manifestPlaceholders["TENCENT_MAP_KEY"] = tencentKey
        buildConfigField("String", "TENCENT_MAP_KEY", "\"$tencentKey\"")
        val cellKey = openCellIdKey.get().trim()
        require(cellKey.isEmpty() || cellKey.matches(Regex("[A-Za-z0-9._-]{1,256}"))) {
            "Invalid OPENCELLID_API_KEY"
        }
        buildConfigField("String", "OPENCELLID_API_KEY", "\"$cellKey\"")
        manifestPlaceholders["APP_CHANNEL"] = "local"

    }

    buildTypes {
        release {
            manifestPlaceholders["APP_CHANNEL"] = "release"
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            manifestPlaceholders["APP_VERSION"] = defaultConfig.versionName ?: "UnknownVersion"
            manifestPlaceholders["BUGLY_ENABLE_DEBUG"] = "false"
        }

        debug {
            versionNameSuffix = "-debug"
            manifestPlaceholders["APP_CHANNEL"] = "debug"
            manifestPlaceholders["APP_VERSION"] = "${defaultConfig.versionName}$versionNameSuffix"
            manifestPlaceholders["BUGLY_ENABLE_DEBUG"] = "true"
        }
    }


    flavorDimensions.add("mode")

    productFlavors {
        create("app") {
            dimension = "mode"
            ndk {
                println("Full architecture and full compilation.")
                abiFilters.add("arm64-v8a")
                abiFilters.add("x86_64")
            }
        }
        create("arm64") {
            dimension = "mode"
            ndk {
                println("Full compilation of arm64 architecture")
                abiFilters.add("arm64-v8a")
            }
        }
        create("x64") {
            dimension = "mode"
            ndk {
                println("Full compilation of x64 architecture")
                abiFilters.add("x86_64")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        jniLibs {
            useLegacyPackaging = true
            excludes += "lib/armeabi/**"
            excludes += "lib/x86/**"
            // Native payload ships as an encrypted asset; the plain ELF is never in lib/.
            excludes += "**/liblocationext.so"
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/NOTICE.txt"
            excludes += "/META-INF/DEPENDENCIES.txt"
            excludes += "/META-INF/NOTICE"
            excludes += "/META-INF/LICENSE"
            excludes += "/META-INF/DEPENDENCIES"
            excludes += "/META-INF/notice.txt"
            excludes += "/META-INF/dependencies.txt"
            excludes += "/META-INF/LGPL2.1"
            excludes += "/META-INF/ASL2.0"
            excludes += "/META-INF/INDEX.LIST"
            excludes += "/META-INF/io.netty.versions.properties"
            excludes += "/META-INF/INDEX.LIST"
            excludes += "/META-INF/LICENSE.txt"
            excludes += "/META-INF/license.txt"
            excludes += "/META-INF/*.kotlin_module"
            excludes += "/META-INF/services/reactor.blockhound.integration.BlockHoundIntegration"
            excludes += "lib/armeabi/**"
            excludes += "lib/x86/**"
        }
    }
    sourceSets {
    }
    configureAppSigningConfigsForRelease(project)
}

fun configureAppSigningConfigsForRelease(project: Project) {
    val keystorePath: String? = System.getenv("KEYSTORE_PATH")
    if (keystorePath.isNullOrBlank()) {
        return
    }
    project.configure<ApplicationExtension> {
        signingConfigs {
            create("release") {
                storeFile = file(System.getenv("KEYSTORE_PATH"))
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
                enableV2Signing = true
            }
        }
        buildTypes {
            release {
                signingConfig = signingConfigs.findByName("release")
            }
            debug {
                signingConfig = signingConfigs.findByName("release")
            }
        }
    }
}

dependencies {
    // R8 needs the framework interfaces to preserve their callbacks and SAM
    // implementations. compileOnly in :xposed is not exported to this module.
    compileOnly(libs.libxposed.api)
    implementation(project(":core"))
    implementation(project(":xposed"))
    implementation(project(":designsystem"))
    implementation(libs.libxposed.service)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)
    // Fragment 1.7+ drives seekable transitions from predictive Back progress.
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.fragment.compose)
    implementation(libs.androidx.transition)

    implementation(libs.kotlinx.serialization.json)

    implementation(libs.bugly)

    implementation(libs.amap.map3d.location.search)
    implementation("com.tencent.map:tencent-map-vector-sdk:6.17.0.261204.4448ae85.249141535")
    // Lite omits the embedded legacy Bugly implementation; Portal controls reporting separately.
    implementation("com.tencent.openmap:foundation:0.9.1.6875646-lite")
    implementation(libs.geotools)
    implementation("com.google.android.gms:play-services-location:21.4.0")

    androidTestUtil("androidx.test:orchestrator:1.6.1")
    testImplementation(libs.junit)
    testImplementation("org.robolectric:robolectric:4.18.1")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.libxposed.api)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}

// Export stable distribution names using the public artifacts API; packaged APKs stay untouched.
val exportReleaseApks = tasks.register("exportReleaseApks")
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        // minSdk 31 otherwise leaves DEX uncompressed. Compress Release DEX to
        // reduce download size, keeping Debug and native packaging unchanged.
        variant.packaging.dex.useLegacyPackaging.set(true)
        val abi = when (variant.flavorName) { "app" -> "all"; "x64" -> "x86_64"; else -> "arm64" }
        val export = tasks.register<Copy>("export${variant.name.replaceFirstChar { it.uppercase() }}Apk") {
            from(variant.artifacts.get(SingleArtifact.APK))
            include("*.apk")
            into(layout.buildDirectory.dir("outputs/distribution"))
            rename { "LocationService-v${releaseVersionName.get()}-$abi.apk" }
        }
        exportReleaseApks.configure { dependsOn(export) }
    }
}
