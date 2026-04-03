package com.dazecake.autodroidx.runner

import com.dazecake.autodroidx.api.core.ApiRegistry
import com.dazecake.autodroidx.api.core.getApi
import com.dazecake.autodroidx.api.common.decodePayload
import com.dazecake.autodroidx.api.common.toJsonObject
import com.dazecake.autodroidx.api.operation.OperationApi
import com.dazecake.autodroidx.api.operation.request.InputKeyeventRequest
import com.dazecake.autodroidx.api.operation.request.InputSwipeRequest
import com.dazecake.autodroidx.api.operation.request.InputTapRequest
import com.dazecake.autodroidx.api.operation.request.InputTextRequest
import com.dazecake.autodroidx.api.operation.request.LaunchAppRequest
import com.dazecake.autodroidx.api.operation.request.StopAppRequest
import com.dazecake.autodroidx.api.operation.request.TapUiResourceIdRequest
import com.dazecake.autodroidx.api.operation.request.TapUiTextRequest
import com.dazecake.autodroidx.api.system.SystemApi
import com.dazecake.autodroidx.api.vision.VisionApi
import com.dazecake.autodroidx.api.vision.request.FindColorRequest
import com.dazecake.autodroidx.api.vision.request.SamplePixelRequest
import com.dazecake.autodroidx.api.vision.request.SampleRegionRequest
import com.dazecake.autodroidx.api.vision.request.StreamRecentRequest
import com.dazecake.autodroidx.api.vision.request.StreamStartRequest
import com.dazecake.autodroidx.api.vision.request.WaitPixelRequest
import com.dazecake.autodroidx.runner.benchmark.BenchmarkColorReactionRunner
import com.dazecake.autodroidx.runner.benchmark.request.BenchmarkColorReactionRequest
import com.dazecake.autodroidx.runtime.AgentCommand
import com.dazecake.autodroidx.runtime.AgentExitCode
import com.dazecake.autodroidx.runtime.AgentJsonProtocol
import com.dazecake.autodroidx.runtime.CommandResultFrame
import com.dazecake.autodroidx.runtime.RuntimeMetadata
import kotlinx.serialization.json.JsonObject

internal class AgentRunner(
    private val metadata: RuntimeMetadata,
    private val port: Int,
    private val apiRegistry: ApiRegistry,
    private val benchmarkColorReactionRunner: BenchmarkColorReactionRunner,
) {
    private val systemApi: SystemApi
        get() = apiRegistry.getApi()

    private val operationApi: OperationApi
        get() = apiRegistry.getApi()

    private val visionApi: VisionApi
        get() = apiRegistry.getApi()

    fun run(command: String, payload: JsonObject): String = when (command) {
        "device_info", "device-info" -> CommandResultFrame(
            command = AgentCommand.DEVICE_INFO,
            exitCode = AgentExitCode.OK,
            metadata = metadata,
            nativeSummary = null,
        ).encode()
        "health" -> AgentJsonProtocol.ok("health", systemApi.health(port).toJsonObject())
        "current_activity", "current-activity" -> AgentJsonProtocol.ok(
            "current_activity",
            systemApi.currentActivity().toJsonObject(),
        )
        "foreground_app" -> AgentJsonProtocol.ok(
            "foreground_app",
            systemApi.foregroundApp().toJsonObject(),
        )
        "dump_ui" -> AgentJsonProtocol.ok("dump_ui", visionApi.dumpUi().toJsonObject())
        "screenshot" -> AgentJsonProtocol.ok("screenshot", visionApi.screenshot().toJsonObject())
        "sample_pixel" -> AgentJsonProtocol.ok("sample_pixel", visionApi.samplePixel(payload.decodePayload<SamplePixelRequest>()).toJsonObject())
        "sample_region" -> AgentJsonProtocol.ok("sample_region", visionApi.sampleRegion(payload.decodePayload<SampleRegionRequest>()).toJsonObject())
        "find_color" -> AgentJsonProtocol.ok("find_color", visionApi.findColor(payload.decodePayload<FindColorRequest>()).toJsonObject())
        "wait_pixel" -> AgentJsonProtocol.ok("wait_pixel", visionApi.waitPixel(payload.decodePayload<WaitPixelRequest>()).toJsonObject())
        "stream_start" -> AgentJsonProtocol.ok("stream_start", visionApi.streamStart(payload.decodePayload<StreamStartRequest>()).toJsonObject())
        "stream_status" -> AgentJsonProtocol.ok("stream_status", visionApi.streamStatus().toJsonObject())
        "stream_stop" -> AgentJsonProtocol.ok("stream_stop", visionApi.streamStop().toJsonObject())
        "stream_recent" -> AgentJsonProtocol.ok("stream_recent", visionApi.streamRecent(payload.decodePayload<StreamRecentRequest>()).toJsonObject())
        "benchmark_color_reaction" -> AgentJsonProtocol.ok(
            "benchmark_color_reaction",
            benchmarkColorReactionRunner.run(payload.decodePayload<BenchmarkColorReactionRequest>()).toJsonObject(),
        )
        "launch_app" -> AgentJsonProtocol.ok("launch_app", operationApi.launchApp(payload.decodePayload<LaunchAppRequest>()).toJsonObject())
        "stop_app" -> AgentJsonProtocol.ok("stop_app", operationApi.stopApp(payload.decodePayload<StopAppRequest>()).toJsonObject())
        "input_tap" -> AgentJsonProtocol.ok("input_tap", operationApi.inputTap(payload.decodePayload<InputTapRequest>()).toJsonObject())
        "input_swipe" -> AgentJsonProtocol.ok("input_swipe", operationApi.inputSwipe(payload.decodePayload<InputSwipeRequest>()).toJsonObject())
        "input_text" -> AgentJsonProtocol.ok("input_text", operationApi.inputText(payload.decodePayload<InputTextRequest>()).toJsonObject())
        "input_keyevent" -> AgentJsonProtocol.ok(
            "input_keyevent",
            operationApi.inputKeyevent(payload.decodePayload<InputKeyeventRequest>()).toJsonObject(),
        )
        "tap_ui_text" -> AgentJsonProtocol.ok("tap_ui_text", operationApi.tapUiText(payload.decodePayload<TapUiTextRequest>()).toJsonObject())
        "tap_ui_resource_id" -> AgentJsonProtocol.ok(
            "tap_ui_resource_id",
            operationApi.tapUiResourceId(payload.decodePayload<TapUiResourceIdRequest>()).toJsonObject(),
        )
        else -> AgentJsonProtocol.error(command, "unknown-command")
    }
}
