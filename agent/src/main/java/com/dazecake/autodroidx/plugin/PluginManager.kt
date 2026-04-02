package com.dazecake.autodroidx.plugin

import com.dazecake.autodroidx.runtime.RuntimeMetadata
import com.dazecake.autodroidx.session.PluginManager
import com.dazecake.autodroidx.session.SessionPluginDefinition
import com.dazecake.autodroidx.session.SessionPluginRecord
import com.dazecake.autodroidx.session.SessionRuntimeState

/** 用于能力标记和插件清单展示的高层分类。 */
enum class PluginType {
    API_EXTENSION,
    RUNTIME_PROVIDER_EXTENSION,
}

/** 由插件管理器跟踪的运行时生命周期状态。 */
enum class PluginLifecycleState {
    REGISTERED,
    INITIALIZED,
    LOADED,
    ENABLED,
    DISABLED,
    FAILED,
}

data class PluginDefinition(
    val id: String,
    val type: PluginType,
    val version: String = "0.0.0",
    val name: String? = null,
    val author: String? = null,
    val dependencies: List<PluginDependency> = emptyList(),
    val info: String? = null,
    val capabilityMetadata: List<String> = emptyList(),
)

/** 插件当前运行状态和来源信息的快照。 */
data class PluginRecord(
    val definition: PluginDefinition,
    val mainClassName: String? = null,
    val sourcePath: String? = null,
    val state: PluginLifecycleState,
    val enabled: Boolean,
    val detail: String? = null,
    val updatedAtEpochMs: Long,
)

private enum class PluginServiceState {
    NEW,
    STARTING,
    RUNNING,
    STOPPED,
}

/**
 * `agent` 默认使用的插件管理器实现。
 *
 * 它负责插件发现、依赖排序、生命周期推进、API handler 导出，以及
 * session 命令分发。插件在服务运行期间被视为不可变集合，一旦启动，
 * 当前实现不支持热加载和热卸载。
 */
