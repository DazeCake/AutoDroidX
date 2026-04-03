package com.dazecake.autodroidx.runner

import com.dazecake.autodroidx.api.core.ApiMetadata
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
import com.dazecake.autodroidx.runner.benchmark.BenchmarkColorReactionRunner
import com.dazecake.autodroidx.runtime.RuntimeMetadata
import com.dazecake.autodroidx.runtime.vision.VisionFrameCoordinator
import com.dazecake.autodroidx.runtime.vision.snapshot.SnapshotFrameSourcePipeline
import com.dazecake.autodroidx.runtime.vision.stream.StreamFrameSourcePipeline
import com.dazecake.autodroidx.runtime.vision.stream.StreamSessionRuntime
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentRunnerTest {
    @Test
    fun `runner routes current activity to system api`() {
        val runner = createRunner(
            systemApi = FakeSystemApi(
                currentActivityPayload = FocusedComponentPayload(
                    packageName = "com.example",
                    activityName = "MainActivity",
                    componentName = "com.example/MainActivity",
                    provider = "test",
                    source = "test",
                    rawLine = "mock",
                )
            )
        )

        val response = runner.run("current_activity", JsonObject(emptyMap()))

        assertTrue(response.contains("\"command\":\"current_activity\""))
        assertTrue(response.contains("\"packageName\":\"com.example\""))
    }

    @Test
    fun `runner keeps device info compatibility frame`() {
        val runner = createRunner()

        val response = runner.run("device_info", JsonObject(emptyMap()))

        assertTrue(response.contains("\"command\":\"device_info\""))
        assertTrue(response.contains("\"metadata\""))
        assertTrue(response.contains("\"exitCode\":\"OK\""))
    }

    @Test
    fun `runner routes stream status to vision api`() {
        val runner = createRunner(
            visionApi = FakeVisionApi(
                streamStatusPayload = StreamSessionResponse(
                    running = true,
                    intervalMs = 16,
                    capturedFrames = 3,
                    bufferedFrames = 2,
                    lastCaptureEpochMs = null,
                    lastFrameIntervalMs = null,
                    averageFrameIntervalMs = null,
                    averageCaptureDurationMs = null,
                    maxCaptureDurationMs = null,
                    latestProvider = null,
                    latestFrameSourceType = null,
                    lastError = null,
                )
            )
        )

        val response = runner.run("stream_status", JsonObject(emptyMap()))

        assertTrue(response.contains("\"command\":\"stream_status\""))
        assertTrue(response.contains("\"running\":true"))
        assertTrue(response.contains("\"capturedFrames\":3"))
    }

    private fun createRunner(
        systemApi: FakeSystemApi = FakeSystemApi(),
        operationApi: FakeOperationApi = FakeOperationApi(),
        visionApi: FakeVisionApi = FakeVisionApi(),
    ): AgentRunner {
        val registry = DefaultApiRegistry()
        registry.registerApi(systemApi)
        registry.registerApi(operationApi)
        registry.registerApi(visionApi)
        return AgentRunner(
            metadata = fakeMetadata(),
            port = 12345,
            apiRegistry = registry,
            benchmarkColorReactionRunner = BenchmarkColorReactionRunner(
                applicationId = "com.test",
                systemApi = systemApi,
                operationApi = operationApi,
                visionApi = visionApi,
                frameCoordinator = VisionFrameCoordinator(
                    snapshotPipeline = SnapshotFrameSourcePipeline(emptyList()),
                    streamPipeline = StreamFrameSourcePipeline(emptyList()),
                    streamSessionRuntime = StreamSessionRuntime(StreamFrameSourcePipeline(emptyList())),
                ),
            ),
        )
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

private class FakeSystemApi(
    private val currentActivityPayload: FocusedComponentPayload = FocusedComponentPayload(
        provider = "test",
        source = "test",
    ),
) : AbstractSystemApi(
    metadata = ApiMetadata(
        id = "system",
        version = "1.0.0-test",
        command = "system",
    )
) {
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

    override fun currentActivity(): FocusedComponentPayload = currentActivityPayload

    override fun foregroundApp(): FocusedComponentPayload =
        FocusedComponentPayload(packageName = "com.example", provider = "test", source = "test")

    override fun prepareBenchmarkColorReaction(request: PrepareBenchmarkColorReactionRequest): PrepareBenchmarkColorReactionResponse =
        PrepareBenchmarkColorReactionResponse(runToken = 1L, applicationId = "com.test")

    override fun benchmarkColorReactionSnapshot(request: BenchmarkColorReactionSnapshotRequest): BenchmarkColorReactionSnapshotResponse =
        BenchmarkColorReactionSnapshotResponse(
            runToken = request.runToken,
            rounds = 1,
            completedRounds = 0,
            cycleId = 0,
            state = "idle",
            activityReady = false,
            blockCenterX = 0,
            blockCenterY = 0,
            armedAtMs = 0L,
            targetVisible = false,
            targetVisibleCycleId = 0,
            targetHex = "#000000",
            targetVisibleAtMs = 0L,
            targetClickedAtMs = 0L,
            currentUiFps = 0,
            averageUiFps = 0,
            maxUiFps = 0,
            frameSampleCount = 0L,
            targetVisibleUiFps = 0,
            lastCompletedCycleId = 0,
            lastCompletedArmedAtMs = 0L,
            lastCompletedVisibleAtMs = 0L,
            lastCompletedClickedAtMs = 0L,
            lastCompletedVisibleUiFps = 0,
            lastCompletedClickedUiFps = 0,
            lastLatencyMs = 0L,
        )
}

private class FakeOperationApi : AbstractOperationApi(
    metadata = ApiMetadata(
        id = "operation",
        version = "1.0.0-test",
        command = "operation",
    )
) {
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

private class FakeVisionApi(
    private val streamStatusPayload: StreamSessionResponse = StreamSessionResponse(
        running = false,
        intervalMs = 100,
        capturedFrames = 0,
        bufferedFrames = 0,
        lastCaptureEpochMs = null,
        lastFrameIntervalMs = null,
        averageFrameIntervalMs = null,
        averageCaptureDurationMs = null,
        maxCaptureDurationMs = null,
        latestProvider = null,
        latestFrameSourceType = null,
        lastError = null,
    ),
) : AbstractVisionApi(
    metadata = ApiMetadata(
        id = "vision",
        version = "1.0.0-test",
        command = "vision",
    )
) {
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
        streamStatusPayload.copy(intervalMs = request.intervalMs ?: streamStatusPayload.intervalMs)

    override fun streamStatus(): StreamSessionResponse = streamStatusPayload

    override fun streamStop(): StreamSessionResponse = streamStatusPayload.copy(running = false)

    override fun streamRecent(request: StreamRecentRequest): StreamRecentResponse =
        StreamRecentResponse(
            running = false,
            requestedLimit = request.limit,
            availableFrames = 0,
            frames = emptyList(),
        )
}
