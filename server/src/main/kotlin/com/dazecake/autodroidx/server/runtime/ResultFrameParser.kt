package com.dazecake.autodroidx.server.runtime

import com.dazecake.autodroidx.server.protocol.AppControlResponse
import com.dazecake.autodroidx.server.protocol.CurrentActivityResponse
import com.dazecake.autodroidx.server.protocol.DeviceInfoResponse
import com.dazecake.autodroidx.server.protocol.DumpUiResponse
import com.dazecake.autodroidx.server.protocol.ForegroundAppResponse
import com.dazecake.autodroidx.server.protocol.HealthResponse
import com.dazecake.autodroidx.server.protocol.InputActionResponse
import com.dazecake.autodroidx.server.protocol.ProtocolVersion
import com.dazecake.autodroidx.server.protocol.RuntimeMetadataDto
import com.dazecake.autodroidx.server.protocol.ScreenshotResponse
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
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
            format = payload.requireString("format"),
            bytes = payload.requireInt("bytes"),
            remotePath = payload.requireString("remotePath"),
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
