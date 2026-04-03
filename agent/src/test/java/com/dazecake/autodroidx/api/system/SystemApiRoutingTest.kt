package com.dazecake.autodroidx.api.system

import com.dazecake.autodroidx.runtime.RuntimeMetadata
import com.dazecake.autodroidx.runtime.accessibility.AccessibilityRuntime
import com.dazecake.autodroidx.runtime.accessibility.AccessibilityRuntimeState
import com.dazecake.autodroidx.runtime.root.RootOperationResult
import com.dazecake.autodroidx.runtime.root.RootRuntime
import com.dazecake.autodroidx.runtime.root.RootRuntimeState
import com.dazecake.autodroidx.runtime.shell.FocusedComponent
import com.dazecake.autodroidx.runtime.shell.ScreenshotMetadata
import com.dazecake.autodroidx.runtime.shell.ShellFocusedComponentRuntime
import com.dazecake.autodroidx.runtime.vision.CapturedFrame
import com.dazecake.autodroidx.runtime.vision.FrameSource
import com.dazecake.autodroidx.runtime.vision.FrameSourceDescriptor
import com.dazecake.autodroidx.runtime.vision.VisionFrameCoordinator
import com.dazecake.autodroidx.runtime.vision.snapshot.SnapshotFrameSourcePipeline
import com.dazecake.autodroidx.runtime.vision.stream.StreamFrameSourcePipeline
import com.dazecake.autodroidx.runtime.vision.stream.StreamSessionRuntime
import com.dazecake.autodroidx.session.NoopPluginManager
import com.dazecake.autodroidx.session.NoopScriptManager
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SystemApiRoutingTest {
    @Test
    fun `health exposes runtime provider states`() {
        val api = DefaultSystemApi(
            accessibilityRuntime = disabledAccessibilityRuntime(),
            rootRuntime = disabledRootRuntime(),
            focusedComponentRuntime = FakeFocusedComponentRuntime(),
            frameCoordinator = fakeFrameCoordinator(),
            scriptManager = NoopScriptManager,
            pluginManager = NoopPluginManager,
            metadata = fakeMetadata(),
            pidProvider = { 1234 },
            elapsedRealtimeProvider = { 1000L },
            epochTimeProvider = { 5000L },
        )

        val payload = api.health(27183)
        val providers = payload.runtimeProviders

        assertEquals("shell", payload.provider)
        assertEquals(5, providers.size)
        assertEquals("accessibility", providers[0].name)
        assertFalse(providers[0].enabled)
        assertEquals("shell_frame_source", providers[3].name)
        assertEquals("surface_control_frame_source", providers[4].name)
        assertEquals(true, providers[3].detail?.startsWith("snapshot_mode:") == true)
        assertEquals(true, providers[4].detail?.startsWith("stream_mode:") == true)
    }

    @Test
    fun `current activity still routes to shell provider`() {
        val api = DefaultSystemApi(
            accessibilityRuntime = disabledAccessibilityRuntime(),
            rootRuntime = disabledRootRuntime(),
            focusedComponentRuntime = FakeFocusedComponentRuntime(),
            frameCoordinator = fakeFrameCoordinator(),
            scriptManager = NoopScriptManager,
            pluginManager = NoopPluginManager,
            metadata = fakeMetadata(),
            pidProvider = { 1234 },
            elapsedRealtimeProvider = { 1000L },
            epochTimeProvider = { 5000L },
        )

        val payload = api.currentActivity()

        assertEquals("shell", payload.provider)
        assertEquals("com.example", payload.packageName)
        assertEquals("window", payload.source)
    }

    private fun disabledAccessibilityRuntime(): AccessibilityRuntime = object : AccessibilityRuntime {
        override fun state(): AccessibilityRuntimeState = AccessibilityRuntimeState(false, "accessibility", "disabled_for_test")

        override fun currentActivity(): FocusedComponent? = null
        override fun dumpUi(): String? = null
        override fun inputTap(x: Int, y: Int): JsonObject? = null
        override fun tapUiText(text: String, index: Int): JsonObject? = null
        override fun tapUiResourceId(resourceId: String, index: Int): JsonObject? = null
    }

    private fun disabledRootRuntime(): RootRuntime = object : RootRuntime {
        override fun state(): RootRuntimeState = RootRuntimeState(false, "root", "disabled_for_test")
        override fun screenshot(): ScreenshotMetadata? = null
        override fun inputTap(x: Int, y: Int): RootOperationResult? = null
        override fun inputSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int?): RootOperationResult? = null
        override fun inputText(text: String): RootOperationResult? = null
        override fun inputKeyevent(keyevent: String): RootOperationResult? = null
    }

    private fun fakeMetadata(): RuntimeMetadata = RuntimeMetadata(
        applicationId = "com.test",
        versionName = "1.0",
        versionCode = 1,
        buildType = "debug",
        sdkInt = 34,
        release = "14",
        manufacturer = "test",
        brand = "test",
        model = "test",
        primaryAbi = "arm64-v8a",
        supportedAbis = listOf("arm64-v8a"),
        capabilities = listOf("test"),
    )
}

private class FakeFocusedComponentRuntime : ShellFocusedComponentRuntime(
    com.dazecake.autodroidx.runtime.shell.ShellCommandExecutor(),
) {
    override fun detectFocusedComponent(): FocusedComponent = FocusedComponent(
        packageName = "com.example",
        activityName = "com.example.MainActivity",
        componentName = "com.example/com.example.MainActivity",
        source = "window",
        rawLine = "raw-line",
    )
}

private fun fakeFrameCoordinator(): VisionFrameCoordinator = VisionFrameCoordinator(
    snapshotPipeline = SnapshotFrameSourcePipeline(
        sources = listOf(
            object : FrameSource {
                override fun descriptor(): FrameSourceDescriptor = FrameSourceDescriptor(
                    providerName = "shell_frame_source",
                    enabled = true,
                    detail = "shell_screencap",
                    priority = 100,
                )

                override fun captureFrame(): CapturedFrame? = null
            },
        )
    ),
    streamPipeline = StreamFrameSourcePipeline(
        sources = listOf(
            object : FrameSource {
                override fun descriptor(): FrameSourceDescriptor = FrameSourceDescriptor(
                    providerName = "surface_control_frame_source",
                    enabled = true,
                    detail = "reflection_capture_ready;sdk=34",
                    priority = 300,
                )

                override fun captureFrame(): CapturedFrame? = null
            },
        )
    ),
    streamSessionRuntime = StreamSessionRuntime(StreamFrameSourcePipeline(emptyList())),
)
