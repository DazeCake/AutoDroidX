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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptHostJvmBridgeTest {
    @Test
    fun `bridge invokes script host and operation dispatcher`() {
        val registry = DefaultApiRegistry().apply {
            registerApi(BridgeOperationApi())
            registerApi(BridgeVisionApi())
            registerApi(BridgeSystemApi())
            freeze()
        }
        val manager = DefaultScriptManager(
            engineBridge = BridgeScriptEngineBridge(),
            apiRegistry = registry,
            clock = { 100L },
        )
        manager.register(ScriptDefinition(id = "alpha", entryPath = "/scripts/alpha.lua"))
        manager.startRecord("alpha")

        val describe = Json.parseToJsonElement(
            ScriptHostJvmBridge.invoke(1L, "adx.script", "describe", "{}")
        ).jsonObject
        val launchApp = Json.parseToJsonElement(
            ScriptHostJvmBridge.invoke(
                1L,
                "adx.operation",
                "launch_app",
                """{"packageName":"com.example.demo"}""",
            )
        ).jsonObject

        assertEquals(100L, describe["version"]?.jsonPrimitive?.content?.toLong())
        assertTrue(describe["namespaces"] != null)
        assertEquals("bridge", launchApp["provider"]?.jsonPrimitive?.content)
        assertEquals("com.example.demo", launchApp["packageName"]?.jsonPrimitive?.content)
    }

    @Test
    fun `bridge invokes vision and system dispatcher`() {
        val registry = DefaultApiRegistry().apply {
            registerApi(BridgeOperationApi())
            registerApi(BridgeVisionApi())
            registerApi(BridgeSystemApi())
            freeze()
        }
        val manager = DefaultScriptManager(
            engineBridge = BridgeScriptEngineBridge(),
            apiRegistry = registry,
            clock = { 100L },
        )
        manager.register(ScriptDefinition(id = "alpha", entryPath = "/scripts/alpha.lua"))
        manager.startRecord("alpha")

        val samplePixel = Json.parseToJsonElement(
            ScriptHostJvmBridge.invoke(
                1L,
                "adx.vision",
                "sample_pixel",
                """{"x":12,"y":34}""",
            )
        ).jsonObject
        val health = Json.parseToJsonElement(
            ScriptHostJvmBridge.invoke(
                1L,
                "adx.system",
                "health",
                """{"port":7912}""",
            )
        ).jsonObject

        assertEquals("bridge", samplePixel["provider"]?.jsonPrimitive?.content)
        assertEquals("12", samplePixel["x"]?.jsonPrimitive?.content)
        assertEquals("7912", health["port"]?.jsonPrimitive?.content)
        assertEquals("bridge", health["provider"]?.jsonPrimitive?.content)
    }

    @Test
    fun `bridge dispatches benchmark lua api set`() {
        val registry = DefaultApiRegistry().apply {
            registerApi(BridgeOperationApi())
            registerApi(BridgeVisionApi())
            registerApi(BridgeSystemApi())
            freeze()
        }
        val manager = DefaultScriptManager(
            engineBridge = BridgeScriptEngineBridge(),
            apiRegistry = registry,
            clock = { 100L },
        )
        manager.register(ScriptDefinition(id = "alpha", entryPath = "/scripts/benchmark.lua"))
        manager.startRecord("alpha")

        val prepared = Json.parseToJsonElement(
            ScriptHostJvmBridge.invoke(
                1L,
                "adx.system",
                "prepare_benchmark_color_reaction",
                """{"rounds":10,"targetHex":"#FF4DDB"}""",
            )
        ).jsonObject
        val waitPixel = Json.parseToJsonElement(
            ScriptHostJvmBridge.invoke(
                1L,
                "adx.vision",
                "wait_pixel",
                """{"targetHex":"#FF4DDB","tolerance":18,"x":120,"y":240,"timeoutMs":5000,"pollMs":1,"strategy":"full_frame"}""",
            )
        ).jsonObject
        val tap = Json.parseToJsonElement(
            ScriptHostJvmBridge.invoke(
                1L,
                "adx.operation",
                "input_tap",
                """{"x":120,"y":240}""",
            )
        ).jsonObject
        val snapshot = Json.parseToJsonElement(
            ScriptHostJvmBridge.invoke(
                1L,
                "adx.system",
                "benchmark_color_reaction_snapshot",
                """{"runToken":1}""",
            )
        ).jsonObject

        assertEquals("bridge.app", prepared["applicationId"]?.jsonPrimitive?.content)
        assertEquals("false", waitPixel["matched"]?.jsonPrimitive?.content)
        assertEquals("snapshot", waitPixel["frameSourceType"]?.jsonPrimitive?.content)
        assertEquals("bridge", tap["provider"]?.jsonPrimitive?.content)
        assertEquals("120", tap["x"]?.jsonPrimitive?.content)
        assertEquals("1", snapshot["runToken"]?.jsonPrimitive?.content)
        assertFalse(snapshot.isEmpty())
    }

    @Test
    fun `bridge lifecycle callbacks update script state`() {
        val registry = DefaultApiRegistry().apply {
            registerApi(BridgeOperationApi())
            freeze()
        }
        val manager = DefaultScriptManager(
            engineBridge = BridgeScriptEngineBridge(),
            apiRegistry = registry,
            clock = { 100L },
        )
        manager.register(ScriptDefinition(id = "alpha", entryPath = "/scripts/alpha.lua"))
        manager.startRecord("alpha")

        ScriptHostJvmBridge.complete(1L, "lua_main_returned")

        val status = manager.status("alpha")
        assertEquals("completed", status.state)
        assertEquals("lua_main_returned", status.detail)
    }
}

