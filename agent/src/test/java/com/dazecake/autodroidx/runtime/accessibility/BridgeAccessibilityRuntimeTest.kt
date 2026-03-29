package com.dazecake.autodroidx.runtime.accessibility

import com.dazecake.autodroidx.runtime.shell.ShellCommandExecutor
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeAccessibilityRuntimeTest {
    @Test
    fun `state is enabled when settings and bridge are both ready`() {
        val runtime = BridgeAccessibilityRuntime(
            shell = FakeShellCommandExecutor(
                mapOf(
                    "settings get secure accessibility_enabled" to listOf("1"),
                    "settings get secure enabled_accessibility_services" to listOf(AccessibilityRuntimeDefaults.SERVICE_ID),
                )
            ),
            bridgeClient = FakeAccessibilityBridgeClient(
                ping = true,
                currentActivityPayload = buildJsonObject { }
            ),
        )

        val state = runtime.state()

        assertTrue(state.enabled)
        assertEquals("bridge_ready", state.detail)
    }

    @Test
    fun `state is disabled when service is not enabled in settings`() {
        val runtime = BridgeAccessibilityRuntime(
            shell = FakeShellCommandExecutor(
                mapOf(
                    "settings get secure accessibility_enabled" to listOf("0"),
                    "settings get secure enabled_accessibility_services" to listOf(""),
                )
            ),
            bridgeClient = FakeAccessibilityBridgeClient(
                ping = true,
                currentActivityPayload = buildJsonObject { }
            ),
        )

        val state = runtime.state()

        assertFalse(state.enabled)
        assertEquals("service_disabled", state.detail)
    }

    @Test
    fun `current activity parses bridge payload`() {
        val runtime = BridgeAccessibilityRuntime(
            shell = FakeShellCommandExecutor(
                mapOf(
                    "settings get secure accessibility_enabled" to listOf("1"),
                    "settings get secure enabled_accessibility_services" to listOf(AccessibilityRuntimeDefaults.SERVICE_ID),
                )
            ),
            bridgeClient = FakeAccessibilityBridgeClient(
                ping = true,
                currentActivityPayload = buildJsonObject {
                    put("packageName", "com.example")
                    put("activityName", "com.example.MainActivity")
                    put("componentName", "com.example/com.example.MainActivity")
                    put("source", "accessibility")
                    put("rawLine", "event")
                }
            ),
        )

        val activity = runtime.currentActivity() ?: error("Expected activity")

        assertEquals("com.example", activity.packageName)
        assertEquals("com.example.MainActivity", activity.activityName)
        assertEquals("accessibility", activity.source)
    }
}

private class FakeShellCommandExecutor(
    private val outputs: Map<String, List<String>>,
) : ShellCommandExecutor() {
    override fun run(command: String): List<String> = outputs[command] ?: emptyList()
}

private class FakeAccessibilityBridgeClient(
    private val ping: Boolean,
    private val currentActivityPayload: JsonObject,
) : AccessibilityBridgeClient() {
    override fun ping(): Boolean = ping
    override fun state(): JsonObject = buildJsonObject { put("enabled", ping) }
    override fun currentActivity(): JsonObject = currentActivityPayload
}
