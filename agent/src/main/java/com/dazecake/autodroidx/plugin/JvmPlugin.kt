package com.dazecake.autodroidx.plugin

import com.dazecake.autodroidx.api.core.MutableApiRegistry
import com.dazecake.autodroidx.api.core.NoopApiRegistry
import com.dazecake.autodroidx.runtime.RuntimeMetadata

/**
 * 声明对另一个插件的依赖。
 *
 * [id] 用于匹配目标插件的 [PluginDescription.id]。
 * [versionRange] 使用插件管理器当前支持的轻量版本约束语法，例如
 * `>=1.0.0`、`<2.0.0`，或由逗号连接的多个约束。
 */
data class PluginDependency(
    val id: String,
    val versionRange: String? = null,
)

/**
 * 每个 JVM 插件都必须提供的不可变描述信息。
 *
 * [id] 是依赖解析和生命周期跟踪使用的稳定标识，只允许包含字母、
 * 数字、`.` 和 `-`。
 */
data class PluginDescription(
    val id: String,
    val version: String,
    val name: String? = null,
    val author: String? = null,
    val dependencies: List<PluginDependency> = emptyList(),
    val info: String? = null,
) {
    init {
        require(ID_PATTERN.matches(id)) {
            "Plugin id must only contain letters, digits, '.' or '-': $id"
        }
        require(version.isNotBlank()) { "Plugin version must not be blank." }
    }

    companion object {
        private val ID_PATTERN = Regex("[A-Za-z0-9.-]+")
    }
}

/**
 * 在每个生命周期回调前注入到插件中的运行时上下文。
 *
 * [runtimeMetadata] 在测试环境或裁剪运行环境中可能为空，插件代码
 * 不应假定它始终存在。
 */
data class JvmPluginContext(
    val description: PluginDescription,
    val runtimeMetadata: RuntimeMetadata? = null,
    val logger: ADXLogger,
    val registry: MutableApiRegistry = NoopApiRegistry,
)

/**
 * 由 [JvmPluginLoader] 加载的 JVM 插件基础契约。
 *
 * 打包为 JAR 的插件主类必须实现该接口，否则会被加载器忽略。
 * 插件主类还必须暴露单例实例。
 */
interface JvmPlugin {
    /** 声明插件所属的扩展类型，用于能力标记和清单展示。 */
    val pluginType: PluginType

    /** 插件的静态描述信息，用于发现、依赖解析和日志标识。 */
    val description: PluginDescription

    /** 插件被发现后首先调用的生命周期阶段。 */
    fun onInit(context: JvmPluginContext)

    /** 在所有插件按依赖顺序完成初始化后调用。 */
    fun onLoad(context: JvmPluginContext)

    /** 当插件进入可服务状态时调用。 */
    fun onEnable(context: JvmPluginContext)

    /** 在停机阶段按逆依赖顺序调用。 */
    fun onDisable(context: JvmPluginContext)
}

/** Kotlin 插件标记接口，通常由 `object` 主类实现。 */
interface KotlinPlugin : JvmPlugin

/** Java 插件标记接口，通常由静态单例主类实现。 */
interface JavaPlugin : JvmPlugin

/**
 * 适用于大多数插件的便捷抽象基类。
 *
 * 子类通常只需要重写 `onPlugin*` 模板方法，而不必直接实现
 * [JvmPlugin]。在每个生命周期回调前，[context] 和 [logger]
 * 都会被刷新为当前插件上下文。
 */
abstract class AbstractJvmPlugin(
    final override val pluginType: PluginType,
    final override val description: PluginDescription,
) : JvmPlugin {
    /** 最近一次生命周期回调对应的上下文。首次回调开始后即可安全访问。 */
    protected lateinit var context: JvmPluginContext
        private set

    /** 绑定到当前插件 ID 的日志器。 */
    protected val logger: ADXLogger
        get() = context.logger

    final override fun onInit(context: JvmPluginContext) {
        this.context = context
        onPluginInit()
    }

    final override fun onLoad(context: JvmPluginContext) {
        this.context = context
        onPluginLoad()
    }

    final override fun onEnable(context: JvmPluginContext) {
        this.context = context
        onPluginEnable()
    }

    final override fun onDisable(context: JvmPluginContext) {
        this.context = context
        onPluginDisable()
    }

    /** 轻量初始化钩子。这里不应执行长时间阻塞逻辑。 */
    protected open fun onPluginInit() = Unit

    /** 加载阶段钩子，适合读取配置或准备非服务态数据。 */
    protected open fun onPluginLoad() = Unit

    /** 启用阶段钩子，适合注册 handler 并进入可服务状态。 */
    protected open fun onPluginEnable() = Unit

    /** 禁用阶段钩子，适合在管理器停止时做资源清理。 */
    protected open fun onPluginDisable() = Unit
}
