package com.dazecake.autodroidx.script

import com.dazecake.autodroidx.api.common.decodePayload
import com.dazecake.autodroidx.api.common.toJsonObject
import com.dazecake.autodroidx.api.core.ApiRegistry
import com.dazecake.autodroidx.api.core.getApi
import com.dazecake.autodroidx.api.operation.OperationApi
import com.dazecake.autodroidx.api.operation.request.InputKeyeventRequest
import com.dazecake.autodroidx.api.operation.request.InputSwipeRequest
import com.dazecake.autodroidx.api.operation.request.InputTapRequest
import com.dazecake.autodroidx.api.operation.request.InputTextRequest
import com.dazecake.autodroidx.api.operation.request.LaunchAppRequest
import com.dazecake.autodroidx.api.operation.request.StopAppRequest
import com.dazecake.autodroidx.api.operation.request.TapUiResourceIdRequest
import com.dazecake.autodroidx.api.operation.request.TapUiTextRequest
import com.dazecake.autodroidx.api.system.SystemApi
import com.dazecake.autodroidx.api.system.request.BenchmarkColorReactionSnapshotRequest
import com.dazecake.autodroidx.api.system.request.PrepareBenchmarkColorReactionRequest
import com.dazecake.autodroidx.api.vision.VisionApi
import com.dazecake.autodroidx.api.vision.request.FindColorRequest
import com.dazecake.autodroidx.api.vision.request.SamplePixelRequest
import com.dazecake.autodroidx.api.vision.request.SampleRegionRequest
import com.dazecake.autodroidx.api.vision.request.StreamRecentRequest
import com.dazecake.autodroidx.api.vision.request.StreamStartRequest
import com.dazecake.autodroidx.api.vision.request.WaitPixelRequest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class ScriptHostContext(
    val scriptId: String,
    val facadeSnapshot: ScriptFacadeSnapshot,
    val dispatcher: ScriptHostDispatcher,
    val lifecycle: ScriptLifecycleNotifier,
)

interface ScriptLifecycleNotifier {
    fun complete(detail: String? = null)
    fun cancel(detail: String? = null)
    fun fail(detail: String? = null)
}

interface ScriptHostDispatcher {
    fun invoke(
        namespace: String,
        name: String,
        payload: JsonObject = JsonObject(emptyMap()),
    ): JsonObject
}

