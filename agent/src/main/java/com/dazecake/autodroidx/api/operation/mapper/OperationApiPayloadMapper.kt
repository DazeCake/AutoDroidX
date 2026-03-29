package com.dazecake.autodroidx.api.operation.mapper

import com.dazecake.autodroidx.api.common.optionalInt
import com.dazecake.autodroidx.api.common.optionalString
import com.dazecake.autodroidx.api.common.requireInt
import com.dazecake.autodroidx.api.common.requireString
import com.dazecake.autodroidx.api.operation.response.UiNodeActionResponse
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

internal fun unsupportedOperationHandler(): Nothing = error("Selected provider is not implemented yet")

internal fun JsonObject.toUiNodeActionResponse(): UiNodeActionResponse = UiNodeActionResponse(
    selectorType = requireString("selectorType"),
    selectorValue = requireString("selectorValue"),
    matched = this["matched"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
        ?: error("Missing boolean field: matched"),
    index = requireInt("index"),
    provider = optionalString("provider") ?: "accessibility",
    x = optionalInt("x"),
    y = optionalInt("y"),
    bounds = optionalString("bounds"),
    text = optionalString("text"),
    resourceId = optionalString("resourceId"),
)
