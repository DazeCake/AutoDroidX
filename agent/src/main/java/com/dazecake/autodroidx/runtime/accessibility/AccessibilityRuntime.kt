package com.dazecake.autodroidx.runtime.accessibility

import com.dazecake.autodroidx.runtime.shell.FocusedComponent
import com.dazecake.autodroidx.runtime.shell.ShellCommandExecutor
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

data class AccessibilityRuntimeState(
    val enabled: Boolean,
    val providerName: String,
    val detail: String? = null,
)

interface AccessibilityRuntime {
    fun state(): AccessibilityRuntimeState
    fun currentActivity(): FocusedComponent?
    fun dumpUi(): String?
    fun inputTap(x: Int, y: Int): JsonObject?
    fun tapUiText(text: String, index: Int): JsonObject?
    fun tapUiResourceId(resourceId: String, index: Int): JsonObject?
}

class UnavailableAccessibilityRuntime : AccessibilityRuntime {
    override fun state(): AccessibilityRuntimeState = AccessibilityRuntimeState(
        enabled = false,
        providerName = "accessibility",
        detail = "not_implemented",
    )

    override fun currentActivity(): FocusedComponent? = null
    override fun dumpUi(): String? = null
    override fun inputTap(x: Int, y: Int): JsonObject? = null
    override fun tapUiText(text: String, index: Int): JsonObject? = null
    override fun tapUiResourceId(resourceId: String, index: Int): JsonObject? = null
}

class BridgeAccessibilityRuntime(
    private val shell: ShellCommandExecutor,
    private val bridgeClient: AccessibilityBridgeClient = AccessibilityBridgeClient(),
    private val serviceId: String = AccessibilityRuntimeDefaults.SERVICE_ID,
) : AccessibilityRuntime {
    override fun state(): AccessibilityRuntimeState {
        val serviceEnabled = isServiceEnabledInSettings()
        val bridgeReady = bridgeClient.ping()
        return AccessibilityRuntimeState(
            enabled = serviceEnabled,
            providerName = "accessibility",
            detail = when {
                !serviceEnabled -> "service_disabled"
                !bridgeReady -> "bridge_unreachable"
                else -> "bridge_ready"
            },
        )
    }

    override fun currentActivity(): FocusedComponent? {
        val payload = bridgeClient.currentActivity()
        val packageName = payload["packageName"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }
        val activityName = payload["activityName"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }
        val componentName = payload["componentName"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }
        if (packageName == null && activityName == null && componentName == null) {
            return null
        }

        return FocusedComponent(
            packageName = packageName,
            activityName = activityName,
            componentName = componentName,
            source = payload["source"]?.jsonPrimitive?.contentOrNull ?: "accessibility",
            rawLine = payload["rawLine"]?.jsonPrimitive?.contentOrNull?.ifBlank { null },
        )
    }

    override fun dumpUi(): String? =
        bridgeClient.dumpUi()["xml"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }

    override fun inputTap(x: Int, y: Int): JsonObject? =
        bridgeClient.inputTap(x, y)

    override fun tapUiText(text: String, index: Int): JsonObject? =
        bridgeClient.tapUiText(text, index)

    override fun tapUiResourceId(resourceId: String, index: Int): JsonObject? =
        bridgeClient.tapUiResourceId(resourceId, index)

    private fun isServiceEnabledInSettings(): Boolean {
        val accessibilityEnabled = shell.run("settings get secure accessibility_enabled")
            .firstOrNull()
            ?.trim() == "1"
        if (!accessibilityEnabled) {
            return false
        }

        val enabledServices = shell.run("settings get secure enabled_accessibility_services")
            .firstOrNull()
            ?.trim()
            .orEmpty()
        return enabledServices.split(':').any { it.equals(serviceId, ignoreCase = true) }
    }
}

object AccessibilityRuntimeDefaults {
    const val BRIDGE_PORT: Int = 27185
    const val SERVICE_CLASS_NAME: String = "com.dazecake.autodroidx.runtime.accessibility.AdxAccessibilityService"
    const val SERVICE_ID: String = "com.dazecake.autodroidx/$SERVICE_CLASS_NAME"
}
