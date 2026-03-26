package com.dazecake.autodroidx.server.runtime

import com.dazecake.autodroidx.server.protocol.RuntimeMetadataDto
import com.dazecake.autodroidx.server.protocol.StageEventDto

object StructuredLogParser {
    private val stagePattern = Regex("""stage=([A-Z_]+)\s+message="([^"]*)"(.*)$""")
    private val fieldPattern = Regex("""([A-Za-z][A-Za-z0-9_]*)="([^"]*)"""")

    fun parse(lines: List<String>): List<StageEventDto> =
        lines.mapNotNull(::parseStageLine)

    fun extractMetadata(events: List<StageEventDto>): RuntimeMetadataDto? {
        val fields = events.firstOrNull { it.stage == "METADATA" }?.fields ?: return null

        return RuntimeMetadataDto(
            applicationId = fields.getValue("applicationId"),
            versionName = fields.getValue("versionName"),
            versionCode = fields.getValue("versionCode").toInt(),
            buildType = fields.getValue("buildType"),
            sdkInt = fields.getValue("sdkInt").toInt(),
            release = fields.getValue("release"),
            manufacturer = fields.getValue("manufacturer"),
            brand = fields.getValue("brand"),
            model = fields.getValue("model"),
            primaryAbi = fields.getValue("primaryAbi"),
            supportedAbis = fields.getValue("supportedAbis").split(',').filter(String::isNotBlank),
            capabilities = fields.getValue("capabilities").split(',').filter(String::isNotBlank),
        )
    }

    private fun parseStageLine(line: String): StageEventDto? {
        val payload = line.substringAfter("[adx]: INFO: ", missingDelimiterValue = "")
        if (payload.isBlank()) {
            return null
        }

        val match = stagePattern.find(payload) ?: return null
        val tail = match.groupValues[3]
        val fields = buildMap {
            fieldPattern.findAll(tail).forEach { field ->
                put(field.groupValues[1], field.groupValues[2])
            }
        }

        return StageEventDto(
            stage = match.groupValues[1],
            message = match.groupValues[2],
            fields = fields,
        )
    }
}
