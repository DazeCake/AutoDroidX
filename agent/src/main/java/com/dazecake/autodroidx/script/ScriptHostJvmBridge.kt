package com.dazecake.autodroidx.script

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

object ScriptHostJvmBridge {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @JvmStatic
    fun invoke(
        nativeHandle: Long,
        namespace: String,
        name: String,
        payloadJson: String,
    ): String {
        val payload = payloadJson
            .takeIf(String::isNotBlank)
            ?.let { json.parseToJsonElement(it).jsonObject }
            ?: JsonObject(emptyMap())
        return ScriptHostRegistry.invoke(
            nativeHandle = nativeHandle,
            namespace = namespace,
            name = name,
            payload = payload,
        ).toBridgeJsonElement().toString()
    }

    @JvmStatic
    fun invokeValue(
        nativeHandle: Long,
        namespace: String,
        name: String,
        payload: Any?,
    ): Any? =
        ScriptHostRegistry.invoke(
            nativeHandle = nativeHandle,
            namespace = namespace,
            name = name,
            payload = payload.toBridgeJsonObject(),
        ).toBridgeValue()

    @JvmStatic
    fun complete(
        nativeHandle: Long,
        detail: String?,
    ) {
        ScriptHostRegistry.complete(nativeHandle, detail)
    }

    @JvmStatic
    fun cancel(
        nativeHandle: Long,
        detail: String?,
    ) {
        ScriptHostRegistry.cancel(nativeHandle, detail)
    }

    @JvmStatic
    fun fail(
        nativeHandle: Long,
        detail: String?,
    ) {
        ScriptHostRegistry.fail(nativeHandle, detail)
    }
}
