package com.dazecake.autodroidx.script

class ScriptRuntimeService(
    private val engineBridge: ScriptEngineBridge = NoopScriptEngineBridge,
    private val facadeSnapshotFactory: ScriptFacadeSnapshotFactory = ScriptFacadeSnapshotFactory(),
    private val apiRegistryProvider: () -> com.dazecake.autodroidx.api.core.ApiRegistry,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val scripts = LinkedHashMap<String, ScriptRecord>()
    private val runtimes = LinkedHashMap<String, ScriptRuntimeHandle>()
    private val facadeSnapshots = LinkedHashMap<String, ScriptFacadeSnapshot>()
    private val hostContexts = LinkedHashMap<String, ScriptHostContext>()

    @Synchronized
    fun register(definition: ScriptDefinition): ScriptRecord {
        require(definition.id.isNotBlank()) { "Script id must not be blank." }
        require(definition.entryPath.isNotBlank()) { "Script entryPath must not be blank." }
        val record = ScriptRecord(
            definition = definition,
            state = ScriptLifecycleState.REGISTERED,
            detail = if (definition.autoStart) "auto_start" else null,
            updatedAtEpochMs = clock(),
        )
        scripts[definition.id] = record
        return record
    }

    @Synchronized
    fun status(scriptId: String): ScriptRecord =
        scripts[scriptId] ?: error("Unknown script: $scriptId")

    @Synchronized
    fun snapshot(): List<ScriptRecord> = scripts.values.toList()

    @Synchronized
    fun load(scriptId: String): ScriptRecord {
        val current = status(scriptId)
        if (current.state in alreadyLoadedStates) {
            return current
        }
        if (current.state in reloadableStates) {
            releaseRuntime(scriptId)
            facadeSnapshots.remove(scriptId)
        }
        transition(scriptId, ScriptLifecycleState.LOADING, "creating_runtime")
        val definition = status(scriptId).definition
        val runtime = engineBridge.createRuntime(definition)
        runtimes[scriptId] = runtime
        val detail = runCatching { engineBridge.load(runtime) }
            .getOrElse { error ->
                transition(scriptId, ScriptLifecycleState.FAILED, "load_failed:${error.message}")
                throw error
            }
        return transition(scriptId, ScriptLifecycleState.LOADED, detail)
    }

    @Synchronized
    fun start(scriptId: String): ScriptRecord {
        val current = status(scriptId)
        if (current.state == ScriptLifecycleState.RUNNING) {
            return current
        }
        if (current.state in setOf(
                ScriptLifecycleState.REGISTERED,
                ScriptLifecycleState.DISPOSED,
                ScriptLifecycleState.CANCELLED,
                ScriptLifecycleState.COMPLETED,
                ScriptLifecycleState.FAILED,
            )
        ) {
            load(scriptId)
        }
        transition(scriptId, ScriptLifecycleState.INITIALIZING, "building_script_facade_snapshot")
        val snapshot = facadeSnapshotFactory.create(
            registry = apiRegistryProvider(),
            version = clock(),
        )
        facadeSnapshots[scriptId] = snapshot
        val runtime = runtimes[scriptId] ?: error("Script runtime not loaded: $scriptId")
        val hostContext = ScriptHostContext(
            scriptId = scriptId,
            facadeSnapshot = snapshot,
            dispatcher = DefaultScriptHostDispatcher(
                scriptId = scriptId,
                facadeSnapshot = snapshot,
                apiRegistry = apiRegistryProvider(),
                scriptStateProvider = { status(scriptId) },
            ),
            lifecycle = object : ScriptLifecycleNotifier {
                override fun complete(detail: String?) {
                    this@ScriptRuntimeService.complete(scriptId, detail ?: "completed_by_script")
                }

                override fun cancel(detail: String?) {
                    this@ScriptRuntimeService.cancelFromRuntime(scriptId, detail ?: "cancelled_by_script")
                }

                override fun fail(detail: String?) {
                    this@ScriptRuntimeService.fail(scriptId, detail ?: "failed_by_script")
                }
            },
        )
        hostContexts[scriptId] = hostContext
        ScriptHostRegistry.register(runtime, hostContext)
        val installDetail = runCatching { engineBridge.installFacade(runtime, snapshot) }
            .getOrElse { error ->
                ScriptHostRegistry.unregister(runtime)
                hostContexts.remove(scriptId)
                facadeSnapshots.remove(scriptId)
                transition(scriptId, ScriptLifecycleState.FAILED, "install_facade_failed:${error.message}")
                throw error
            }
        transition(scriptId, ScriptLifecycleState.INITIALIZED, installDetail)
        transition(scriptId, ScriptLifecycleState.STARTING, "invoking_main")
        val detail = runCatching { engineBridge.start(runtime) }
            .getOrElse { error ->
                transition(scriptId, ScriptLifecycleState.FAILED, "start_failed:${error.message}")
                throw error
            }
        return transition(scriptId, ScriptLifecycleState.RUNNING, detail)
    }

    @Synchronized
    fun cancel(scriptId: String): ScriptRecord {
        val current = status(scriptId)
        if (current.state == ScriptLifecycleState.CANCELLED) {
            return current
        }
        require(current.state in cancellableStates) {
            "Script $scriptId cannot be cancelled from state ${current.state.name.lowercase()}."
        }
        transition(scriptId, ScriptLifecycleState.CANCELLING, "requested_by_host")
        val runtime = runtimes[scriptId] ?: error("Script runtime not loaded: $scriptId")
        val detail = runCatching { engineBridge.cancel(runtime) }
            .getOrElse { error ->
                transition(scriptId, ScriptLifecycleState.FAILED, "cancel_failed:${error.message}")
                throw error
            }
        return if (current.state in immediateCancellationStates) {
            transition(scriptId, ScriptLifecycleState.CANCELLED, detail)
        } else {
            transition(scriptId, ScriptLifecycleState.CANCELLING, detail)
        }
    }

    @Synchronized
    fun dispose(scriptId: String, reason: String? = null): ScriptRecord {
        val current = status(scriptId)
        if (current.state == ScriptLifecycleState.DISPOSED) {
            return current
        }
        transition(scriptId, ScriptLifecycleState.DISPOSING, reason ?: "dispose_requested")
        val detail = reason ?: releaseRuntime(scriptId) ?: "no_runtime"
        if (reason != null) {
            releaseRuntime(scriptId)
        }
        return transition(scriptId, ScriptLifecycleState.DISPOSED, detail)
    }

    @Synchronized
    fun complete(scriptId: String, detail: String? = null): ScriptRecord =
        transitionIfNotTerminal(scriptId, ScriptLifecycleState.COMPLETED, detail ?: "completed")

    @Synchronized
    fun fail(scriptId: String, detail: String? = null): ScriptRecord =
        transitionIfNotTerminal(scriptId, ScriptLifecycleState.FAILED, detail ?: "failed")

    @Synchronized
    fun legacyUpdateState(
        scriptId: String,
        state: ScriptLifecycleState,
        detail: String? = null,
    ): ScriptRecord =
        transition(scriptId, state, detail ?: "legacy_manual_override")

    @Synchronized
    fun disposeAll(reason: String = "session_shutdown") {
        val ids = scripts.keys.toList()
        ids.forEach { scriptId ->
            val current = scripts[scriptId] ?: return@forEach
            if (current.state != ScriptLifecycleState.DISPOSED) {
                dispose(scriptId, reason)
            }
        }
    }

    @Synchronized
    fun runtimeStateDetail(): String {
        val snapshot = scripts.values.toList()
        val total = snapshot.size
        val loading = snapshot.count { it.state == ScriptLifecycleState.LOADING }
        val loaded = snapshot.count { it.state == ScriptLifecycleState.LOADED }
        val running = snapshot.count { it.state == ScriptLifecycleState.RUNNING }
        val cancelling = snapshot.count { it.state == ScriptLifecycleState.CANCELLING }
        val failed = snapshot.count { it.state == ScriptLifecycleState.FAILED }
        val disposed = snapshot.count { it.state == ScriptLifecycleState.DISPOSED }
        return "registered=$total;loading=$loading;loaded=$loaded;running=$running;cancelling=$cancelling;failed=$failed;disposed=$disposed;facadeSnapshots=${facadeSnapshots.size};hostContexts=${hostContexts.size}"
    }

    @Synchronized
    fun facadeSnapshot(scriptId: String): ScriptFacadeSnapshot? = facadeSnapshots[scriptId]

    @Synchronized
    fun hostContext(scriptId: String): ScriptHostContext? = hostContexts[scriptId]

    private fun releaseRuntime(scriptId: String): String? =
        runtimes.remove(scriptId)?.let { runtime ->
            ScriptHostRegistry.unregister(runtime)
            engineBridge.dispose(runtime)
        }.also {
            facadeSnapshots.remove(scriptId)
            hostContexts.remove(scriptId)
        }

    private fun transition(
        scriptId: String,
        state: ScriptLifecycleState,
        detail: String?,
    ): ScriptRecord {
        val current = scripts[scriptId] ?: error("Unknown script: $scriptId")
        val next = current.copy(
            state = state,
            detail = detail,
            updatedAtEpochMs = clock(),
        )
        scripts[scriptId] = next
        return next
    }

    private fun cancelFromRuntime(
        scriptId: String,
        detail: String,
    ): ScriptRecord = transitionIfNotTerminal(scriptId, ScriptLifecycleState.CANCELLED, detail)

    private fun transitionIfNotTerminal(
        scriptId: String,
        state: ScriptLifecycleState,
        detail: String?,
    ): ScriptRecord {
        val current = scripts[scriptId] ?: error("Unknown script: $scriptId")
        if (current.state in terminalStates) {
            return current
        }
        return transition(scriptId, state, detail)
    }

    private companion object {
        val alreadyLoadedStates = setOf(
            ScriptLifecycleState.LOADED,
            ScriptLifecycleState.INITIALIZING,
            ScriptLifecycleState.INITIALIZED,
            ScriptLifecycleState.STARTING,
            ScriptLifecycleState.RUNNING,
            ScriptLifecycleState.CANCELLING,
        )

        val reloadableStates = setOf(
            ScriptLifecycleState.CANCELLED,
            ScriptLifecycleState.DISPOSED,
            ScriptLifecycleState.COMPLETED,
            ScriptLifecycleState.FAILED,
        )

        val cancellableStates = setOf(
            ScriptLifecycleState.LOADED,
            ScriptLifecycleState.INITIALIZED,
            ScriptLifecycleState.STARTING,
            ScriptLifecycleState.RUNNING,
            ScriptLifecycleState.CANCELLING,
        )

        val immediateCancellationStates = setOf(
            ScriptLifecycleState.LOADED,
            ScriptLifecycleState.INITIALIZED,
        )

        val terminalStates = setOf(
            ScriptLifecycleState.COMPLETED,
            ScriptLifecycleState.CANCELLED,
            ScriptLifecycleState.DISPOSED,
        )
    }
}