class DefaultPluginManager(
    definitions: List<PluginDefinition> = emptyList(),
    private val pluginLoader: JvmPluginLoader = JvmPluginLoader.default(),
    private val runtimeMetadata: RuntimeMetadata? = null,
    private val loggerFactory: (String) -> ADXLogger = ::DefaultADXLogger,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : PluginManager, PluginExtensionRegistry {
    private val records = LinkedHashMap<String, PluginRecord>()
    private val plugins = LinkedHashMap<String, LoadedPluginRuntime>()
    private var serviceState: PluginServiceState = PluginServiceState.NEW
    private var hostServices: PluginHostServices? = null

    init {
        definitions.forEach(::register)
    }

    @Synchronized
    /** 发现所有插件，并按依赖顺序执行 init/load/enable。 */
    fun startService() {
        check(serviceState == PluginServiceState.NEW) { "Plugin manager service already started." }
        serviceState = PluginServiceState.STARTING
        try {
            pluginLoader.loadAll().forEach { loaded ->
                registerLoadedPlugin(loaded)
            }
            val orderedPluginIds = resolveLoadOrder()
            orderedPluginIds.forEach { pluginId ->
                runPluginStage(pluginId, PluginLifecycleState.INITIALIZED, false, "initialized") {
                    it.onInit(contextFor(pluginId))
                }
            }
            orderedPluginIds.forEach { pluginId ->
                runPluginStage(pluginId, PluginLifecycleState.LOADED, false, "loaded") {
                    it.onLoad(contextFor(pluginId))
                }
            }
            orderedPluginIds.forEach { pluginId ->
                runPluginStage(pluginId, PluginLifecycleState.ENABLED, true, "enabled") {
                    it.onEnable(contextFor(pluginId))
                }
            }
            serviceState = PluginServiceState.RUNNING
        } catch (error: Throwable) {
            serviceState = PluginServiceState.STOPPED
            throw error
        }
    }

    @Synchronized
    /** 在服务启动前注册静态插件定义。 */
    fun register(definition: PluginDefinition): PluginRecord {
        ensurePreStartMutationAllowed()
        val record = PluginRecord(
            definition = definition,
            state = PluginLifecycleState.REGISTERED,
            enabled = false,
            detail = "registered",
            updatedAtEpochMs = clock(),
        )
        records[definition.id] = record
        return record
    }

    @Synchronized
    override fun register(definition: SessionPluginDefinition): SessionPluginRecord =
        register(
            PluginDefinition(
                id = definition.id,
                type = definition.type.toPluginType(),
                capabilityMetadata = definition.capabilityMetadata,
            )
        ).toSessionRecord()

    @Synchronized
    override fun setEnabled(
        pluginId: String,
        enabled: Boolean,
        detail: String?,
    ): SessionPluginRecord {
        ensurePreStartMutationAllowed()
        val current = records[pluginId] ?: error("Unknown plugin: $pluginId")
        val next = current.copy(
            state = if (enabled) PluginLifecycleState.ENABLED else PluginLifecycleState.DISABLED,
            enabled = enabled,
            detail = detail ?: if (enabled) "prestart_enabled" else "prestart_disabled",
            updatedAtEpochMs = clock(),
        )
        records[pluginId] = next
        return next.toSessionRecord()
    }

    @Synchronized
    fun rawSnapshot(): List<PluginRecord> = records.values.toList()

    @Synchronized
    override fun snapshot(): List<SessionPluginRecord> = records.values.map { it.toSessionRecord() }

    @Synchronized
    override fun runtimeStates(): List<SessionRuntimeState> {
        val total = records.size
        val enabled = records.values.count { it.enabled }
        val initialized = records.values.count { it.state == PluginLifecycleState.INITIALIZED }
        val loaded = records.values.count { it.state == PluginLifecycleState.LOADED }
        val failed = records.values.count { it.state == PluginLifecycleState.FAILED }
        val apiExtensions = records.values.count { it.definition.type == PluginType.API_EXTENSION }
        val runtimeExtensions = records.values.count { it.definition.type == PluginType.RUNTIME_PROVIDER_EXTENSION }
        return listOf(
            SessionRuntimeState(
                name = "plugin_manager",
                enabled = serviceState != PluginServiceState.STOPPED,
                detail = "serviceState=${serviceState.name.lowercase()};registered=$total;initialized=$initialized;loaded=$loaded;enabled=$enabled;failed=$failed;apiExtensions=$apiExtensions;runtimeExtensions=$runtimeExtensions",
            )
        )
    }

    @Synchronized
    override fun onSessionShutdown() {
        stopService("session_shutdown")
    }

    @Synchronized
    /** 绑定暴露给 session 命令型插件的宿主服务。 */
    fun bindHostServices(hostServices: PluginHostServices) {
        this.hostServices = hostServices
    }

    @Synchronized
    override fun operationHandlers(): List<com.dazecake.autodroidx.api.operation.OperationApiHandler> =
        plugins.values.mapNotNull { runtime ->
            (runtime.plugin as? OperationApiExtension)?.createOperationHandlers()
        }.flatten()

    @Synchronized
    override fun visionHandlers(): List<com.dazecake.autodroidx.api.vision.VisionApiHandler> =
        plugins.values.mapNotNull { runtime ->
            (runtime.plugin as? VisionApiExtension)?.createVisionHandlers()
        }.flatten()

    @Synchronized
    override fun systemHandlers(): List<com.dazecake.autodroidx.api.system.SystemApiHandler> =
        plugins.values.mapNotNull { runtime ->
            (runtime.plugin as? SystemApiExtension)?.createSystemHandlers()
        }.flatten()

    @Synchronized
    /**
     * 将未知 session 命令路由到第一个导出匹配
     * [PluginSessionCommandHandler.commandName] 的插件 handler。
     */
    override fun handleSessionCommand(command: String, payload: kotlinx.serialization.json.JsonObject): String? {
        val services = hostServices ?: return null
        val handler = plugins.values
            .asSequence()
            .mapNotNull { runtime -> (runtime.plugin as? SessionCommandPlugin)?.createSessionCommandHandlers() }
            .flatten()
            .firstOrNull { it.commandName == command }
            ?: return null
        val response = handler.handle(payload, services)
        return com.dazecake.autodroidx.runtime.AgentJsonProtocol.ok(command, response)
    }

    @Synchronized
    /** 停止服务，并按逆序对已启用插件调用 disable。 */
    fun stopService(reason: String = "shutdown") {
        if (serviceState == PluginServiceState.STOPPED) {
            return
        }
        val ordered = resolveLoadOrder().asReversed()
        ordered.forEach { pluginId ->
            val runtime = plugins[pluginId] ?: return@forEach
            if (records[pluginId]?.enabled == true) {
                runCatching { runtime.plugin.onDisable(contextFor(pluginId)) }
                    .onFailure { error ->
                        loggerFactory(pluginId).error("Plugin disable failed", error)
                    }
            }
            transition(pluginId, PluginLifecycleState.DISABLED, false, reason)
        }
        serviceState = PluginServiceState.STOPPED
    }

    private fun registerLoadedPlugin(loaded: LoadedJvmPlugin) {
        val plugin = loaded.plugin
        val definition = PluginDefinition(
            id = plugin.description.id,
            type = plugin.pluginType,
            version = plugin.description.version,
            name = plugin.description.name,
            author = plugin.description.author,
            dependencies = plugin.description.dependencies,
            info = plugin.description.info,
            capabilityMetadata = buildList {
                if (plugin is OperationApiExtension) add("operation_api_extension")
                if (plugin is VisionApiExtension) add("vision_api_extension")
                if (plugin is SystemApiExtension) add("system_api_extension")
            },
        )
        records[definition.id] = PluginRecord(
            definition = definition,
            mainClassName = plugin.javaClass.name,
            sourcePath = loaded.sourcePath,
            state = PluginLifecycleState.REGISTERED,
            enabled = false,
            detail = "discovered",
            updatedAtEpochMs = clock(),
        )
        plugins[definition.id] = LoadedPluginRuntime(
            plugin = plugin,
            logger = loggerFactory(definition.id),
        )
    }

    private fun resolveLoadOrder(): List<String> {
        val ordered = mutableListOf<String>()
        val visiting = linkedSetOf<String>()
        val visited = linkedSetOf<String>()
        records.keys.forEach { visit(it, visiting, visited, ordered) }
        return ordered
    }

    private fun visit(
        pluginId: String,
        visiting: MutableSet<String>,
        visited: MutableSet<String>,
        ordered: MutableList<String>,
    ) {
        if (pluginId in visited) {
            return
        }
        check(visiting.add(pluginId)) { "Plugin dependency cycle detected at $pluginId" }
        val record = records[pluginId] ?: error("Unknown plugin: $pluginId")
        record.definition.dependencies.forEach { dependency ->
            val dependencyRecord = records[dependency.id]
                ?: error("Plugin ${record.definition.id} requires missing dependency ${dependency.id}")
            check(matchesVersionRange(dependencyRecord.definition.version, dependency.versionRange)) {
                "Plugin ${record.definition.id} requires ${dependency.id} ${dependency.versionRange}, found ${dependencyRecord.definition.version}"
            }
            visit(dependency.id, visiting, visited, ordered)
        }
        visiting.remove(pluginId)
        visited.add(pluginId)
        ordered += pluginId
    }

    private fun transition(
        pluginId: String,
        state: PluginLifecycleState,
        enabled: Boolean,
        detail: String?,
    ) {
        val current = records[pluginId] ?: error("Unknown plugin: $pluginId")
        records[pluginId] = current.copy(
            state = state,
            enabled = enabled,
            detail = detail,
            updatedAtEpochMs = clock(),
        )
    }

    private fun runPluginStage(
        pluginId: String,
        state: PluginLifecycleState,
        enabled: Boolean,
        detail: String,
        block: (JvmPlugin) -> Unit,
    ) {
        val runtime = plugins[pluginId] ?: error("Unknown loaded plugin: $pluginId")
        runCatching {
            transition(pluginId, state, enabled, detail)
            block(runtime.plugin)
        }.getOrElse { error ->
            transition(pluginId, PluginLifecycleState.FAILED, false, "failed:${error.message ?: error::class.java.simpleName}")
            throw error
        }
    }

    private fun contextFor(pluginId: String): JvmPluginContext {
        val runtime = plugins[pluginId] ?: error("Unknown loaded plugin: $pluginId")
        val record = records[pluginId] ?: error("Unknown plugin record: $pluginId")
        return JvmPluginContext(
            description = record.definition.toDescription(),
            runtimeMetadata = runtimeMetadata,
            logger = runtime.logger,
        )
    }

    private fun ensurePreStartMutationAllowed() {
        check(serviceState == PluginServiceState.NEW) {
            "Plugin manager service already started; hot load/hot unload is unsupported."
        }
    }
}

private data class LoadedPluginRuntime(
    val plugin: JvmPlugin,
    val logger: ADXLogger,
)

private fun PluginDefinition.toDescription(): PluginDescription =
    PluginDescription(
        id = id,
        version = version,
        name = name,
        author = author,
        dependencies = dependencies,
        info = info,
    )

private fun PluginRecord.toSessionRecord(): SessionPluginRecord =
    SessionPluginRecord(
        id = definition.id,
        type = definition.type.name.lowercase(),
        capabilityMetadata = definition.capabilityMetadata,
        enabled = enabled,
        detail = detail?.let { "${state.name.lowercase()}:$it" } ?: state.name.lowercase(),
        updatedAtEpochMs = updatedAtEpochMs,
    )

private fun String.toPluginType(): PluginType = when (lowercase()) {
    "api_extension" -> PluginType.API_EXTENSION
    "runtime_provider_extension" -> PluginType.RUNTIME_PROVIDER_EXTENSION
    else -> error("Unsupported plugin type: $this")
}

private fun matchesVersionRange(version: String, range: String?): Boolean {
    if (range.isNullOrBlank() || range == "*") {
        return true
    }
    return range.split(',')
        .map(String::trim)
        .filter(String::isNotBlank)
        .all { token ->
            when {
                token.startsWith(">=") -> compareVersions(version, token.removePrefix(">=")) >= 0
                token.startsWith("<=") -> compareVersions(version, token.removePrefix("<=")) <= 0
                token.startsWith(">") -> compareVersions(version, token.removePrefix(">")) > 0
                token.startsWith("<") -> compareVersions(version, token.removePrefix("<")) < 0
                token.startsWith("=") -> compareVersions(version, token.removePrefix("=")) == 0
                else -> compareVersions(version, token) == 0
            }
        }
}

private fun compareVersions(left: String, right: String): Int {
    val leftParts = left.split('.', '-', '_')
    val rightParts = right.split('.', '-', '_')
    val maxSize = maxOf(leftParts.size, rightParts.size)
    repeat(maxSize) { index ->
        val leftPart = leftParts.getOrElse(index) { "0" }
        val rightPart = rightParts.getOrElse(index) { "0" }
        val comparison = compareVersionPart(leftPart, rightPart)
        if (comparison != 0) {
            return comparison
        }
    }
    return 0
}

private fun compareVersionPart(left: String, right: String): Int {
    val leftNumber = left.toIntOrNull()
    val rightNumber = right.toIntOrNull()
    return when {
        leftNumber != null && rightNumber != null -> leftNumber.compareTo(rightNumber)
        else -> left.compareTo(right)
    }
}
