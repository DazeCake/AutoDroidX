package com.dazecake.autodroidx.runtime

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

data class CommandResultFrame(
    val command: AgentCommand,
    val exitCode: AgentExitCode,
    val metadata: RuntimeMetadata,
    val nativeSummary: String?,
) {
    fun encode(): String = buildJsonObject {
        put("status", "ok")
        put("command", command.wireName)
        put("payload", buildJsonObject {
            put("exitCode", exitCode.name)
            put("metadata", buildJsonObject {
                put("applicationId", metadata.applicationId)
                put("versionName", metadata.versionName)
                put("versionCode", metadata.versionCode)
                put("buildType", metadata.buildType)
                put("sdkInt", metadata.sdkInt)
                put("release", metadata.release)
                put("manufacturer", metadata.manufacturer)
                put("brand", metadata.brand)
                put("model", metadata.model)
                put("primaryAbi", metadata.primaryAbi)
                put(
                    "supportedAbis",
                    JsonArray(metadata.supportedAbis.map(::JsonPrimitive))
                )
                put(
                    "capabilities",
                    JsonArray(metadata.capabilities.map(::JsonPrimitive))
                )
            })
            nativeSummary?.let { put("nativeSummary", it) }
        })
    }.toString()
}

object AgentJsonProtocol {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseRequest(frame: String): AgentRequest? = runCatching {
        val jsonObject = json.parseToJsonElement(frame).jsonObject
        AgentRequest(
            command = jsonObject["command"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf(String::isNotEmpty),
            payload = jsonObject["payload"]?.jsonObject ?: JsonObject(emptyMap()),
        )
    }.getOrNull()

    fun pong(): String = ok(
        command = "ping",
        payload = buildJsonObject { put("message", "pong") },
    )

    fun ok(command: String, payload: JsonObject = JsonObject(emptyMap())): String =
        buildJsonObject {
            put("status", "ok")
            put("command", command)
            putJsonObject("payload") {
                payload.forEach { (key, value) -> put(key, value) }
            }
        }.toString()

    fun error(command: String?, message: String): String = buildJsonObject {
        put("status", "error")
        command?.let { put("command", it) }
        put("message", message)
    }.toString()
}

data class AgentRequest(
    val command: String?,
    val payload: JsonObject,
)

private val AgentCommand.wireName: String
    get() = name.lowercase()
