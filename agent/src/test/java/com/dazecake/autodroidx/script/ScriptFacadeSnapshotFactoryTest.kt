package com.dazecake.autodroidx.script

import com.dazecake.autodroidx.api.core.ApiMetadata
import com.dazecake.autodroidx.api.core.ApiRegistryWriter
import com.dazecake.autodroidx.api.core.DefaultApiRegistry
import com.dazecake.autodroidx.api.operation.AbstractOperationApi
import com.dazecake.autodroidx.api.operation.request.InputKeyeventRequest
import com.dazecake.autodroidx.api.operation.request.InputSwipeRequest
import com.dazecake.autodroidx.api.operation.request.InputTapRequest
import com.dazecake.autodroidx.api.operation.request.InputTextRequest
import com.dazecake.autodroidx.api.operation.request.LaunchAppRequest
import com.dazecake.autodroidx.api.operation.request.StopAppRequest
import com.dazecake.autodroidx.api.operation.request.TapUiResourceIdRequest
import com.dazecake.autodroidx.api.operation.request.TapUiTextRequest
import com.dazecake.autodroidx.api.operation.response.InputKeyeventResponse
import com.dazecake.autodroidx.api.operation.response.InputSwipeResponse
import com.dazecake.autodroidx.api.operation.response.InputTapResponse
import com.dazecake.autodroidx.api.operation.response.InputTextResponse
import com.dazecake.autodroidx.api.operation.response.LaunchAppResponse
import com.dazecake.autodroidx.api.operation.response.StopAppResponse
import com.dazecake.autodroidx.api.operation.response.UiNodeActionResponse
import com.dazecake.autodroidx.api.system.AbstractSystemApi
import com.dazecake.autodroidx.api.system.request.BenchmarkColorReactionSnapshotRequest
import com.dazecake.autodroidx.api.system.request.PrepareBenchmarkColorReactionRequest
import com.dazecake.autodroidx.api.system.response.BenchmarkColorReactionSnapshotResponse
import com.dazecake.autodroidx.api.system.response.FocusedComponentPayload
import com.dazecake.autodroidx.api.system.response.HealthPayload
import com.dazecake.autodroidx.api.system.response.PrepareBenchmarkColorReactionResponse
import com.dazecake.autodroidx.api.vision.AbstractVisionApi
import com.dazecake.autodroidx.api.vision.request.FindColorRequest
import com.dazecake.autodroidx.api.vision.request.SamplePixelRequest
import com.dazecake.autodroidx.api.vision.request.SampleRegionRequest
import com.dazecake.autodroidx.api.vision.request.StreamRecentRequest
import com.dazecake.autodroidx.api.vision.request.StreamStartRequest
import com.dazecake.autodroidx.api.vision.request.WaitPixelRequest
import com.dazecake.autodroidx.api.vision.response.DumpUiResponse
import com.dazecake.autodroidx.api.vision.response.FindColorResponse
import com.dazecake.autodroidx.api.vision.response.PixelSampleResponse
import com.dazecake.autodroidx.api.vision.response.RegionSampleResponse
import com.dazecake.autodroidx.api.vision.response.ScreenshotResponse
import com.dazecake.autodroidx.api.vision.response.StreamRecentResponse
import com.dazecake.autodroidx.api.vision.response.StreamSessionResponse
import com.dazecake.autodroidx.api.vision.response.WaitPixelResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptFacadeSnapshotFactoryTest {
    @Test
    fun `snapshot exports benchmark commands required by lua runtime`() {
        val registry = DefaultApiRegistry().apply {
            registerApi(FakeOperationApi())
            registerApi(FakeVisionApi())
            registerApi(FakeSystemApi())
            freeze()
        }

        val snapshot = ScriptFacadeSnapshotFactory().create(
            registry = registry,
            version = 7L,
        )

        assertEquals(7L, snapshot.version)
        assertEquals(listOf("adx.operation", "adx.system", "adx.vision"), snapshot.namespaces.map { it.namespace })
        assertTrue(snapshot.commandNames().contains("operation.launch_app"))
        assertTrue(snapshot.commandNames().contains("operation.input_tap"))
        assertTrue(snapshot.commandNames().contains("vision.wait_pixel"))
        assertTrue(snapshot.commandNames().contains("system.health"))
        assertTrue(snapshot.commandNames().contains("system.prepare_benchmark_color_reaction"))
        assertTrue(snapshot.commandNames().contains("system.benchmark_color_reaction_snapshot"))
    }
}

private class FakeOperationApi : AbstractOperationApi(
    metadata = ApiMetadata(
        id = "operation",
        version = "1.0.0-test",
        command = "operation",
    )
) {
    override fun registerCommands(registry: ApiRegistryWriter) {
        command(registry, "launchApp")
        command(registry, "inputTap")
    }

    override fun inputTap(request: InputTapRequest): InputTapResponse =
        InputTapResponse(provider = "test", x = request.x, y = request.y)

    override fun inputSwipe(request: InputSwipeRequest): InputSwipeResponse =
        InputSwipeResponse(
            provider = "test",
            x = request.x,
            y = request.y,
            x2 = request.x2,
            y2 = request.y2,
            durationMs = request.durationMs,
        )

    override fun inputText(request: InputTextRequest): InputTextResponse =
        InputTextResponse(provider = "test", text = request.text)

    override fun inputKeyevent(request: InputKeyeventRequest): InputKeyeventResponse =
        InputKeyeventResponse(provider = "test", keyevent = request.keyevent)

    override fun tapUiText(request: TapUiTextRequest): UiNodeActionResponse =
        UiNodeActionResponse(
            selectorType = "text",
            selectorValue = request.text,
            matched = false,
            index = request.index,
            provider = "test",
        )

    override fun tapUiResourceId(request: TapUiResourceIdRequest): UiNodeActionResponse =
        UiNodeActionResponse(
            selectorType = "resource_id",
            selectorValue = request.resourceId,
            matched = false,
            index = request.index,
            provider = "test",
        )

    override fun launchApp(request: LaunchAppRequest): LaunchAppResponse =
        LaunchAppResponse(provider = "test", packageName = request.packageName, activityName = request.activityName)

    override fun stopApp(request: StopAppRequest): StopAppResponse =
        StopAppResponse(provider = "test", packageName = request.packageName)
}

