package com.dazecake.autodroidx.session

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
import com.dazecake.autodroidx.api.system.response.FocusedComponentPayload
import com.dazecake.autodroidx.api.system.response.HealthPayload
import com.dazecake.autodroidx.api.vision.request.FindColorRequest
import com.dazecake.autodroidx.api.vision.request.SamplePixelRequest
import com.dazecake.autodroidx.api.vision.request.SampleRegionRequest
import com.dazecake.autodroidx.api.vision.request.StreamRecentRequest
import com.dazecake.autodroidx.api.vision.request.StreamStartRequest
import com.dazecake.autodroidx.api.vision.response.DumpUiResponse
import com.dazecake.autodroidx.api.vision.response.FindColorResponse
import com.dazecake.autodroidx.api.vision.response.PixelSampleResponse
import com.dazecake.autodroidx.api.vision.response.RegionSampleResponse
import com.dazecake.autodroidx.api.vision.response.ScreenshotResponse
import com.dazecake.autodroidx.api.vision.response.StreamRecentResponse
import com.dazecake.autodroidx.api.vision.response.StreamSessionResponse
import com.dazecake.autodroidx.api.operation.OperationApi
import com.dazecake.autodroidx.api.system.SystemApi
import com.dazecake.autodroidx.api.vision.VisionApi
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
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
                put("entryPath", "/scripts/alpha.js")
                put("autoStart", true)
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

    private fun fakeRunner(): AgentRunner = AgentRunner(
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
        systemApi = fakeSystemApi(),
        operationApi = fakeOperationApi(),
        visionApi = fakeVisionApi(),
        benchmarkColorReactionRunner = BenchmarkColorReactionRunner(
            applicationId = "com.test",
            systemApi = fakeSystemApi(),
            operationApi = fakeOperationApi(),
            visionApi = fakeVisionApi(),
            frameCoordinator = VisionFrameCoordinator(
                snapshotPipeline = SnapshotFrameSourcePipeline(emptyList()),
                streamPipeline = StreamFrameSourcePipeline(emptyList()),
                streamSessionRuntime = StreamSessionRuntime(StreamFrameSourcePipeline(emptyList())),
            ),
        ),
    )
}

private fun fakeSystemApi(): SystemApi = object : SystemApi {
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
}

private fun fakeOperationApi(): OperationApi = object : OperationApi {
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

private fun fakeVisionApi(): VisionApi = object : VisionApi {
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

    override fun streamStart(request: StreamStartRequest): StreamSessionResponse =
        StreamSessionResponse(false, request.intervalMs ?: 100, 0, 0, null, null, null, null, null, null, null, null)

    override fun streamStatus(): StreamSessionResponse =
        StreamSessionResponse(false, 100, 0, 0, null, null, null, null, null, null, null, null)

    override fun streamStop(): StreamSessionResponse =
        StreamSessionResponse(false, 100, 0, 0, null, null, null, null, null, null, null, null)

    override fun streamRecent(request: StreamRecentRequest): StreamRecentResponse =
        StreamRecentResponse(running = false, requestedLimit = request.limit ?: 1, availableFrames = 0, frames = emptyList())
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
