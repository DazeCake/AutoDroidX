package com.dazecake.autodroidx.server.runtime

import com.dazecake.autodroidx.server.protocol.AppControlResponse
import com.dazecake.autodroidx.server.protocol.BenchmarkColorReactionResponse
import com.dazecake.autodroidx.server.protocol.BenchmarkColorReactionRoundResponse
import com.dazecake.autodroidx.server.protocol.CurrentActivityResponse
import com.dazecake.autodroidx.server.protocol.DeviceInfoResponse
import com.dazecake.autodroidx.server.protocol.DumpUiResponse
import com.dazecake.autodroidx.server.protocol.ForegroundAppResponse
import com.dazecake.autodroidx.server.protocol.HealthResponse
import com.dazecake.autodroidx.server.protocol.InputActionResponse
import com.dazecake.autodroidx.server.protocol.ProtocolVersion
import com.dazecake.autodroidx.server.protocol.RuntimeProviderState
import com.dazecake.autodroidx.server.protocol.RuntimeMetadataDto
import com.dazecake.autodroidx.server.protocol.ScreenshotResponse
import com.dazecake.autodroidx.server.protocol.ScriptListResponse
import com.dazecake.autodroidx.server.protocol.ScriptRecordResponse
import com.dazecake.autodroidx.server.protocol.ScriptStatusResponse
import com.dazecake.autodroidx.server.protocol.StreamSessionResponse
import com.dazecake.autodroidx.server.protocol.StreamRecentFramesResponse
import com.dazecake.autodroidx.server.protocol.StreamFrameMetadataResponse
import com.dazecake.autodroidx.server.protocol.UiNodeActionResponse
import com.dazecake.autodroidx.server.protocol.PluginListResponse
import com.dazecake.autodroidx.server.protocol.PluginRecordResponse
import com.dazecake.autodroidx.server.protocol.WaitPixelResponse
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

