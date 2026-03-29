package com.dazecake.autodroidx.api.system

import com.dazecake.autodroidx.runtime.RuntimeMetadata
import com.dazecake.autodroidx.runtime.accessibility.AccessibilityRuntime
import com.dazecake.autodroidx.runtime.accessibility.AccessibilityRuntimeState
import com.dazecake.autodroidx.runtime.root.RootOperationResult
import com.dazecake.autodroidx.runtime.root.RootRuntime
import com.dazecake.autodroidx.runtime.root.RootRuntimeState
import com.dazecake.autodroidx.runtime.shell.ShellFocusedComponentRuntime
import com.dazecake.autodroidx.runtime.shell.FocusedComponent
import com.dazecake.autodroidx.runtime.shell.ScreenshotMetadata
import com.dazecake.autodroidx.runtime.vision.VisionFrameCoordinator
import com.dazecake.autodroidx.runtime.vision.FrameSource
import com.dazecake.autodroidx.runtime.vision.FrameSourceDescriptor
import com.dazecake.autodroidx.runtime.vision.snapshot.SnapshotFrameSourcePipeline
import com.dazecake.autodroidx.runtime.vision.stream.StreamFrameSourcePipeline
import com.dazecake.autodroidx.runtime.vision.stream.StreamSessionRuntime
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
            metadata = fakeMetadata(),
            pidProvider = { 1234 },
            elapsedRealtimeProvider = { 1000L },
            epochTimeProvider = { 5000L },
        )

        val payload = api.health(27183)
        val providers = payload["runtimeProviders"]?.jsonArray ?: error("Missing runtimeProviders")

        assertEquals("shell", payload["provider"]?.jsonPrimitive?.content)
        assertEquals(5, providers.size)
        assertEquals("accessibility", providers[0].jsonObject["name"]?.jsonPrimitive?.content)
        assertFalse(providers[0].jsonObject["enabled"]?.jsonPrimitive?.content.toBoolean())
        assertEquals("shell_frame_source", providers[3].jsonObject["name"]?.jsonPrimitive?.content)
        assertEquals("surface_control_frame_source", providers[4].jsonObject["name"]?.jsonPrimitive?.content)
        assertEquals(true, providers[3].jsonObject["detail"]?.jsonPrimitive?.content?.startsWith("snapshot_mode:") == true)
        assertEquals(true, providers[4].jsonObject["detail"]?.jsonPrimitive?.content?.startsWith("stream_mode:") == true)
    }

    @Test
    fun `current activity still routes to shell provider`() {
        val api = DefaultSystemApi(
            accessibilityRuntime = disabledAccessibilityRuntime(),
            rootRuntime = disabledRootRuntime(),
            focusedComponentRuntime = FakeFocusedComponentRuntime(),
            frameCoordinator = fakeFrameCoordinator(),
            metadata = fakeMetadata(),
            pidProvider = { 1234 },
            elapsedRealtimeProvider = { 1000L },
            epochTimeProvider = { 5000L },
        )

        val payload = api.currentActivity()

        assertEquals("shell", payload["provider"]?.jsonPrimitive?.content)
        assertEquals("com.example", payload["packageName"]?.jsonPrimitive?.content)
        assertEquals("window", payload["source"]?.jsonPrimitive?.content)
    }

    private fun disabledAccessibilityRuntime(): AccessibilityRuntime = object : AccessibilityRuntime {
        override fun state(): AccessibilityRuntimeState = AccessibilityRuntimeState(false, "accessibility", "disabled_for_test")

        override fun currentActivity(): FocusedComponent? = null
        override fun dumpUi(): String? = null
        override fun tapUiText(text: String, index: Int): kotlinx.serialization.json.JsonObject? = null
        override fun tapUiResourceId(resourceId: String, index: Int): kotlinx.serialization.json.JsonObject? = null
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

                override fun captureFrame(): com.dazecake.autodroidx.runtime.vision.CapturedFrame? = null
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

                override fun captureFrame(): com.dazecake.autodroidx.runtime.vision.CapturedFrame? = null
            },
        )
    ),
    streamSessionRuntime = StreamSessionRuntime(StreamFrameSourcePipeline(emptyList())),
)
