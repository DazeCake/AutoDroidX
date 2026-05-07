package com.dazecake.autodroidx.api.core

import com.dazecake.autodroidx.api.operation.OperationApiHandler
import com.dazecake.autodroidx.api.system.SystemApiHandler
import com.dazecake.autodroidx.api.vision.VisionApiHandler
import com.dazecake.autodroidx.plugin.ADXLogger
import com.dazecake.autodroidx.plugin.DefaultADXLogger

/**
 * API 注册表只读视图。
 *
 * 运行时所有 API 查询、命令导出和插件 handler 聚合都统一通过它完成。
 */
interface ApiRegistry {
    fun <T : Api> getApi(apiClass: Class<T>): T
    fun getApi(apiId: String): Api?
    fun isFrozen(): Boolean
    fun snapshotMetadata(): List<ApiMetadata>
    fun exportCommands(): List<ApiCommandMetadata>
    fun findCommand(command: String): ApiCommandMetadata?
    fun operationHandlers(): List<OperationApiHandler>
    fun visionHandlers(): List<VisionApiHandler>
    fun systemHandlers(): List<SystemApiHandler>
}

/** API 注册阶段使用的命令写接口。 */
interface ApiRegistryWriter {
    fun registerCommand(command: ApiCommandMetadata)
}

/** API 注册表可写视图。 */
interface MutableApiRegistry : ApiRegistry, ApiRegistryWriter {
    fun registerApi(api: Api)
    fun registerExtension(extension: ApiExtension)
    fun registerOverride(override: ApiOverride<*>)
    fun registerOperationHandler(handler: OperationApiHandler)
    fun registerVisionHandler(handler: VisionApiHandler)
    fun registerSystemHandler(handler: SystemApiHandler)
}

/** API 扩展定义，当前用于向注册表注入额外能力。 */
interface ApiExtension {
    val targetApiId: String
    val priority: Int
    fun registerInto(registry: MutableApiRegistry)
}

/** API override 定义，用于包装并重载已有 API 实现。 */
interface ApiOverride<T : Api> {
    val targetApiId: String
    val priority: Int
    fun override(previous: T, registry: ApiRegistry): T
}

/** 不接入插件与 API 重构时使用的空注册表。 */
data object NoopApiRegistry : MutableApiRegistry {
    override fun <T : Api> getApi(apiClass: Class<T>): T =
        error("Api registry is unavailable for ${apiClass.name}.")

    override fun getApi(apiId: String): Api? = null

    override fun isFrozen(): Boolean = true

    override fun snapshotMetadata(): List<ApiMetadata> = emptyList()

    override fun exportCommands(): List<ApiCommandMetadata> = emptyList()

    override fun findCommand(command: String): ApiCommandMetadata? = null

    override fun operationHandlers(): List<OperationApiHandler> = emptyList()

    override fun visionHandlers(): List<VisionApiHandler> = emptyList()

    override fun systemHandlers(): List<SystemApiHandler> = emptyList()

    override fun registerApi(api: Api) = error("Api registry is unavailable.")

    override fun registerExtension(extension: ApiExtension) = error("Api registry is unavailable.")

    override fun registerOverride(override: ApiOverride<*>) = error("Api registry is unavailable.")

    override fun registerCommand(command: ApiCommandMetadata) = error("Api registry is unavailable.")

    override fun registerOperationHandler(handler: OperationApiHandler) = error("Api registry is unavailable.")

    override fun registerVisionHandler(handler: VisionApiHandler) = error("Api registry is unavailable.")

    override fun registerSystemHandler(handler: SystemApiHandler) = error("Api registry is unavailable.")
}

/**
 * 默认 API 注册表实现。
 *
 * 第一轮重构中它同时承担：
 * - API 注册与查询
 * - 方法命令元数据导出
 * - 插件 handler 聚合
 * - API override 包装
 */