private class BridgeScriptEngineBridge : ScriptEngineBridge {
    override fun createRuntime(definition: ScriptDefinition): ScriptRuntimeHandle =
        ScriptRuntimeHandle(
            nativeHandle = 1L,
            scriptId = definition.id,
            engine = definition.engine,
            backend = "lua",
        )

    override fun load(runtime: ScriptRuntimeHandle): String = "loaded"

    override fun installFacade(
        runtime: ScriptRuntimeHandle,
        facadeSnapshot: ScriptFacadeSnapshot,
    ): String = "installed"

    override fun start(runtime: ScriptRuntimeHandle): String = "started"

    override fun cancel(runtime: ScriptRuntimeHandle): String = "cancelled"

    override fun dispose(runtime: ScriptRuntimeHandle): String = "disposed"
}

private class BridgeOperationApi : AbstractOperationApi(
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
        InputTapResponse(provider = "bridge", x = request.x, y = request.y)

    override fun inputSwipe(request: InputSwipeRequest): InputSwipeResponse =
        InputSwipeResponse(provider = "bridge", x = request.x, y = request.y, x2 = request.x2, y2 = request.y2, durationMs = request.durationMs)

    override fun inputText(request: InputTextRequest): InputTextResponse =
        InputTextResponse(provider = "bridge", text = request.text)

    override fun inputKeyevent(request: InputKeyeventRequest): InputKeyeventResponse =
        InputKeyeventResponse(provider = "bridge", keyevent = request.keyevent)

    override fun tapUiText(request: TapUiTextRequest): UiNodeActionResponse =
        UiNodeActionResponse(selectorType = "text", selectorValue = request.text, matched = false, index = request.index, provider = "bridge")

    override fun tapUiResourceId(request: TapUiResourceIdRequest): UiNodeActionResponse =
        UiNodeActionResponse(selectorType = "resource_id", selectorValue = request.resourceId, matched = false, index = request.index, provider = "bridge")

    override fun launchApp(request: LaunchAppRequest): LaunchAppResponse =
        LaunchAppResponse(provider = "bridge", packageName = request.packageName, activityName = request.activityName)

    override fun stopApp(request: StopAppRequest): StopAppResponse =
        StopAppResponse(provider = "bridge", packageName = request.packageName)
}