private class FakeVisionApi : AbstractVisionApi(
    metadata = ApiMetadata(
        id = "vision",
        version = "1.0.0-test",
        command = "vision",
    )
) {
    override fun registerCommands(registry: ApiRegistryWriter) {
        command(registry, "samplePixel")
        command(registry, "waitPixel")
    }

    override fun dumpUi(): DumpUiResponse = DumpUiResponse(provider = "test", xml = "<hierarchy />", length = 13)

    override fun screenshot(): ScreenshotResponse =
        ScreenshotResponse(provider = "test", frameSourceType = "snapshot", format = "png", bytes = 0)

    override fun samplePixel(request: SamplePixelRequest): PixelSampleResponse =
        PixelSampleResponse(
            provider = "test",
            frameSourceType = "snapshot",
            format = "png",
            bytes = 0,
            x = request.x,
            y = request.y,
            red = 0,
            green = 0,
            blue = 0,
            hex = "#000000",
        )

    override fun sampleRegion(request: SampleRegionRequest): RegionSampleResponse =
        RegionSampleResponse(
            provider = "test",
            frameSourceType = "snapshot",
            format = "png",
            bytes = 0,
            x = request.x,
            y = request.y,
            x2 = request.x2,
            y2 = request.y2,
            width = request.x2 - request.x,
            height = request.y2 - request.y,
            sampleCount = 1,
            red = 0,
            green = 0,
            blue = 0,
            hex = "#000000",
        )

    override fun findColor(request: FindColorRequest): FindColorResponse =
        FindColorResponse(
            provider = "test",
            frameSourceType = "snapshot",
            format = "png",
            bytes = 0,
            targetHex = request.targetHex,
            tolerance = request.tolerance,
            matched = false,
        )

    override fun waitPixel(request: WaitPixelRequest): WaitPixelResponse =
        WaitPixelResponse(
            provider = "test",
            frameSourceType = "snapshot",
            format = "png",
            bytes = 0,
            targetHex = request.targetHex,
            tolerance = request.tolerance,
            matched = false,
            sequence = 0L,
            frameAcquireWaitMs = 0L,
            frameAnalysisMs = 0L,
            matchedFrameElapsedMs = 0L,
            matchedFrameListenerElapsedMs = 0L,
            matchedFrameSampledElapsedMs = 0L,
            resultReturnedElapsedMs = 0L,
            roiPreWaitMs = 0L,
            roiSessionBuildMs = 0L,
            roiSessionReused = false,
            roiLastFrameIntervalMs = 0L,
            roiAverageFrameIntervalMs = 0L,
        )

    override fun streamStart(request: StreamStartRequest): StreamSessionResponse =
        StreamSessionResponse(false, request.intervalMs ?: 100, 0, 0, null, null, null, null, null, null, null, null)

    override fun streamStatus(): StreamSessionResponse =
        StreamSessionResponse(false, 100, 0, 0, null, null, null, null, null, null, null, null)

    override fun streamStop(): StreamSessionResponse =
        StreamSessionResponse(false, 100, 0, 0, null, null, null, null, null, null, null, null)

    override fun streamRecent(request: StreamRecentRequest): StreamRecentResponse =
        StreamRecentResponse(running = false, requestedLimit = request.limit, availableFrames = 0, frames = emptyList())
}

private class FakeSystemApi : AbstractSystemApi(
    metadata = ApiMetadata(
        id = "system",
        version = "1.0.0-test",
        command = "system",
    )
) {
    override fun registerCommands(registry: ApiRegistryWriter) {
        command(registry, "health")
        command(registry, "prepareBenchmarkColorReaction")
        command(registry, "benchmarkColorReactionSnapshot")
    }

    override fun health(port: Int): HealthPayload = HealthPayload(
        pid = 1,
        port = port,
        provider = "test",
        startedAtEpochMs = 1L,
        uptimeMs = 2L,
        applicationId = "com.test",
        versionName = "1.0",
        versionCode = 1,
        sdkInt = 34,
        primaryAbi = "arm64-v8a",
        capabilities = listOf("test"),
        runtimeProviders = emptyList(),
    )

    override fun currentActivity(): FocusedComponentPayload =
        FocusedComponentPayload(provider = "test", source = "test")

    override fun foregroundApp(): FocusedComponentPayload =
        FocusedComponentPayload(provider = "test", source = "test")

    override fun prepareBenchmarkColorReaction(request: PrepareBenchmarkColorReactionRequest): PrepareBenchmarkColorReactionResponse =
        PrepareBenchmarkColorReactionResponse(runToken = 1L, applicationId = "com.test")

    override fun benchmarkColorReactionSnapshot(request: BenchmarkColorReactionSnapshotRequest): BenchmarkColorReactionSnapshotResponse? = null
}
