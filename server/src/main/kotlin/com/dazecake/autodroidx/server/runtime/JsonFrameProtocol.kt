package com.dazecake.autodroidx.server.runtime

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.put

object JsonFrameProtocol {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun encodeRequest(command: String, payload: JsonObject = JsonObject(emptyMap())): String = buildJsonObject {
        put("command", command)
        putJsonObject("payload") {
            payload.forEach { (key, value) -> put(key, value) }
        }
    }.toString()

    fun decodeResponse(frame: String): JsonObject =
        runCatching { json.parseToJsonElement(frame).jsonObject }
            .getOrElse { error("Invalid JSON response from agent: ${it.message}") }
}