private class BridgeVisionApi : AbstractVisionApi(
    metadata = ApiMetadata(
        id = "vision",
        version = "1.0.0-test",
        command = "vision",
    )
) {
    override fun registerCommands(registry: ApiRegistryWriter) {
        command(registry, "dumpUi")
        command(registry, "screenshot")
        command(registry, "samplePixel")
        command(registry, "sampleRegion")
        command(registry, "findColor")
        command(registry, "waitPixel")
        command(registry, "streamStart")
        command(registry, "streamStatus")
        command(registry, "streamStop")
        command(registry, "streamRecent")
    }

    override fun dumpUi(): DumpUiResponse =
        DumpUiResponse(provider = "bridge", xml = "<hierarchy />", length = 13)

    override fun screenshot(): ScreenshotResponse =
        ScreenshotResponse(provider = "bridge", frameSourceType = "snapshot", format = "png", bytes = 1)

    override fun samplePixel(request: SamplePixelRequest): PixelSampleResponse =
        PixelSampleResponse(
            provider = "bridge",
            frameSourceType = "snapshot",
            format = "png",
            bytes = 1,
            x = request.x,
            y = request.y,
            red = 1,
            green = 2,
            blue = 3,
            hex = "#010203",
        )

    override fun sampleRegion(request: SampleRegionRequest): RegionSampleResponse =
        RegionSampleResponse(
            provider = "bridge",
            frameSourceType = "snapshot",
            format = "png",
            bytes = 1,
            x = request.x,
            y = request.y,
            x2 = request.x2,
            y2 = request.y2,
            width = request.x2 - request.x,
            height = request.y2 - request.y,
            sampleCount = 1,
            red = 1,
            green = 2,
            blue = 3,
            hex = "#010203",
        )

    override fun findColor(request: FindColorRequest): FindColorResponse =
        FindColorResponse(
            provider = "bridge",
            frameSourceType = "snapshot",
            format = "png",
            bytes = 1,
            targetHex = request.targetHex,
            tolerance = request.tolerance,
            matched = false,
        )

    override fun waitPixel(request: WaitPixelRequest): WaitPixelResponse =
        WaitPixelResponse(
            provider = "bridge",
            frameSourceType = "snapshot",
            format = "png",
            bytes = 1,
            targetHex = request.targetHex,
            tolerance = request.tolerance,
            matched = false,
            sequence = 1L,
            frameAcquireWaitMs = 1L,
            frameAnalysisMs = 1L,
            matchedFrameElapsedMs = 1L,
            matchedFrameListenerElapsedMs = 1L,
            matchedFrameSampledElapsedMs = 1L,
            resultReturnedElapsedMs = 1L,
            roiPreWaitMs = 0L,
            roiSessionBuildMs = 0L,
            roiSessionReused = false,
            roiLastFrameIntervalMs = 0L,
            roiAverageFrameIntervalMs = 0L,
        )

    override fun streamStart(request: StreamStartRequest): StreamSessionResponse =
        StreamSessionResponse(true, request.intervalMs ?: 16, 1, 1, 1L, 1L, 1L, 1L, 1L, "bridge", "stream", null)

    override fun streamStatus(): StreamSessionResponse =
        StreamSessionResponse(true, 16, 1, 1, 1L, 1L, 1L, 1L, 1L, "bridge", "stream", null)

    override fun streamStop(): StreamSessionResponse =
        StreamSessionResponse(false, 16, 1, 1, 1L, 1L, 1L, 1L, 1L, "bridge", "stream", null)

    override fun streamRecent(request: StreamRecentRequest): StreamRecentResponse =
        StreamRecentResponse(running = true, requestedLimit = request.limit, availableFrames = 0, frames = emptyList())
}

private class BridgeSystemApi : AbstractSystemApi(
    metadata = ApiMetadata(
        id = "system",
        version = "1.0.0-test",
        command = "system",
    )
) {
    override fun registerCommands(registry: ApiRegistryWriter) {
        command(registry, "health")
        command(registry, "currentActivity")
        command(registry, "foregroundApp")
        command(registry, "prepareBenchmarkColorReaction")
        command(registry, "benchmarkColorReactionSnapshot")
    }

    override fun health(port: Int): HealthPayload = HealthPayload(
        pid = 1,
        port = port,
        provider = "bridge",
        startedAtEpochMs = 1L,
        uptimeMs = 2L,
        applicationId = "com.test",
        versionName = "1.0",
        versionCode = 1,
        sdkInt = 34,
        primaryAbi = "arm64-v8a",
        capabilities = listOf("script"),
        runtimeProviders = emptyList(),
    )

    override fun currentActivity(): FocusedComponentPayload =
        FocusedComponentPayload(packageName = "com.test", activityName = "MainActivity", provider = "bridge", source = "activity")

    override fun foregroundApp(): FocusedComponentPayload =
        FocusedComponentPayload(packageName = "com.test", provider = "bridge", source = "foreground")

    override fun prepareBenchmarkColorReaction(request: PrepareBenchmarkColorReactionRequest): PrepareBenchmarkColorReactionResponse =
        PrepareBenchmarkColorReactionResponse(runToken = 1L, applicationId = "bridge.app")

    override fun benchmarkColorReactionSnapshot(request: BenchmarkColorReactionSnapshotRequest): BenchmarkColorReactionSnapshotResponse =
        BenchmarkColorReactionSnapshotResponse(
            runToken = request.runToken,
            rounds = 10,
            completedRounds = 1,
            cycleId = 2,
            state = "cooldown",
            activityReady = true,
            blockCenterX = 120,
            blockCenterY = 240,
            armedAtMs = 100L,
            targetVisible = false,
            targetVisibleCycleId = 1,
            targetHex = "#FF4DDB",
            targetVisibleAtMs = 110L,
            targetClickedAtMs = 125L,
            currentUiFps = 60,
            averageUiFps = 58,
            maxUiFps = 60,
            frameSampleCount = 12L,
            targetVisibleUiFps = 60,
            lastCompletedCycleId = 1,
            lastCompletedArmedAtMs = 100L,
            lastCompletedVisibleAtMs = 110L,
            lastCompletedClickedAtMs = 125L,
            lastCompletedVisibleUiFps = 60,
            lastCompletedClickedUiFps = 60,
            lastLatencyMs = 15L,
            lastTapAccepted = true,
            lastTapReason = "accepted",
        )
}
