package com.dazecake.autodroidx.runtime

import android.os.Build
import com.dazecake.autodroidx.BuildConfig

data class RuntimeMetadata(
    val applicationId: String,
    val versionName: String,
    val versionCode: Int,
    val buildType: String,
    val sdkInt: Int,
    val release: String,
    val manufacturer: String,
    val brand: String,
    val model: String,
    val primaryAbi: String,
    val supportedAbis: List<String>,
    val capabilities: List<String>,
) {
    fun toLogFields(): Map<String, String> = linkedMapOf(
        "applicationId" to applicationId,
        "versionName" to versionName,
        "versionCode" to versionCode.toString(),
        "buildType" to buildType,
        "sdkInt" to sdkInt.toString(),
        "release" to release,
        "manufacturer" to manufacturer,
        "brand" to brand,
        "model" to model,
        "primaryAbi" to primaryAbi,
        "supportedAbis" to supportedAbis.joinToString(","),
        "capabilities" to capabilities.joinToString(","),
    )

    companion object {
        fun collect(): RuntimeMetadata {
            val supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty()
            return RuntimeMetadata(
                applicationId = BuildConfig.APPLICATION_ID,
                versionName = BuildConfig.VERSION_NAME,
                versionCode = BuildConfig.VERSION_CODE,
                buildType = BuildConfig.BUILD_TYPE,
                sdkInt = Build.VERSION.SDK_INT,
                release = Build.VERSION.RELEASE ?: "unknown",
                manufacturer = Build.MANUFACTURER ?: "unknown",
                brand = Build.BRAND ?: "unknown",
                model = Build.MODEL ?: "unknown",
                primaryAbi = supportedAbis.firstOrNull() ?: "unknown",
                supportedAbis = supportedAbis,
                capabilities = listOf(
                    "session_manager",
                    "runner",
                    "system_api",
                    "operation_api",
                    "vision_api",
                    "frame_source_runtime",
                    "frame_source_pipeline",
                    "surface_control_frame_source_experimental",
                    "accessibility_runtime",
                    "root_runtime",
                    "shell_runtime",
                    "script_manager",
                    "plugin_manager",
                    "jni",
                ),
            )
        }
    }
}
