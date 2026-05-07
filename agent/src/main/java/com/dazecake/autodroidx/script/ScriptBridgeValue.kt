package com.dazecake.autodroidx.script

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal fun Any?.toBridgeJsonObject(): JsonObject = when (this) {
    null -> JsonObject(emptyMap())
    is JsonObject -> this
    is Map<*, *> -> bridgeMapToJsonObject(this)
    else -> error("Script bridge payload must be an object or null, but was ${this::class.java.name}")
}

internal fun Any?.toBridgeJsonElement(): JsonElement = when (this) {
    null -> JsonNull
    is JsonElement -> this
    is Map<*, *> -> bridgeMapToJsonObject(this)
    is List<*> -> JsonArray(map { it.toBridgeJsonElement() })
    is String -> JsonPrimitive(this)
    is Boolean -> JsonPrimitive(this)
    is Number -> JsonPrimitive(this)
    else -> JsonPrimitive(toString())
}

internal fun JsonElement.toBridgeValue(): Any? = when (this) {
    JsonNull -> null
    is JsonObject -> entries.associate { (key, value) -> key to value.toBridgeValue() }
    is JsonArray -> map { it.toBridgeValue() }
    is JsonPrimitive -> when {
        isString -> content
        contentOrNull?.toBooleanStrictOrNull() != null -> content.toBooleanStrict()
        contentOrNull?.toLongOrNull() != null -> content.toLong()
        contentOrNull?.toDoubleOrNull() != null -> content.toDouble()
        else -> content
    }
}

private fun bridgeMapToJsonObject(value: Map<*, *>): JsonObject =
    JsonObject(
        value.entries.associate { (key, entryValue) ->
            key.toString() to entryValue.toBridgeJsonElement()
        }
    )