class DefaultApiRegistry(
    private val loggerFactory: (String) -> ADXLogger = ::DefaultADXLogger,
) : MutableApiRegistry {
    private val baseApisById = LinkedHashMap<String, Api>()
    private val apiIdsByType = LinkedHashMap<Class<*>, String>()
    private val commandsByName = LinkedHashMap<String, ApiCommandMetadata>()
    private val operationHandlers = mutableListOf<OperationApiHandler>()
    private val visionHandlers = mutableListOf<VisionApiHandler>()
    private val systemHandlers = mutableListOf<SystemApiHandler>()
    private val overridesByApiId = LinkedHashMap<String, MutableList<ApiOverride<*>>>()
    private val resolvedApisById = LinkedHashMap<String, Api>()
    private var frozen: Boolean = false

    override fun registerApi(api: Api) {
        ensureMutable("register api ${api.metadata.id}")
        baseApisById[api.metadata.id] = api
        indexApiTypes(api)
        if (api is BaseApi) {
            api.attachContext(
                ApiContext(
                    registry = this,
                    logger = loggerFactory("api.${api.metadata.id}"),
                )
            )
            api.registerInto(this)
        }
        resolvedApisById.remove(api.metadata.id)
    }

    override fun registerExtension(extension: ApiExtension) {
        ensureMutable("register api extension ${extension.targetApiId}")
        extension.registerInto(this)
    }

    override fun registerOverride(override: ApiOverride<*>) {
        ensureMutable("register api override ${override.targetApiId}")
        overridesByApiId.getOrPut(override.targetApiId) { mutableListOf() }.add(override)
        resolvedApisById.remove(override.targetApiId)
    }

    override fun registerCommand(command: ApiCommandMetadata) {
        ensureMutable("register command ${command.command}")
        val previous = commandsByName.putIfAbsent(command.command, command)
        require(previous == null) {
            "Duplicate api command registration: ${command.command}"
        }
    }

    override fun registerOperationHandler(handler: OperationApiHandler) {
        ensureMutable("register operation handler ${handler.providerName}")
        operationHandlers += handler
    }

    override fun registerVisionHandler(handler: VisionApiHandler) {
        ensureMutable("register vision handler ${handler.providerName}")
        visionHandlers += handler
    }

    override fun registerSystemHandler(handler: SystemApiHandler) {
        ensureMutable("register system handler ${handler.providerName}")
        systemHandlers += handler
    }

    override fun <T : Api> getApi(apiClass: Class<T>): T {
        val apiId = apiIdsByType[apiClass]
            ?: baseApisById.values.firstOrNull { apiClass.isInstance(resolveApi(it.metadata.id)) }?.metadata?.id
            ?: error("Unknown api type: ${apiClass.name}")
        return checkNotNull(apiClass.cast(resolveApi(apiId))) {
            "Api type cast failed for ${apiClass.name}"
        }
    }

    override fun getApi(apiId: String): Api? =
        if (apiId in baseApisById) resolveApi(apiId) else null

    override fun isFrozen(): Boolean = frozen

    override fun snapshotMetadata(): List<ApiMetadata> =
        baseApisById.values.map(Api::metadata)

    override fun exportCommands(): List<ApiCommandMetadata> =
        commandsByName.values.toList()

    override fun findCommand(command: String): ApiCommandMetadata? =
        commandsByName[command]

    override fun operationHandlers(): List<OperationApiHandler> = operationHandlers.toList()

    override fun visionHandlers(): List<VisionApiHandler> = visionHandlers.toList()

    override fun systemHandlers(): List<SystemApiHandler> = systemHandlers.toList()

    fun freeze() {
        frozen = true
    }

    private fun resolveApi(apiId: String): Api =
        resolvedApisById.getOrPut(apiId) {
            val baseApi = baseApisById[apiId] ?: error("Unknown api: $apiId")
            applyOverrides(baseApi)
        }

    @Suppress("UNCHECKED_CAST")
    private fun applyOverrides(baseApi: Api): Api {
        val overrides = overridesByApiId[baseApi.metadata.id]
            .orEmpty()
            .sortedBy(ApiOverride<*>::priority)
        var resolved: Api = baseApi
        overrides.forEach { override ->
            resolved = (override as ApiOverride<Api>).override(resolved, this)
        }
        return resolved
    }

    private fun indexApiTypes(api: Api) {
        val queue = ArrayDeque<Class<*>>()
        queue += api.javaClass
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (Api::class.java.isAssignableFrom(current) && current != Api::class.java) {
                apiIdsByType.putIfAbsent(current, api.metadata.id)
            }
            current.interfaces.forEach(queue::addLast)
            current.superclass?.let(queue::addLast)
        }
    }

    private fun ensureMutable(action: String) {
        check(!frozen) { "Api registry is frozen; cannot $action." }
    }
}

inline fun <reified T : Api> ApiRegistry.getApi(): T = getApi(T::class.java)
