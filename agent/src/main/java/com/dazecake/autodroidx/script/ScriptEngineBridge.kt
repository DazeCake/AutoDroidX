package com.dazecake.autodroidx.script

import com.dazecake.autodroidx.loader.JNI

data class ScriptRuntimeHandle(
    val nativeHandle: Long,
    val scriptId: String,
    val engine: String,
    val backend: String,
)

interface ScriptEngineBridge {
    fun createRuntime(definition: ScriptDefinition): ScriptRuntimeHandle
    fun load(runtime: ScriptRuntimeHandle): String
    fun installFacade(
        runtime: ScriptRuntimeHandle,
        facadeSnapshot: ScriptFacadeSnapshot,
    ): String
    fun start(runtime: ScriptRuntimeHandle): String
    fun cancel(runtime: ScriptRuntimeHandle): String
    fun dispose(runtime: ScriptRuntimeHandle): String
}

data object NoopScriptEngineBridge : ScriptEngineBridge {
    override fun createRuntime(definition: ScriptDefinition): ScriptRuntimeHandle =
        error("Script engine bridge is unavailable.")

    override fun load(runtime: ScriptRuntimeHandle): String =
        error("Script engine bridge is unavailable.")

    override fun installFacade(
        runtime: ScriptRuntimeHandle,
        facadeSnapshot: ScriptFacadeSnapshot,
    ): String = error("Script engine bridge is unavailable.")

    override fun start(runtime: ScriptRuntimeHandle): String =
        error("Script engine bridge is unavailable.")

    override fun cancel(runtime: ScriptRuntimeHandle): String =
        error("Script engine bridge is unavailable.")

    override fun dispose(runtime: ScriptRuntimeHandle): String =
        error("Script engine bridge is unavailable.")
}

class NativeLuaScriptEngineBridge(
    private val jni: JNI = JNI(),
) : ScriptEngineBridge {
    override fun createRuntime(definition: ScriptDefinition): ScriptRuntimeHandle {
        require(definition.engine == LUA_ENGINE) {
            "Unsupported script engine: ${definition.engine}. Expected $LUA_ENGINE."
        }
        check(jni.isLoaded()) { "Native bridge is unavailable; ScriptLoader was not loaded." }
        val nativeHandle = jni.scriptCreateLuaRuntime(definition.id, definition.entryPath)
        check(nativeHandle > 0L) { "Failed to create Lua script runtime for ${definition.id}." }
        return ScriptRuntimeHandle(
            nativeHandle = nativeHandle,
            scriptId = definition.id,
            engine = definition.engine,
            backend = LUA_BACKEND,
        )
    }

    override fun load(runtime: ScriptRuntimeHandle): String =
        jni.scriptLoadRuntime(runtime.nativeHandle)
            ?: error("Native Lua runtime load failed for handle=${runtime.nativeHandle}.")

    override fun installFacade(
        runtime: ScriptRuntimeHandle,
        facadeSnapshot: ScriptFacadeSnapshot,
    ): String =
        jni.scriptInstallFacade(runtime.nativeHandle, facadeSnapshot.toBridgePayload())
            ?: error("Native Lua facade install failed for handle=${runtime.nativeHandle}.")

    override fun start(runtime: ScriptRuntimeHandle): String =
        jni.scriptStartRuntime(runtime.nativeHandle)
            ?: error("Native Lua runtime start failed for handle=${runtime.nativeHandle}.")

    override fun cancel(runtime: ScriptRuntimeHandle): String {
        check(jni.scriptCancelRuntime(runtime.nativeHandle)) {
            "Native Lua runtime cancel failed for handle=${runtime.nativeHandle}."
        }
        return "cancelled_by_host"
    }

    override fun dispose(runtime: ScriptRuntimeHandle): String {
        check(jni.scriptDisposeRuntime(runtime.nativeHandle)) {
            "Native Lua runtime dispose failed for handle=${runtime.nativeHandle}."
        }
        return "disposed"
    }

    companion object {
        const val LUA_ENGINE: String = "scriptx-lua"
        const val LUA_BACKEND: String = "lua"
    }
}

private fun ScriptFacadeSnapshot.toBridgePayload(): String =
    buildString {
        append("version\t")
        append(version)
        append('\n')
        namespaces.forEachIndexed { index, namespace ->
            namespace.commands.forEach { export ->
                append(namespace.namespace)
                append('\t')
                append(export.exportName)
                append('\t')
                append(export.command)
                if (index >= 0) {
                    append('\n')
                }
            }
        }
    }
