package com.dazecake.autodroidx.api.core

import com.dazecake.autodroidx.plugin.ADXLogger

/** API 运行时上下文。 */
data class ApiContext(
    val registry: ApiRegistry,
    val logger: ADXLogger,
)

/**
 * 正式 API 的抽象基类。
 *
 * 该基类统一提供：
 * - 上下文注入
 * - 日志访问
 * - 命令元数据自注册
 */
abstract class BaseApi(
    final override val metadata: ApiMetadata,
) : Api {
    protected lateinit var context: ApiContext
        private set

    protected val registry: ApiRegistry
        get() = context.registry

    protected val logger: ADXLogger
        get() = context.logger

    internal fun attachContext(context: ApiContext) {
        this.context = context
        onAttached()
    }

    internal fun registerInto(registry: ApiRegistryWriter) {
        registerCommands(registry)
    }

    protected open fun onAttached() = Unit

    protected open fun registerCommands(registry: ApiRegistryWriter) = Unit

    protected fun command(
        registry: ApiRegistryWriter,
        methodName: String,
        description: String? = null,
    ) {
        registry.registerCommand(
            ApiCommandMetadata(
                apiId = metadata.id,
                methodName = methodName,
                command = "${metadata.command}.${methodName.camelToSnake()}",
                description = description,
            )
        )
    }
}

private fun String.camelToSnake(): String =
    buildString(length + 4) {
        this@camelToSnake.forEachIndexed { index, char ->
            if (char.isUpperCase()) {
                if (index > 0) append('_')
                append(char.lowercaseChar())
            } else {
                append(char)
            }
        }
    }