object ResultFrameParser {
    fun parseDeviceInfo(serial: String, frame: JsonObject): DeviceInfoResponse {
        val status = frame["status"]?.jsonPrimitive?.contentOrNull
        check(status == "ok") { "Agent returned non-ok status for device-info: $frame" }

        val payload = frame["payload"]?.jsonObject
            ?: error("Missing payload in device-info response: $frame")
        val metadataJson = payload["metadata"]?.jsonObject
            ?: error("Missing metadata in device-info response: $frame")
        val metadata = RuntimeMetadataDto(
            applicationId = metadataJson.requireString("applicationId"),
            versionName = metadataJson.requireString("versionName"),
            versionCode = metadataJson.requireInt("versionCode"),
            buildType = metadataJson.requireString("buildType"),
            sdkInt = metadataJson.requireInt("sdkInt"),
            release = metadataJson.requireString("release"),
            manufacturer = metadataJson.requireString("manufacturer"),
            brand = metadataJson.requireString("brand"),
            model = metadataJson.requireString("model"),
            primaryAbi = metadataJson.requireString("primaryAbi"),
            supportedAbis = metadataJson.requireStringList("supportedAbis"),
            capabilities = metadataJson.requireStringList("capabilities"),
        )

        return DeviceInfoResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            exitCode = payload.requireString("exitCode"),
            metadata = metadata,
        )
    }

    fun parseHealth(serial: String, frame: JsonObject): HealthResponse {
        val payload = requireOkPayload(frame, "health")
        return HealthResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            pid = payload.requireInt("pid"),
            port = payload.requireInt("port"),
            startedAtEpochMs = payload.requireLong("startedAtEpochMs"),
            uptimeMs = payload.requireLong("uptimeMs"),
            applicationId = payload.requireString("applicationId"),
            versionName = payload.requireString("versionName"),
            versionCode = payload.requireInt("versionCode"),
            sdkInt = payload.requireInt("sdkInt"),
            primaryAbi = payload.requireString("primaryAbi"),
            capabilities = payload.requireStringList("capabilities"),
            runtimeProviders = payload.optionalObjectList("runtimeProviders").map { item ->
                RuntimeProviderState(
                    name = item.requireString("name"),
                    enabled = item.requireBoolean("enabled"),
                    detail = item.optionalString("detail"),
                )
            },
        )
    }

    fun parseCurrentActivity(serial: String, frame: JsonObject): CurrentActivityResponse {
        val payload = requireOkPayload(frame, "current_activity")
        return CurrentActivityResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            packageName = payload.optionalString("packageName"),
            activityName = payload.optionalString("activityName"),
            componentName = payload.optionalString("componentName"),
            source = payload.requireString("source"),
            rawLine = payload.optionalString("rawLine"),
        )
    }

    fun parseDumpUi(serial: String, frame: JsonObject): DumpUiResponse {
        val payload = requireOkPayload(frame, "dump_ui")
        return DumpUiResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            xml = payload.requireString("xml"),
            length = payload.requireInt("length"),
        )
    }

    fun parseInputAction(serial: String, frame: JsonObject, command: String): InputActionResponse {
        val payload = requireOkPayload(frame, command)
        val details = payload.entries
            .filterNot { it.key == "accepted" }
            .associate { it.key to it.value.jsonPrimitive.content }
        return InputActionResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            command = command,
            accepted = payload.requireBoolean("accepted"),
            details = details,
        )
    }

    fun parseScreenshotMetadata(serial: String, frame: JsonObject): ScreenshotResponse {
        val payload = requireOkPayload(frame, "screenshot")
        return ScreenshotResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            provider = payload.requireString("provider"),
            frameSourceType = payload.optionalString("frameSourceType"),
            format = payload.requireString("format"),
            bytes = payload.requireInt("bytes"),
            remotePath = payload.optionalString("remotePath").orEmpty(),
            localPath = "",
        )
    }

    fun parseAppControl(serial: String, frame: JsonObject, command: String): AppControlResponse {
        val payload = requireOkPayload(frame, command)
        return AppControlResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            command = command,
            accepted = payload.requireBoolean("accepted"),
            packageName = payload.requireString("packageName"),
            activityName = payload.optionalString("activityName"),
        )
    }

    fun parseStreamSession(serial: String, frame: JsonObject, command: String): StreamSessionResponse {
        val payload = requireOkPayload(frame, command)
        return StreamSessionResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            running = payload.requireBoolean("running"),
            intervalMs = payload.requireInt("intervalMs"),
            capturedFrames = payload.requireLong("capturedFrames"),
            bufferedFrames = payload.requireInt("bufferedFrames"),
            lastCaptureEpochMs = payload.optionalLong("lastCaptureEpochMs")?.takeIf { it > 0L },
            lastFrameIntervalMs = payload.optionalLong("lastFrameIntervalMs")?.takeIf { it >= 0L },
            averageFrameIntervalMs = payload.optionalLong("averageFrameIntervalMs")?.takeIf { it >= 0L },
            averageCaptureDurationMs = payload.optionalLong("averageCaptureDurationMs")?.takeIf { it >= 0L },
            maxCaptureDurationMs = payload.optionalLong("maxCaptureDurationMs")?.takeIf { it >= 0L },
            latestProvider = payload.optionalString("latestProvider"),
            latestFrameSourceType = payload.optionalString("latestFrameSourceType"),
            lastError = payload.optionalString("lastError"),
        )
    }

    fun parseStreamRecent(serial: String, frame: JsonObject): StreamRecentFramesResponse {
        val payload = requireOkPayload(frame, "stream_recent")
        return StreamRecentFramesResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            running = payload.requireBoolean("running"),
            requestedLimit = payload.requireInt("requestedLimit"),
            availableFrames = payload.requireInt("availableFrames"),
            frames = payload.optionalObjectList("frames").map { item ->
                StreamFrameMetadataResponse(
                    sequence = item.requireLong("sequence"),
                    capturedAtEpochMs = item.requireLong("capturedAtEpochMs"),
                    provider = item.requireString("provider"),
                    frameSourceType = item.requireString("frameSourceType"),
                    format = item.requireString("format"),
                    bytes = item.requireInt("bytes"),
                    hasBitmap = item.requireBoolean("hasBitmap"),
                    remotePath = item.optionalString("remotePath"),
                )
            },
        )
    }

    fun parseWaitPixel(serial: String, frame: JsonObject): WaitPixelResponse {
        val payload = requireOkPayload(frame, "wait_pixel")
        return WaitPixelResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            targetHex = payload.requireString("targetHex"),
            tolerance = payload.requireInt("tolerance"),
            matched = payload.requireBoolean("matched"),
            x = payload.optionalInt("x"),
            y = payload.optionalInt("y"),
            red = payload.optionalInt("red"),
            green = payload.optionalInt("green"),
            blue = payload.optionalInt("blue"),
            hex = payload.optionalString("hex"),
            provider = payload.requireString("provider"),
            frameSourceType = payload.optionalString("frameSourceType"),
            sequence = payload.requireLong("sequence"),
            frameAcquireWaitMs = payload.requireLong("frameAcquireWaitMs"),
            frameAnalysisMs = payload.requireLong("frameAnalysisMs"),
            matchedFrameElapsedMs = payload.requireLong("matchedFrameElapsedMs"),
            matchedFrameListenerElapsedMs = payload.requireLong("matchedFrameListenerElapsedMs"),
            matchedFrameSampledElapsedMs = payload.requireLong("matchedFrameSampledElapsedMs"),
            resultReturnedElapsedMs = payload.requireLong("resultReturnedElapsedMs"),
            roiPreWaitMs = payload.requireLong("roiPreWaitMs"),
            roiSessionBuildMs = payload.requireLong("roiSessionBuildMs"),
            roiSessionReused = payload.requireBoolean("roiSessionReused"),
            roiLastFrameIntervalMs = payload.requireLong("roiLastFrameIntervalMs"),
            roiAverageFrameIntervalMs = payload.requireLong("roiAverageFrameIntervalMs"),
            localPath = "",
        )
    }

    fun parseScriptList(serial: String, frame: JsonObject): ScriptListResponse {
        val payload = requireOkPayload(frame, "script_list")
        return ScriptListResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            scripts = payload.optionalObjectList("scripts").map { item ->
                ScriptRecordResponse(
                    id = item.requireString("id"),
                    entryPath = item.requireString("entryPath"),
                    engine = item.requireString("engine"),
                    autoStart = item.requireBoolean("autoStart"),
                    state = item.requireString("state"),
                    detail = item.optionalString("detail"),
                    updatedAtEpochMs = item.requireLong("updatedAtEpochMs"),
                )
            },
        )
    }

    fun parseScriptStatus(serial: String, frame: JsonObject): ScriptStatusResponse {
        val payload = requireOkPayload(frame, "script_status")
        return ScriptStatusResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            script = ScriptRecordResponse(
                id = payload.requireString("id"),
                entryPath = payload.requireString("entryPath"),
                engine = payload.requireString("engine"),
                autoStart = payload.requireBoolean("autoStart"),
                state = payload.requireString("state"),
                detail = payload.optionalString("detail"),
                updatedAtEpochMs = payload.requireLong("updatedAtEpochMs"),
            ),
        )
    }

    fun parsePluginList(serial: String, frame: JsonObject): PluginListResponse {
        val payload = requireOkPayload(frame, "plugin_list")
        return PluginListResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            plugins = payload.optionalObjectList("plugins").map { item ->
                PluginRecordResponse(
                    id = item.requireString("id"),
                    type = item.requireString("type"),
                    capabilityMetadata = item.requireStringList("capabilityMetadata"),
                    enabled = item.requireBoolean("enabled"),
                    detail = item.optionalString("detail"),
                    updatedAtEpochMs = item.requireLong("updatedAtEpochMs"),
                )
            },
        )
    }

    fun parseForegroundApp(serial: String, frame: JsonObject): ForegroundAppResponse {
        val payload = requireOkPayload(frame, "foreground_app")
        return ForegroundAppResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            packageName = payload.optionalString("packageName"),
            activityName = payload.optionalString("activityName"),
            componentName = payload.optionalString("componentName"),
            source = payload.requireString("source"),
        )
    }

    fun parseUiNodeAction(serial: String, frame: JsonObject, command: String): UiNodeActionResponse {
        val payload = requireOkPayload(frame, command)
        return UiNodeActionResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            command = command,
            selectorType = payload.requireString("selectorType"),
            selectorValue = payload.requireString("selectorValue"),
            matched = payload.requireBoolean("matched"),
            index = payload.requireInt("index"),
            x = payload.optionalInt("x"),
            y = payload.optionalInt("y"),
            bounds = payload.optionalString("bounds"),
            text = payload.optionalString("text"),
            resourceId = payload.optionalString("resourceId"),
        )
    }

    fun parseBenchmarkColorReaction(
        serial: String,
        frame: JsonObject,
        markdownReportPath: String,
    ): BenchmarkColorReactionResponse {
        val payload = requireOkPayload(frame, "benchmark_color_reaction")
        return BenchmarkColorReactionResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            packageName = payload.requireString("packageName"),
            success = payload.requireBoolean("success"),
            rounds = payload.requireInt("rounds"),
            completedRounds = payload.requireInt("completedRounds"),
            streamIntervalMs = payload.requireInt("streamIntervalMs"),
            targetHex = payload.requireString("targetHex"),
            tolerance = payload.requireInt("tolerance"),
            atomicWaitStrategy = payload.requireString("atomicWaitStrategy"),
            totalDurationMs = payload.requireLong("totalDurationMs"),
            averageObservationLatencyMs = payload.requireLong("averageObservationLatencyMs"),
            averageDispatchLatencyMs = payload.requireLong("averageDispatchLatencyMs"),
            averageEndToEndLatencyMs = payload.requireLong("averageEndToEndLatencyMs"),
            minEndToEndLatencyMs = payload.requireLong("minEndToEndLatencyMs"),
            maxEndToEndLatencyMs = payload.requireLong("maxEndToEndLatencyMs"),
            averageFindColorLatencyMs = payload.requireLong("averageFindColorLatencyMs"),
            averageFrameAcquireWaitMs = payload.requireLong("averageFrameAcquireWaitMs"),
            averageFrameAnalysisMs = payload.requireLong("averageFrameAnalysisMs"),
            averageCompletionLatencyMs = payload.requireLong("averageCompletionLatencyMs"),
            averageUiRenderFps = payload.requireInt("averageUiRenderFps"),
            maxUiRenderFps = payload.requireInt("maxUiRenderFps"),
            averageVisibleUiFps = payload.requireInt("averageVisibleUiFps"),
            averageClickedUiFps = payload.requireInt("averageClickedUiFps"),
            averageRoiFrameIntervalMs = payload.requireLong("averageRoiFrameIntervalMs"),
            lastRoiFrameIntervalMs = payload.requireLong("lastRoiFrameIntervalMs"),
            averageStreamFrameIntervalMs = payload.optionalLong("averageStreamFrameIntervalMs"),
            averageStreamCaptureDurationMs = payload.optionalLong("averageStreamCaptureDurationMs"),
            maxStreamCaptureDurationMs = payload.optionalLong("maxStreamCaptureDurationMs"),
            averageBridgeFrameIntervalMs = payload.optionalLong("averageBridgeFrameIntervalMs"),
            frameSourceType = payload.optionalString("frameSourceType"),
            clickProvider = payload.optionalString("clickProvider"),
            roundsResult = payload.optionalObjectList("roundsResult").map { item ->
                BenchmarkColorReactionRoundResponse(
                    roundIndex = item.requireInt("roundIndex"),
                    targetVisibleAtMs = item.requireLong("targetVisibleAtMs"),
                    detectedAtMs = item.requireLong("detectedAtMs"),
                    clickDispatchedAtMs = item.requireLong("clickDispatchedAtMs"),
                    clickCompletedAtMs = item.requireLong("clickCompletedAtMs"),
                    observationLatencyMs = item.requireLong("observationLatencyMs"),
                    dispatchLatencyMs = item.requireLong("dispatchLatencyMs"),
                    endToEndLatencyMs = item.requireLong("endToEndLatencyMs"),
                    findColorLatencyMs = item.requireLong("findColorLatencyMs"),
                    appActionLatencyMs = item.requireLong("appActionLatencyMs"),
                    appRenderedFrameCount = item["appRenderedFrameCount"]?.jsonPrimitive?.doubleOrNull
                        ?: error("Missing double field: appRenderedFrameCount"),
                    singleFrameAcquireMs = item.requireLong("singleFrameAcquireMs"),
                    singlePointActionMs = item.requireLong("singlePointActionMs"),
                    frameAcquireWaitMs = item.requireLong("frameAcquireWaitMs"),
                    frameAnalysisMs = item.requireLong("frameAnalysisMs"),
                    roiLastFrameIntervalMs = item.requireLong("roiLastFrameIntervalMs"),
                    roiAverageFrameIntervalMs = item.requireLong("roiAverageFrameIntervalMs"),
                    completionLatencyMs = item.requireLong("completionLatencyMs"),
                    targetVisibleUiFps = item.requireInt("targetVisibleUiFps"),
                    clickCompletedUiFps = item.requireInt("clickCompletedUiFps"),
                    matchedX = item.requireInt("matchedX"),
                    matchedY = item.requireInt("matchedY"),
                    matchedHex = item.requireString("matchedHex"),
                    frameSourceType = item.requireString("frameSourceType"),
                    clickProvider = item.requireString("clickProvider"),
                )
            },
            markdownReportPath = markdownReportPath,
        )
    }

    private fun requireOkPayload(frame: JsonObject, command: String): JsonObject {
        val status = frame["status"]?.jsonPrimitive?.contentOrNull
        check(status == "ok") { "Agent returned non-ok status for $command: $frame" }
        return frame["payload"]?.jsonObject
            ?: error("Missing payload in $command response: $frame")
    }
}

private fun JsonObject.requireString(key: String): String =
    this[key]?.jsonPrimitive?.contentOrNull ?: error("Missing string field: $key")

private fun JsonObject.requireInt(key: String): Int =
    this[key]?.jsonPrimitive?.intOrNull ?: error("Missing int field: $key")

private fun JsonObject.requireLong(key: String): Long =
    this[key]?.jsonPrimitive?.longOrNull ?: error("Missing long field: $key")

private fun JsonObject.requireStringList(key: String): List<String> =
    this[key]?.jsonArray?.map { it.jsonPrimitive.content } ?: error("Missing array field: $key")

private fun JsonObject.optionalString(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull?.ifBlank { null }

private fun JsonObject.requireBoolean(key: String): Boolean =
    this[key]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
        ?: error("Missing boolean field: $key")

private fun JsonObject.optionalInt(key: String): Int? =
    this[key]?.jsonPrimitive?.intOrNull

private fun JsonObject.optionalLong(key: String): Long? =
    this[key]?.jsonPrimitive?.longOrNull

private fun JsonObject.optionalObjectList(key: String): List<JsonObject> =
    this[key]?.jsonArray?.map { it.jsonObject }.orEmpty()
