package com.dazecake.autodroidx.runtime.accessibility

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class AccessibilityBridgeRequest(
    val command: String?,
    val payload: JsonObject,
)

object AccessibilityBridgeProtocol {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseRequest(frame: String): AccessibilityBridgeRequest? = runCatching {
        val jsonObject = json.parseToJsonElement(frame).jsonObject
        AccessibilityBridgeRequest(
            command = jsonObject["command"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf(String::isNotEmpty),
            payload = jsonObject["payload"]?.jsonObject ?: JsonObject(emptyMap()),
        )
    }.getOrNull()

    fun encodeRequest(command: String, payload: JsonObject = JsonObject(emptyMap())): String = buildJsonObject {
        put("command", command)
        put("payload", payload)
    }.toString()

    fun ok(command: String, payload: JsonObject = JsonObject(emptyMap())): String = buildJsonObject {
        put("status", "ok")
        put("command", command)
        put("payload", payload)
    }.toString()

    fun error(command: String?, message: String): String = buildJsonObject {
        put("status", "error")
        command?.let { put("command", it) }
        put("message", message)
    }.toString()

    fun decodeResponse(frame: String): JsonObject =
        runCatching { json.parseToJsonElement(frame).jsonObject }
            .getOrElse { error("Invalid accessibility bridge response: ${it.message}") }
}
