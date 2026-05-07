package com.dazecake.autodroidx.session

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
import com.dazecake.autodroidx.runner.AgentRunner
import com.dazecake.autodroidx.runner.benchmark.BenchmarkColorReactionRunner
import com.dazecake.autodroidx.runtime.RuntimeMetadata
import com.dazecake.autodroidx.runtime.vision.VisionFrameCoordinator
import com.dazecake.autodroidx.runtime.vision.snapshot.SnapshotFrameSourcePipeline
import com.dazecake.autodroidx.runtime.vision.stream.StreamFrameSourcePipeline
import com.dazecake.autodroidx.runtime.vision.stream.StreamSessionRuntime
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentSessionManagerTest {
    @Test
    fun `ping command stays in session layer`() {
        val manager = AgentSessionManager(fakeRunner())

        val result = manager.handle("ping", JsonObject(emptyMap()))

        assertTrue(result.keepRunning)
        assertTrue(result.response.contains("\"command\":\"ping\""))
        assertTrue(result.response.contains("\"pong\""))
    }

    @Test
    fun `shutdown command stops session loop`() {
        val manager = AgentSessionManager(fakeRunner())

        val result = manager.handle("shutdown", JsonObject(emptyMap()))

        assertFalse(result.keepRunning)
        assertTrue(result.response.contains("\"command\":\"shutdown\""))
    }

    @Test
    fun `shutdown notifies script and plugin managers`() {
        val scriptManager = FakeScriptManager()
        val pluginManager = FakePluginManager()
        val manager = AgentSessionManager(
            runner = fakeRunner(),
            scriptManager = scriptManager,
            pluginManager = pluginManager,
        )

        manager.handle("shutdown", JsonObject(emptyMap()))

        assertTrue(scriptManager.shutdownCalled)
        assertTrue(pluginManager.shutdownCalled)
    }

    @Test
    fun `script commands are handled in session layer`() {
        val scriptManager = FakeScriptManager()
        val manager = AgentSessionManager(
            runner = fakeRunner(),
            scriptManager = scriptManager,
        )

        val registerResult = manager.handle(
            "script_register",
            buildJsonObject {
                put("id", "alpha")
                put("entryPath", "/scripts/alpha.lua")
                put("autoStart", true)
            },
        )
        val loadResult = manager.handle(
            "script_load",
            buildJsonObject {
                put("id", "alpha")
            },
        )
        val startResult = manager.handle(
            "script_start",
            buildJsonObject {
                put("id", "alpha")
            },
        )
        val cancelResult = manager.handle(
            "script_cancel",
            buildJsonObject {
                put("id", "alpha")
            },
        )
        val disposeResult = manager.handle(
            "script_dispose",
            buildJsonObject {
                put("id", "alpha")
            },
        )
        val statusResult = manager.handle(
            "script_status",
            buildJsonObject {
                put("id", "alpha")
            },
        )
        val listResult = manager.handle("script_list", JsonObject(emptyMap()))
        val updateResult = manager.handle(
            "script_update",
            buildJsonObject {
                put("id", "alpha")
                put("state", "running")
                put("detail", "manual_start")
            },
        )

        assertTrue(registerResult.response.contains("\"command\":\"script_register\""))
        assertTrue(loadResult.response.contains("\"command\":\"script_load\""))
        assertTrue(startResult.response.contains("\"command\":\"script_start\""))
        assertTrue(cancelResult.response.contains("\"command\":\"script_cancel\""))
        assertTrue(disposeResult.response.contains("\"command\":\"script_dispose\""))
        assertTrue(statusResult.response.contains("\"command\":\"script_status\""))
        assertTrue(listResult.response.contains("\"command\":\"script_list\""))
        assertTrue(listResult.response.contains("\"scripts\""))
        assertTrue(updateResult.response.contains("\"state\":\"running\""))
        assertEquals("running", scriptManager.records.getValue("alpha").state)
    }

    @Test
    fun `plugin commands are handled in session layer`() {
        val pluginManager = FakePluginManager()
        val manager = AgentSessionManager(
            runner = fakeRunner(),
            pluginManager = pluginManager,
        )

        val registerResult = manager.handle(
            "plugin_register",
            buildJsonObject {
                put("id", "provider.demo")
                put("type", "runtime_provider_extension")
                put("capabilityMetadata", buildJsonArray {
                    add(JsonPrimitive("vision.stream"))
                    add(JsonPrimitive("operation.tap"))
                })
            },
        )
        val enableResult = manager.handle(
            "plugin_set_enabled",
            buildJsonObject {
                put("id", "provider.demo")
                put("enabled", true)
                put("detail", "loaded")
            },
        )
        val listResult = manager.handle("plugin_list", JsonObject(emptyMap()))

        assertTrue(registerResult.response.contains("\"command\":\"plugin_register\""))
        assertTrue(enableResult.response.contains("\"enabled\":true"))
        assertTrue(listResult.response.contains("\"plugins\""))
        assertTrue(pluginManager.records.getValue("provider.demo").enabled)
    }

    private fun fakeRunner(): AgentRunner {
        val systemApi = FakeSystemApi()
        val operationApi = FakeOperationApi()
        val visionApi = FakeVisionApi()
        val registry = DefaultApiRegistry().apply {
            registerApi(systemApi)
            registerApi(operationApi)
            registerApi(visionApi)
        }
        return AgentRunner(
            metadata = RuntimeMetadata(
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
            ),
            port = 27183,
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
}

private class FakeSystemApi : AbstractSystemApi(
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

    override fun currentActivity(): FocusedComponentPayload =
        FocusedComponentPayload(provider = "test", source = "test")

    override fun foregroundApp(): FocusedComponentPayload =
        FocusedComponentPayload(provider = "test", source = "test")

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

private class FakeVisionApi : AbstractVisionApi(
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
        StreamSessionResponse(false, request.intervalMs ?: 100, 0, 0, null, null, null, null, null, null, null, null)

    override fun streamStatus(): StreamSessionResponse =
        StreamSessionResponse(false, 100, 0, 0, null, null, null, null, null, null, null, null)

    override fun streamStop(): StreamSessionResponse =
        StreamSessionResponse(false, 100, 0, 0, null, null, null, null, null, null, null, null)

    override fun streamRecent(request: StreamRecentRequest): StreamRecentResponse =
        StreamRecentResponse(running = false, requestedLimit = request.limit, availableFrames = 0, frames = emptyList())
}

private class FakeScriptManager : ScriptManager {
    var shutdownCalled: Boolean = false
    val records = linkedMapOf<String, SessionScriptRecord>()

    override fun register(definition: SessionScriptDefinition): SessionScriptRecord =
        SessionScriptRecord(
            id = definition.id,
            entryPath = definition.entryPath,
            engine = definition.engine,
            autoStart = definition.autoStart,
            state = "registered",
            detail = null,
            updatedAtEpochMs = 1L,
        ).also { records[definition.id] = it }

    override fun status(scriptId: String): SessionScriptRecord =
        records.getValue(scriptId)

    override fun load(scriptId: String): SessionScriptRecord =
        records.getValue(scriptId).copy(
            state = "loaded",
            detail = "loaded",
            updatedAtEpochMs = 2L,
        ).also { records[scriptId] = it }

    override fun start(scriptId: String): SessionScriptRecord =
        records.getValue(scriptId).copy(
            state = "running",
            detail = "started",
            updatedAtEpochMs = 3L,
        ).also { records[scriptId] = it }

    override fun cancel(scriptId: String): SessionScriptRecord =
        records.getValue(scriptId).copy(
            state = "cancelled",
            detail = "cancelled",
            updatedAtEpochMs = 4L,
        ).also { records[scriptId] = it }

    override fun dispose(scriptId: String): SessionScriptRecord =
        records.getValue(scriptId).copy(
            state = "disposed",
            detail = "disposed",
            updatedAtEpochMs = 5L,
        ).also { records[scriptId] = it }

    override fun updateState(scriptId: String, state: String, detail: String?): SessionScriptRecord =
        records.getValue(scriptId).copy(
            state = state,
            detail = detail,
            updatedAtEpochMs = 2L,
        ).also { records[scriptId] = it }

    override fun snapshot(): List<SessionScriptRecord> = records.values.toList()

    override fun runtimeStates(): List<SessionRuntimeState> = emptyList()

    override fun onSessionShutdown() {
        shutdownCalled = true
    }
}

private class FakePluginManager : PluginManager {
    var shutdownCalled: Boolean = false
    val records = linkedMapOf<String, SessionPluginRecord>()

    override fun register(definition: SessionPluginDefinition): SessionPluginRecord =
        SessionPluginRecord(
            id = definition.id,
            type = definition.type,
            capabilityMetadata = definition.capabilityMetadata,
            enabled = false,
            detail = "registered",
            updatedAtEpochMs = 1L,
        ).also { records[definition.id] = it }

    override fun setEnabled(pluginId: String, enabled: Boolean, detail: String?): SessionPluginRecord =
        records.getValue(pluginId).copy(
            enabled = enabled,
            detail = detail,
            updatedAtEpochMs = 2L,
        ).also { records[pluginId] = it }

    override fun snapshot(): List<SessionPluginRecord> = records.values.toList()

    override fun runtimeStates(): List<SessionRuntimeState> = emptyList()

    override fun onSessionShutdown() {
        shutdownCalled = true
    }
}
