package com.dazecake.autodroidx.plugin

import dalvik.system.DexClassLoader
import java.io.File
import java.util.Properties

private const val DEFAULT_PLUGIN_ENTRY_RESOURCE: String = "META-INF/autodroidx/plugins.list"
private const val DEFAULT_PLUGIN_DESCRIPTOR_PREFIX: String = "META-INF/autodroidx/plugins/"
private const val DEFAULT_PLUGIN_DESCRIPTOR_SUFFIX: String = ".properties"
private const val DEFAULT_PLUGIN_DIRECTORY: String = "/data/local/tmp/autodroidx/plugins"
private const val DEFAULT_PLUGIN_OPTIMIZED_DIRECTORY: String = "/data/local/tmp/autodroidx/plugin-cache"

/** 在实例化插件单例前的原始发现结果。 */
data class PluginLoadCandidate(
    val className: String,
    val classLoader: ClassLoader,
    val sourcePath: String? = null,
    val descriptionOverride: PluginDescription? = null,
)

/** 已实例化插件及其来源路径。 */
data class LoadedJvmPlugin(
    val plugin: JvmPlugin,
    val sourcePath: String?,
)

/** 用于发现插件入口类的策略接口。 */
interface JvmPluginLocator {
    fun locate(): List<PluginLoadCandidate>
}

/**
 * 通过 `META-INF/autodroidx/plugins.list` 资源发现插件。
 *
 * 它起到类似 `ServiceLoader` 的作用，但规则更可控：清单文件中每行
 * 写一个插件主类，并可选地通过
 * `META-INF/autodroidx/plugins/<class>.properties` 提供描述覆盖。
 */
class ResourceJvmPluginLocator(
    private val classLoader: ClassLoader,
    private val resourceName: String = DEFAULT_PLUGIN_ENTRY_RESOURCE,
    private val sourcePath: String? = null,
) : JvmPluginLocator {
    override fun locate(): List<PluginLoadCandidate> {
        val resources = classLoader.getResources(resourceName)
        val candidates = mutableListOf<PluginLoadCandidate>()
        while (resources.hasMoreElements()) {
            val resource = resources.nextElement()
            resource.openStream().bufferedReader().useLines { lines ->
                lines.map(String::trim)
                    .filter { it.isNotBlank() && !it.startsWith("#") }
                    .forEach { className ->
                        candidates += PluginLoadCandidate(
                            className = className,
                            classLoader = classLoader,
                            sourcePath = sourcePath ?: resource.toString(),
                            descriptionOverride = loadDescriptorOverride(classLoader, className),
                        )
                    }
            }
        }
        return candidates
    }

    private fun loadDescriptorOverride(
        classLoader: ClassLoader,
        className: String,
    ): PluginDescription? {
        val path = DEFAULT_PLUGIN_DESCRIPTOR_PREFIX + className + DEFAULT_PLUGIN_DESCRIPTOR_SUFFIX
        val stream = classLoader.getResourceAsStream(path) ?: return null
        val properties = Properties()
        stream.use(properties::load)
        val id = properties.getProperty("id")?.trim().orEmpty()
        val version = properties.getProperty("version")?.trim().orEmpty()
        if (id.isBlank() || version.isBlank()) {
            return null
        }
        return PluginDescription(
            id = id,
            version = version,
            name = properties.getProperty("name")?.trim()?.ifBlank { null },
            author = properties.getProperty("author")?.trim()?.ifBlank { null },
            dependencies = parseDependencies(properties.getProperty("dependencies")),
            info = properties.getProperty("info")?.trim()?.ifBlank { null },
        )
    }
}

/**
 * 扫描外部插件目录，并通过 [DexClassLoader] 加载 JAR/APK 插件。
 *
 * 设备侧载插件当前约定放在 `/data/local/tmp/autodroidx/plugins` 目录。
 */
class JarDirectoryPluginLocator(
    private val pluginDirectory: File,
    private val optimizedDirectory: File = File(DEFAULT_PLUGIN_OPTIMIZED_DIRECTORY),
    private val parentClassLoader: ClassLoader = checkNotNull(JvmPluginLoader::class.java.classLoader),
) : JvmPluginLocator {
    override fun locate(): List<PluginLoadCandidate> {
        if (!pluginDirectory.exists() || !pluginDirectory.isDirectory) {
            return emptyList()
        }
        optimizedDirectory.mkdirs()
        return pluginDirectory.listFiles()
            .orEmpty()
            .filter { file ->
                file.isFile && (file.extension.equals("jar", ignoreCase = true) || file.extension.equals("apk", ignoreCase = true))
            }.flatMap { file ->
                val classLoader = DexClassLoader(
                    file.absolutePath,
                    optimizedDirectory.absolutePath,
                    null,
                    parentClassLoader,
                )
                ResourceJvmPluginLocator(
                    classLoader = classLoader,
                    sourcePath = file.absolutePath,
                ).locate()
            }
    }
}

/**
 * 负责发现、校验并实例化 JVM 插件。
 *
 * 当前加载器只接受满足以下条件的插件主类：
 * - 能被给定类加载器成功解析
 * - 实现了 [JvmPlugin]
 * - 通过 Kotlin `INSTANCE` 或 Java 静态 `getInstance()` 暴露单例
 */
