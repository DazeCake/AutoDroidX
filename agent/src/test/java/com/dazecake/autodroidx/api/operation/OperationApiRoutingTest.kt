package com.dazecake.autodroidx.api.operation

import com.dazecake.autodroidx.api.operation.request.InputTapRequest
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

        val response = api.inputTap(InputTapRequest(x = 56, y = 78))

        assertEquals("root_reflection", response.provider)
        assertEquals(56, response.x)
        assertEquals(78, response.y)
    }

    @Test
    fun `operation api uses preferred root provider when request provider is omitted`() {
        val rootRuntime = RecordingRootRuntime()
        val api = DefaultOperationApi(
            accessibilityRuntime = disabledAccessibilityRuntime(),
            rootRuntime = rootRuntime,
            shellInputRuntime = ShellInputRuntime(NoopShellCommandExecutor()),
            shellAppRuntime = ShellAppRuntime(NoopShellCommandExecutor()),
        )

        val response = api.inputTap(InputTapRequest(x = 56, y = 78))

        assertEquals("root_uinput_direct", response.provider)
        assertEquals("root_uinput_direct", rootRuntime.lastProviderHint)
    }

    @Test
    fun `operation api does not probe fallback handlers after root tap succeeds`() {
        val accessibilityRuntime = countingAccessibilityRuntime()
        val api = DefaultOperationApi(
            accessibilityRuntime = accessibilityRuntime,
            rootRuntime = enabledRootRuntime(providerName = "root_uinput_direct"),
            shellInputRuntime = ShellInputRuntime(NoopShellCommandExecutor()),
            shellAppRuntime = ShellAppRuntime(NoopShellCommandExecutor()),
        )

        val response = api.inputTap(InputTapRequest(x = 56, y = 78))

        assertEquals("root_uinput_direct", response.provider)
        assertFalse(accessibilityRuntime.stateChecked)
    }

    @Test
    fun `operation api falls back to shell when high privilege runtimes are unavailable`() {
        val api = DefaultOperationApi(
            accessibilityRuntime = disabledAccessibilityRuntime(),
            rootRuntime = disabledRootRuntime(),
            shellInputRuntime = ShellInputRuntime(NoopShellCommandExecutor()),
            shellAppRuntime = ShellAppRuntime(NoopShellCommandExecutor()),
        )

        val response = api.inputTap(InputTapRequest(x = 12, y = 34))

        assertEquals("shell", response.provider)
        assertEquals(12, response.x)
        assertEquals(34, response.y)
    }

    private fun disabledAccessibilityRuntime(): AccessibilityRuntime = object : AccessibilityRuntime {
        override fun state(): AccessibilityRuntimeState = AccessibilityRuntimeState(
            enabled = false,
            providerName = "accessibility",
            detail = "disabled_for_test",
        )

        override fun currentActivity(): FocusedComponent? = null
        override fun dumpUi(): String? = null
        override fun inputTap(x: Int, y: Int): JsonObject? = null
        override fun tapUiText(text: String, index: Int): JsonObject? = null
        override fun tapUiResourceId(resourceId: String, index: Int): JsonObject? = null
    }

    private fun countingAccessibilityRuntime(): CountingAccessibilityRuntime = CountingAccessibilityRuntime()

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

private class CountingAccessibilityRuntime : AccessibilityRuntime {
    var stateChecked: Boolean = false

    override fun state(): AccessibilityRuntimeState {
        stateChecked = true
        return AccessibilityRuntimeState(
            enabled = true,
            providerName = "accessibility",
            detail = "enabled_for_test",
        )
    }

    override fun currentActivity(): FocusedComponent? = null
    override fun dumpUi(): String? = null
    override fun inputTap(x: Int, y: Int): JsonObject? = null
    override fun tapUiText(text: String, index: Int): JsonObject? = null
    override fun tapUiResourceId(resourceId: String, index: Int): JsonObject? = null
}

private class RecordingRootRuntime : RootRuntime {
    var lastProviderHint: String? = null

    override fun state(): RootRuntimeState = RootRuntimeState(
        enabled = true,
        providerName = "root",
        detail = "enabled_for_test",
    )

    override fun screenshot(): ScreenshotMetadata? = null

    override fun inputTap(x: Int, y: Int): RootOperationResult? =
        inputTap(x, y, null)

    override fun inputTap(x: Int, y: Int, providerHint: String?): RootOperationResult {
        lastProviderHint = providerHint
        return RootOperationResult(providerName = providerHint ?: "root_default")
    }

    override fun inputSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int?): RootOperationResult? = null
    override fun inputText(text: String): RootOperationResult? = null
    override fun inputKeyevent(keyevent: String): RootOperationResult? = null
}

private class NoopShellCommandExecutor : ShellCommandExecutor() {
    override fun run(command: String): List<String> = emptyList()
}
