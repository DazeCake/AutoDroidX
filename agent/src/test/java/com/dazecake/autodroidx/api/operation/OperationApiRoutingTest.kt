package com.dazecake.autodroidx.api.operation

import com.dazecake.autodroidx.runtime.accessibility.AccessibilityRuntime
import com.dazecake.autodroidx.runtime.accessibility.AccessibilityRuntimeState
import com.dazecake.autodroidx.runtime.root.RootOperationResult
import com.dazecake.autodroidx.runtime.root.RootRuntime
import com.dazecake.autodroidx.runtime.root.RootRuntimeState
import com.dazecake.autodroidx.runtime.shell.FocusedComponent
import com.dazecake.autodroidx.runtime.shell.ShellAppRuntime
import com.dazecake.autodroidx.runtime.shell.ShellCommandExecutor
import com.dazecake.autodroidx.runtime.shell.ShellInputRuntime
import com.dazecake.autodroidx.runtime.shell.ScreenshotMetadata
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test

class OperationApiRoutingTest {
    @Test
    fun `operation api prefers root runtime for tap when available`() {
        val api = DefaultOperationApi(
            accessibilityRuntime = disabledAccessibilityRuntime(),
            rootRuntime = enabledRootRuntime(providerName = "root_reflection"),
            shellInputRuntime = ShellInputRuntime(NoopShellCommandExecutor()),
            shellAppRuntime = ShellAppRuntime(NoopShellCommandExecutor()),
        )

        val payload = api.inputTap(buildJsonObject {
            put("x", 56)
            put("y", 78)
        })

        assertEquals("root_reflection", payload["provider"]?.jsonPrimitive?.content)
        assertEquals("56", payload["x"]?.jsonPrimitive?.content)
        assertEquals("78", payload["y"]?.jsonPrimitive?.content)
    }

    @Test
    fun `operation api falls back to shell when high privilege runtimes are unavailable`() {
        val api = DefaultOperationApi(
            accessibilityRuntime = disabledAccessibilityRuntime(),
            rootRuntime = disabledRootRuntime(),
            shellInputRuntime = ShellInputRuntime(NoopShellCommandExecutor()),
            shellAppRuntime = ShellAppRuntime(NoopShellCommandExecutor()),
        )

        val payload = api.inputTap(buildJsonObject {
            put("x", 12)
            put("y", 34)
        })

        assertEquals("shell", payload["provider"]?.jsonPrimitive?.content)
        assertEquals("12", payload["x"]?.jsonPrimitive?.content)
        assertEquals("34", payload["y"]?.jsonPrimitive?.content)
    }

    private fun disabledAccessibilityRuntime(): AccessibilityRuntime = object : AccessibilityRuntime {
        override fun state(): AccessibilityRuntimeState = AccessibilityRuntimeState(
            enabled = false,
            providerName = "accessibility",
            detail = "disabled_for_test",
        )

        override fun currentActivity(): FocusedComponent? = null
        override fun dumpUi(): String? = null
        override fun tapUiText(text: String, index: Int): JsonObject? = null
        override fun tapUiResourceId(resourceId: String, index: Int): JsonObject? = null
    }

    private fun disabledRootRuntime(): RootRuntime = object : RootRuntime {
        override fun state(): RootRuntimeState = RootRuntimeState(
            enabled = false,
            providerName = "root",
            detail = "disabled_for_test",
        )

        override fun screenshot(): ScreenshotMetadata? = null
        override fun inputTap(x: Int, y: Int): RootOperationResult? = null
        override fun inputSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int?): RootOperationResult? = null
        override fun inputText(text: String): RootOperationResult? = null
        override fun inputKeyevent(keyevent: String): RootOperationResult? = null
    }

    private fun enabledRootRuntime(providerName: String): RootRuntime = object : RootRuntime {
        override fun state(): RootRuntimeState = RootRuntimeState(
            enabled = true,
            providerName = "root",
            detail = "enabled_for_test",
        )

        override fun screenshot(): ScreenshotMetadata? = null
        override fun inputTap(x: Int, y: Int): RootOperationResult = RootOperationResult(providerName = providerName)
        override fun inputSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int?): RootOperationResult =
            RootOperationResult(providerName = providerName)
        override fun inputText(text: String): RootOperationResult = RootOperationResult(providerName = providerName)
        override fun inputKeyevent(keyevent: String): RootOperationResult =
            RootOperationResult(providerName = providerName)
    }
}

private class NoopShellCommandExecutor : ShellCommandExecutor() {
    override fun run(command: String): List<String> = emptyList()
}