class JvmPluginLoader(
    private val locators: List<JvmPluginLocator>,
    private val logger: ADXLogger = DefaultADXLogger("plugin_loader"),
) {
    /** 从所有 locator 加载插件，并按类名去重。 */
    fun loadAll(): List<LoadedJvmPlugin> {
        val deduplicated = LinkedHashMap<String, PluginLoadCandidate>()
        locators.flatMap(JvmPluginLocator::locate).forEach { candidate ->
            deduplicated.putIfAbsent(candidate.className, candidate)
        }
        return deduplicated.values.mapNotNull(::instantiateOrNull)
    }

    private fun instantiateOrNull(candidate: PluginLoadCandidate): LoadedJvmPlugin? {
        val clazz = runCatching { Class.forName(candidate.className, true, candidate.classLoader) }
            .getOrElse { error ->
                logger.warn("Skip plugin class ${candidate.className}: ${error.message}")
                return null
            }
        if (!JvmPlugin::class.java.isAssignableFrom(clazz)) {
            logger.warn("Skip plugin class ${candidate.className}: does not implement JvmPlugin")
            return null
        }
        val instance = runCatching { instantiateSingleton(clazz) }
            .getOrElse { error ->
                logger.warn("Skip plugin class ${candidate.className}: ${error.message}")
                return null
            }
        val plugin = instance as? JvmPlugin
            ?: run {
                logger.warn("Skip plugin class ${candidate.className}: singleton is not a JvmPlugin")
                return null
            }
        candidate.descriptionOverride?.let { override ->
            require(override.id == plugin.description.id) {
                "Descriptor override id mismatch for ${candidate.className}: ${override.id} != ${plugin.description.id}"
            }
        }
        return LoadedJvmPlugin(
            plugin = plugin.withDescriptionOverride(candidate.descriptionOverride),
            sourcePath = candidate.sourcePath,
        )
    }

    private fun instantiateSingleton(clazz: Class<*>): Any {
        // Kotlin `object` 单例会编译为公开静态 INSTANCE 字段。
        clazz.declaredFields.firstOrNull { field ->
            field.name == "INSTANCE" && java.lang.reflect.Modifier.isStatic(field.modifiers)
        }?.let { field ->
            field.isAccessible = true
            return checkNotNull(field.get(null)) {
                "Static INSTANCE is null for ${clazz.name}"
            }
        }
        // Java 插件当前要求提供显式静态单例访问器。
        clazz.declaredMethods.firstOrNull { method ->
            method.name == "getInstance" &&
                method.parameterCount == 0 &&
                java.lang.reflect.Modifier.isStatic(method.modifiers)
        }?.let { method ->
            method.isAccessible = true
            return checkNotNull(method.invoke(null)) {
                "Static getInstance() returned null for ${clazz.name}"
            }
        }
        error("Plugin main class must expose a singleton via INSTANCE or static getInstance()")
    }

    companion object {
        /** 创建默认加载器，同时扫描 classpath 和侧载插件目录。 */
        fun default(parentClassLoader: ClassLoader = checkNotNull(JvmPluginLoader::class.java.classLoader)): JvmPluginLoader =
            JvmPluginLoader(
                locators = listOf(
                    ResourceJvmPluginLocator(classLoader = parentClassLoader, sourcePath = "classpath"),
                    JarDirectoryPluginLocator(
                        pluginDirectory = File(DEFAULT_PLUGIN_DIRECTORY),
                        parentClassLoader = parentClassLoader,
                    ),
                ),
            )
    }
}

private fun parseDependencies(raw: String?): List<PluginDependency> =
    raw?.split(';')
        ?.mapNotNull { token ->
            val value = token.trim()
            if (value.isBlank()) {
                null
            } else {
                val parts = value.split('@', limit = 2)
                PluginDependency(
                    id = parts[0].trim(),
                    versionRange = parts.getOrNull(1)?.trim()?.ifBlank { null },
                )
            }
        }.orEmpty()

private fun JvmPlugin.withDescriptionOverride(override: PluginDescription?): JvmPlugin {
    if (override == null) {
        return this
    }
    val delegate = this
    if (override == delegate.description) {
        return delegate
    }
    return DelegatingJvmPlugin(delegate, override)
}

/**
 * 对插件做一层包装，使资源文件中的描述信息可以覆盖类内声明的
 * [JvmPlugin.description]，而无需改写插件本身实现。
 */
private class DelegatingJvmPlugin(
    private val delegate: JvmPlugin,
    override val description: PluginDescription,
) : JvmPlugin,
    OperationApiExtension,
    VisionApiExtension,
    SystemApiExtension,
    SessionCommandPlugin {
    override val pluginType: PluginType = delegate.pluginType

    override fun onInit(context: JvmPluginContext) = delegate.onInit(context.copy(description = description))

    override fun onLoad(context: JvmPluginContext) = delegate.onLoad(context.copy(description = description))

    override fun onEnable(context: JvmPluginContext) = delegate.onEnable(context.copy(description = description))

    override fun onDisable(context: JvmPluginContext) = delegate.onDisable(context.copy(description = description))

    override fun createOperationHandlers(): List<com.dazecake.autodroidx.api.operation.OperationApiHandler> =
        (delegate as? OperationApiExtension)?.createOperationHandlers().orEmpty()

    override fun createVisionHandlers(): List<com.dazecake.autodroidx.api.vision.VisionApiHandler> =
        (delegate as? VisionApiExtension)?.createVisionHandlers().orEmpty()

    override fun createSystemHandlers(): List<com.dazecake.autodroidx.api.system.SystemApiHandler> =
        (delegate as? SystemApiExtension)?.createSystemHandlers().orEmpty()

    override fun createSessionCommandHandlers(): List<PluginSessionCommandHandler> =
        (delegate as? SessionCommandPlugin)?.createSessionCommandHandlers().orEmpty()
}
