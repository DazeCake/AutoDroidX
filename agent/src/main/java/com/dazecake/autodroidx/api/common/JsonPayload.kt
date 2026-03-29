package com.dazecake.autodroidx.api.common

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** API 层响应对象的统一序列化契约。 */
interface ApiPayload

@OptIn(ExperimentalSerializationApi::class)
@PublishedApi
internal val apiJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

internal inline fun <reified T> JsonObject.decodePayload(): T =
    apiJson.decodeFromJsonElement(this)

internal inline fun <reified T : ApiPayload> T.toJsonObject(): JsonObject =
    apiJson.encodeToJsonElement(this).jsonObject

/** 构造统一的“已接受执行”响应体。 */
internal fun acceptedPayload(fields: Map<String, String>): JsonObject = buildJsonObject {
    put("accepted", true)
    fields.forEach { (key, value) -> put(key, value) }
}

/** 从 JSON 中读取必填字符串字段。 */
internal fun JsonObject.requireString(key: String): String =
    this[key]?.jsonPrimitive?.contentOrNull ?: error("Missing string field: $key")

/** 从 JSON 中读取必填整数字段。 */
internal fun JsonObject.requireInt(key: String): Int =
    this[key]?.jsonPrimitive?.intOrNull ?: error("Missing int field: $key")

/** 从 JSON 中读取可选字符串字段，空串会被视为未设置。 */
internal fun JsonObject.optionalString(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull?.ifBlank { null }

/** 从 JSON 中读取可选整数字段。 */
internal fun JsonObject.optionalInt(key: String): Int? =
    this[key]?.jsonPrimitive?.intOrNull

/** 将字符串 map 规整成 JSON 对象，便于回传协议字段。 */
internal fun Map<String, String>.toJsonObject(): JsonObject = buildJsonObject {
    forEach { (key, value) -> put(key, JsonPrimitive(value)) }
}
