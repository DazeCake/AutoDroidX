import com.android.build.gradle.internal.tasks.factory.dependsOn
import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.jetbrainsKotlinAndroid)
    kotlin("kapt")
}

kotlin {
    jvmToolchain(21)
}

android {
    namespace = "com.dazecake.autodroidx"
    compileSdk = 36
    ndkVersion = "26.1.10909125"

    buildFeatures {
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }

    defaultConfig {
        applicationId = "com.dazecake.autodroidx"
        minSdk = 21
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        @Suppress("UnstableApiUsage")
        externalNativeBuild {
            cmake {
                cppFlags("-std=c++17")
                abiFilters("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
            }
        }
    }
    // make sure java compile is executed before ndk compile
    // because we rely on Jenny generating cpp code
    applicationVariants.all { variant ->
        variant.externalNativeBuildProviders.forEach {
            it.configure {
                it.dependsOn(variant.javaCompileProvider.name)
            }
        }
        return@android
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    externalNativeBuild {
        cmake {
            path("src/main/cpp/CMakeLists.txt")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)

    // Jenny https://github.com/LanderlYoung/Jenny
    compileOnly(libs.jenny.annotation)
    kapt(libs.jenny.compiler)
}

kapt {
    arguments {
        // pass arguments to jenny
        // arg("jenny.threadSafe", "false")
        arg("jenny.errorLoggerFunction", "jennySampleErrorLog")
        // arg("jenny.outputDirectory", project.buildDir.absolutePath+"/test")
        arg("jenny.headerOnlyProxy", "true")
        arg("jenny.useJniHelper", "true")
        // arg("jenny.fusionProxyHeaderName", "JennyFusionProxy.h")
    }
}

tasks.register<Copy>("copyGeneratedCpp") {
    val generatedDir = "generated/source/kapt/debug"
    val buildDir = project.layout.buildDirectory.get().asFile
    copy {
        from(File(buildDir, "${generatedDir}/jenny/proxy"))
        into(project.file("src/main/cpp/gen"))
    }
//    copy {
//        from(File(buildDir, "${generatedDir}/jenny/glue/header"))
//        into(project.file("src/main/cpp"))
//    }
}

fun resolveAdbExecutable(): String {
    val localProperties = Properties()
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.exists()) {
        localPropertiesFile.inputStream().use(localProperties::load)
    }

    val sdkDir = localProperties.getProperty("sdk.dir")
        ?: System.getenv("ANDROID_SDK_ROOT")
        ?: System.getenv("ANDROID_HOME")
        ?: return if (System.getProperty("os.name").startsWith("Windows")) "adb.exe" else "adb"

    val adbName = if (System.getProperty("os.name").startsWith("Windows")) "adb.exe" else "adb"
    val adb = File(sdkDir, "platform-tools/$adbName")
    return if (adb.exists()) adb.absolutePath else adbName
}

tasks.register<Exec>("pushAgent") {
    val s = File.separator
    commandLine(
        resolveAdbExecutable(),
        "push",
        "build${s}outputs${s}apk${s}debug${s}agent-debug.apk",
        "/data/local/tmp/autodroidx-agent.jar",
    )
}.dependsOn("assembleDebug")

tasks.register<Exec>("runAgent") {
    commandLine(
        resolveAdbExecutable(),
        "shell",
        "rm -rf /data/local/tmp/oat /data/dalvik-cache/*autodroidx-agent* 2>/dev/null || true; CLASSPATH=/data/local/tmp/autodroidx-agent.jar app_process / com.dazecake.autodroidx.Main"
    )
}.dependsOn("pushAgent")

tasks.matching { it.name == "kaptDebugKotlin" }.configureEach {
    finalizedBy("copyGeneratedCpp")
}