class DefaultScriptHostDispatcher(
    private val scriptId: String,
    private val facadeSnapshot: ScriptFacadeSnapshot,
    private val apiRegistry: ApiRegistry,
    private val scriptStateProvider: () -> ScriptRecord,
) : ScriptHostDispatcher {
    override fun invoke(
        namespace: String,
        name: String,
        payload: JsonObject,
    ): JsonObject {
        if (namespace == "adx.script") {
            return handleScriptHost(name, payload)
        }
        val export = facadeSnapshot.commands.firstOrNull {
            it.exportNamespace == namespace && it.exportName == name
        } ?: error("Script export not found: $namespace.$name")
        return when (export.apiId) {
            "operation" -> handleOperationExport(export.command, payload)
            "vision" -> handleVisionExport(export.command, payload)
            "system" -> handleSystemExport(export.command, payload)
            else -> error("Unsupported script api domain: ${export.apiId}")
        }
    }

    private fun handleOperationExport(
        command: String,
        payload: JsonObject,
    ): JsonObject {
        val api = apiRegistry.getApi<OperationApi>()
        return when (command) {
            "operation.input_tap" -> api.inputTap(payload.decodePayload<InputTapRequest>()).toJsonObject()
            "operation.input_swipe" -> api.inputSwipe(payload.decodePayload<InputSwipeRequest>()).toJsonObject()
            "operation.input_text" -> api.inputText(payload.decodePayload<InputTextRequest>()).toJsonObject()
            "operation.input_keyevent" -> api.inputKeyevent(payload.decodePayload<InputKeyeventRequest>()).toJsonObject()
            "operation.tap_ui_text" -> api.tapUiText(payload.decodePayload<TapUiTextRequest>()).toJsonObject()
            "operation.tap_ui_resource_id" -> api.tapUiResourceId(payload.decodePayload<TapUiResourceIdRequest>()).toJsonObject()
            "operation.launch_app" -> api.launchApp(payload.decodePayload<LaunchAppRequest>()).toJsonObject()
            "operation.stop_app" -> api.stopApp(payload.decodePayload<StopAppRequest>()).toJsonObject()
            else -> error("Unsupported operation export command: $command")
        }
    }

    private fun handleVisionExport(
        command: String,
        payload: JsonObject,
    ): JsonObject {
        val api = apiRegistry.getApi<VisionApi>()
        return when (command) {
            "vision.dump_ui" -> api.dumpUi().toJsonObject()
            "vision.screenshot" -> api.screenshot().toJsonObject()
            "vision.sample_pixel" -> api.samplePixel(payload.decodePayload<SamplePixelRequest>()).toJsonObject()
            "vision.sample_region" -> api.sampleRegion(payload.decodePayload<SampleRegionRequest>()).toJsonObject()
            "vision.find_color" -> api.findColor(payload.decodePayload<FindColorRequest>()).toJsonObject()
            "vision.wait_pixel" -> api.waitPixel(payload.decodePayload<WaitPixelRequest>()).toJsonObject()
            "vision.stream_start" -> api.streamStart(payload.decodePayload<StreamStartRequest>()).toJsonObject()
            "vision.stream_status" -> api.streamStatus().toJsonObject()
            "vision.stream_stop" -> api.streamStop().toJsonObject()
            "vision.stream_recent" -> api.streamRecent(payload.decodePayload<StreamRecentRequest>()).toJsonObject()
            else -> error("Unsupported vision export command: $command")
        }
    }

    private fun handleSystemExport(
        command: String,
        payload: JsonObject,
    ): JsonObject {
        val api = apiRegistry.getApi<SystemApi>()
        return when (command) {
            "system.health" -> api.health(port = payload["port"]?.jsonPrimitive?.intOrNull ?: 0).toJsonObject()
            "system.current_activity" -> api.currentActivity().toJsonObject()
            "system.foreground_app" -> api.foregroundApp().toJsonObject()
            "system.prepare_benchmark_color_reaction" ->
                api.prepareBenchmarkColorReaction(
                    payload.decodePayload<PrepareBenchmarkColorReactionRequest>()
                ).toJsonObject()
            "system.benchmark_color_reaction_snapshot" ->
                api.benchmarkColorReactionSnapshot(
                    payload.decodePayload<BenchmarkColorReactionSnapshotRequest>()
                )?.toJsonObject() ?: JsonObject(emptyMap())
            else -> error("Unsupported system export command: $command")
        }
    }

    private fun handleScriptHost(
        name: String,
        payload: JsonObject,
    ): JsonObject = when (name) {
        "describe" -> facadeSnapshot.toJsonObject()
        "state" -> buildJsonObject {
            put("id", scriptId)
            put("state", scriptStateProvider().state.name.lowercase())
            scriptStateProvider().detail?.let { put("detail", it) }
        }
        "log" -> buildJsonObject {
            put("accepted", true)
            put("id", scriptId)
            put("level", payload["level"]?.let { (it as JsonPrimitive).content } ?: "info")
            put("message", payload["message"]?.let { (it as JsonPrimitive).content } ?: "")
        }
        else -> error("Unsupported adx.script method: $name")
    }
}

object ScriptHostRegistry {
    private val contexts = LinkedHashMap<Long, ScriptHostContext>()

    @Synchronized
    fun register(
        handle: ScriptRuntimeHandle,
        context: ScriptHostContext,
    ) {
        contexts[handle.nativeHandle] = context
    }

    @Synchronized
    fun unregister(handle: ScriptRuntimeHandle) {
        contexts.remove(handle.nativeHandle)
    }

    @Synchronized
    fun context(handle: ScriptRuntimeHandle): ScriptHostContext? =
        contexts[handle.nativeHandle]

    @Synchronized
    fun invoke(
        nativeHandle: Long,
        namespace: String,
        name: String,
        payload: JsonObject = JsonObject(emptyMap()),
    ): JsonObject {
        val context = contexts[nativeHandle] ?: error("Unknown script host context for runtime=$nativeHandle")
        return context.dispatcher.invoke(namespace, name, payload)
    }

    @Synchronized
    fun complete(
        nativeHandle: Long,
        detail: String?,
    ) {
        contexts[nativeHandle]?.lifecycle?.complete(detail)
    }

    @Synchronized
    fun cancel(
        nativeHandle: Long,
        detail: String?,
    ) {
        contexts[nativeHandle]?.lifecycle?.cancel(detail)
    }

    @Synchronized
    fun fail(
        nativeHandle: Long,
        detail: String?,
    ) {
        contexts[nativeHandle]?.lifecycle?.fail(detail)
    }
}

private fun ScriptFacadeSnapshot.toJsonObject(): JsonObject = buildJsonObject {
    put("version", version)
    put("namespaces", JsonArray(namespaces.map { namespace ->
        buildJsonObject {
            put("namespace", namespace.namespace)
            put("commands", buildJsonArray {
                namespace.commands.forEach { export ->
                    add(
                        buildJsonObject {
                            put("command", export.command)
                            put("exportName", export.exportName)
                            put("methodName", export.methodName)
                            export.description?.let { put("description", it) }
                        }
                    )
                }
            })
        }
    }))
}
