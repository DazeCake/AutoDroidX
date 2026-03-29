package com.dazecake.autodroidx.api.vision

import com.dazecake.autodroidx.runtime.accessibility.AccessibilityRuntime
import com.dazecake.autodroidx.runtime.accessibility.AccessibilityRuntimeState
import com.dazecake.autodroidx.runtime.root.RootOperationResult
import com.dazecake.autodroidx.runtime.root.RootRuntime
import com.dazecake.autodroidx.runtime.root.RootRuntimeState
import com.dazecake.autodroidx.runtime.shell.ScreenshotMetadata
import com.dazecake.autodroidx.runtime.shell.ShellUiRuntime
import com.dazecake.autodroidx.runtime.vision.CapturedFrame
import com.dazecake.autodroidx.runtime.vision.ColorMatch
import com.dazecake.autodroidx.runtime.vision.FrameAnalysisRuntime
import com.dazecake.autodroidx.runtime.vision.FrameSource
import com.dazecake.autodroidx.runtime.vision.FrameSourceDescriptor
import com.dazecake.autodroidx.runtime.vision.PixelSample
import com.dazecake.autodroidx.runtime.vision.RegionBounds
import com.dazecake.autodroidx.runtime.vision.RegionSample
import com.dazecake.autodroidx.runtime.vision.RgbColor
import com.dazecake.autodroidx.runtime.vision.SurfaceControlFrameSourceRuntime
import com.dazecake.autodroidx.runtime.vision.SurfaceControlCaptureBridge
import com.dazecake.autodroidx.runtime.vision.VisionFrameCoordinator
import com.dazecake.autodroidx.runtime.vision.snapshot.SnapshotFrameSourcePipeline
import com.dazecake.autodroidx.runtime.vision.stream.StreamFrameSourcePipeline
import com.dazecake.autodroidx.runtime.vision.stream.StreamSessionRuntime
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VisionApiRoutingTest {
    @Test
    fun `screenshot prefers root provider when available`() {
        val api = DefaultVisionApi(
            frameCoordinator = fakeCoordinator(
                snapshotSources = listOf(
                    FakeFrameSource(
                        descriptor = FrameSourceDescriptor(
                            providerName = "root_frame_source",
                            enabled = true,
                            priority = 200,
                        ),
                        frame = CapturedFrame(
                            providerName = "root",
                            remotePath = "/data/local/tmp/root-shot.png",
                            format = "png",
                            bytes = 42,
                            frameSourceType = "root_screencap",
                        ),
                    ),
                    FakeFrameSource(
                        descriptor = FrameSourceDescriptor(
                            providerName = "shell_frame_source",
                            enabled = true,
                            priority = 100,
                        ),
                        frame = CapturedFrame(
                            providerName = "shell",
                            remotePath = "/data/local/tmp/shell-shot.png",
                            format = "png",
                            bytes = 11,
                            frameSourceType = "shell_screencap",
                        ),
                    ),
                )
            ),
            accessibilityRuntime = disabledAccessibilityRuntime(),
            shellUiRuntime = FakeShellUiRuntime(
                screenshotMetadata = ScreenshotMetadata(
                    remotePath = "/data/local/tmp/shell-shot.png",
                    format = "png",
                    bytes = 11,
                )
            ),
        )

        val payload = api.screenshot()

        assertEquals("root", payload["provider"]?.jsonPrimitive?.content)
        assertEquals("root_screencap", payload["frameSourceType"]?.jsonPrimitive?.content)
        assertEquals("/data/local/tmp/root-shot.png", payload["remotePath"]?.jsonPrimitive?.content)
    }

    @Test
    fun `screenshot falls back to shell when root is unavailable`() {
        val api = DefaultVisionApi(
            frameCoordinator = fakeCoordinator(
                snapshotSources = listOf(
                    FakeFrameSource(
                        descriptor = FrameSourceDescriptor(
                            providerName = "shell_frame_source",
                            enabled = true,
                            priority = 100,
                        ),
                        frame = CapturedFrame(
                            providerName = "shell",
                            remotePath = "/data/local/tmp/shell-shot.png",
                            format = "png",
                            bytes = 11,
                            frameSourceType = "shell_screencap",
                        ),
                    ),
                )
            ),
            accessibilityRuntime = disabledAccessibilityRuntime(),
            shellUiRuntime = FakeShellUiRuntime(
                screenshotMetadata = ScreenshotMetadata(
                    remotePath = "/data/local/tmp/shell-shot.png",
                    format = "png",
                    bytes = 11,
                )
            ),
        )

        val payload = api.screenshot()

        assertEquals("shell", payload["provider"]?.jsonPrimitive?.content)
        assertEquals("shell_screencap", payload["frameSourceType"]?.jsonPrimitive?.content)
        assertEquals("/data/local/tmp/shell-shot.png", payload["remotePath"]?.jsonPrimitive?.content)
    }

    @Test
    fun `surface control reflection source reports ready when probe matches`() {
        val runtime = SurfaceControlFrameSourceRuntime(
            shell = com.dazecake.autodroidx.runtime.shell.ShellCommandExecutor(),
            rootRuntime = disabledRootRuntime(),
            captureBridge = object : SurfaceControlCaptureBridge {
                override fun capture(
                    probe: com.dazecake.autodroidx.runtime.vision.SurfaceControlProbe,
                ): com.dazecake.autodroidx.runtime.vision.SurfaceControlCaptureResult? = null
            },
            sdkIntProvider = { 34 },
            classExistsChecker = { className ->
                when (className) {
                    "android.view.SurfaceControl" -> true
                    "android.window.ScreenCapture" -> false
                    "com.android.server.display.DisplayControl" -> false
                    else -> false
                }
            },
            shellCommandChecker = { command ->
                when {
                    "SurfaceFlinger" in command -> true
                    "cmd -l" in command -> true
                    else -> false
                }
            },
        )

        val state = runtime.state()

        assertEquals("surface_control_frame_source", state.providerName)
        assertEquals(true, state.enabled)
        assertEquals(
            "reflection_capture_ready;sdk=34;surfaceControl=true;screenCapture=false;displayControl=false;surfaceFlinger=true;cmdDisplay=true;root=false",
            state.detail,
        )
    }

    @Test
    fun `frame source handler routes sample pixel through analyzer`() {
        val handler = FrameSourceVisionApiHandler(
            frameCoordinator = fakeCoordinator(snapshotSources = listOf(FakeFrameSource())),
            frameAnalysisRuntime = FakeFrameAnalysisRuntime(),
        )

        val payload = handler.samplePixel(
            buildJsonObject {
                put("x", 120)
                put("y", 568)
            }
        )

        assertEquals("root", payload["provider"]?.jsonPrimitive?.content)
        assertEquals("120", payload["x"]?.jsonPrimitive?.content)
        assertEquals("568", payload["y"]?.jsonPrimitive?.content)
        assertEquals("#D64B3B", payload["hex"]?.jsonPrimitive?.content)
    }

    @Test
    fun `frame source handler routes find color through analyzer`() {
        val handler = FrameSourceVisionApiHandler(
            frameCoordinator = fakeCoordinator(snapshotSources = listOf(FakeFrameSource())),
            frameAnalysisRuntime = FakeFrameAnalysisRuntime(),
        )

        val payload = handler.findColor(
            buildJsonObject {
                put("targetHex", "#D64B3B")
                put("tolerance", 18)
            }
        )

        assertEquals("true", payload["matched"]?.jsonPrimitive?.content)
        assertEquals("21", payload["x"]?.jsonPrimitive?.content)
        assertEquals("559", payload["y"]?.jsonPrimitive?.content)
        assertEquals("#D64B3B", payload["hex"]?.jsonPrimitive?.content)
    }

    @Test
    fun `frame source handler starts stream session`() {
        val handler = FrameSourceVisionApiHandler(
            frameCoordinator = fakeCoordinator(
                snapshotSources = listOf(FakeFrameSource()),
                streamSources = listOf(
                    FakeFrameSource(
                        descriptor = FrameSourceDescriptor(
                            providerName = "snapshot_bridge_stream_source",
                            enabled = true,
                            detail = "bridge_to_snapshot_mode",
                            priority = 50,
                        ),
                        frame = CapturedFrame(
                            providerName = "snapshot_bridge_stream",
                            remotePath = "/data/local/tmp/stream-shot.png",
                            format = "png",
                            bytes = 11,
                            frameSourceType = "snapshot_bridge_stream:root_screencap",
                        ),
                    )
                ),
            ),
            frameAnalysisRuntime = FakeFrameAnalysisRuntime(),
        )

        val payload = handler.streamStart(
            buildJsonObject {
                put("intervalMs", 16)
            }
        )

        Thread.sleep(30)
        handler.streamStop()
        assertEquals("true", payload["running"]?.jsonPrimitive?.content)
        assertTrue((payload["intervalMs"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0) >= 16)
    }

    private fun disabledAccessibilityRuntime(): AccessibilityRuntime = object : AccessibilityRuntime {
        override fun state(): AccessibilityRuntimeState = AccessibilityRuntimeState(false, "accessibility", "disabled_for_test")
        override fun currentActivity(): com.dazecake.autodroidx.runtime.shell.FocusedComponent? = null
        override fun dumpUi(): String? = null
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

    private fun enabledRootRuntime(metadata: ScreenshotMetadata): RootRuntime = object : RootRuntime {
        override fun state(): RootRuntimeState = RootRuntimeState(true, "root", "root_available")
        override fun screenshot(): ScreenshotMetadata = metadata
        override fun inputTap(x: Int, y: Int): RootOperationResult? = null
        override fun inputSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int?): RootOperationResult? = null
        override fun inputText(text: String): RootOperationResult? = null
        override fun inputKeyevent(keyevent: String): RootOperationResult? = null
    }
}

private fun fakeCoordinator(
    snapshotSources: List<FrameSource>,
    streamSources: List<FrameSource> = emptyList(),
): VisionFrameCoordinator {
    val streamPipeline = StreamFrameSourcePipeline(streamSources)
    return VisionFrameCoordinator(
        snapshotPipeline = SnapshotFrameSourcePipeline(snapshotSources),
        streamPipeline = streamPipeline,
        streamSessionRuntime = StreamSessionRuntime(streamPipeline),
    )
}

private class FakeShellUiRuntime(
    private val screenshotMetadata: ScreenshotMetadata,
) : ShellUiRuntime(com.dazecake.autodroidx.runtime.shell.ShellCommandExecutor()) {
    override fun screenshot(): ScreenshotMetadata = screenshotMetadata
}

private class FakeFrameSource(
    private val descriptor: FrameSourceDescriptor = FrameSourceDescriptor(
        providerName = "root_frame_source",
        enabled = true,
        detail = "test",
        priority = 100,
    ),
    private val frame: CapturedFrame = CapturedFrame(
        providerName = "root",
        remotePath = "/data/local/tmp/mock-shot.png",
        format = "png",
        bytes = 128,
        frameSourceType = "root_screencap",
    ),
) : FrameSource {
    override fun descriptor(): FrameSourceDescriptor = descriptor

    override fun captureFrame(): CapturedFrame = frame
}

private class FakeFrameAnalysisRuntime : FrameAnalysisRuntime {
    override fun samplePixel(frame: CapturedFrame, x: Int, y: Int): PixelSample = PixelSample(
        x = x,
        y = y,
        color = RgbColor(0xD6, 0x4B, 0x3B),
    )

    override fun sampleRegion(frame: CapturedFrame, x: Int, y: Int, x2: Int, y2: Int): RegionSample =
        RegionSample(
            bounds = RegionBounds(x, y, x2, y2),
            sampleCount = 64,
            averageColor = RgbColor(0xD6, 0x4B, 0x3B),
        )

    override fun findColor(
        frame: CapturedFrame,
        target: RgbColor,
        tolerance: Int,
        x: Int?,
        y: Int?,
        x2: Int?,
        y2: Int?,
    ): ColorMatch = ColorMatch(
        target = target,
        tolerance = tolerance,
        matched = true,
        x = 21,
        y = 559,
        color = RgbColor(0xD6, 0x4B, 0x3B),
    )
}
