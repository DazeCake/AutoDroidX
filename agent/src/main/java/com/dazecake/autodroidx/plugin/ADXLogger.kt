package com.dazecake.autodroidx.plugin

import com.dazecake.autodroidx.utils.Log

/**
 * 暴露给插件使用的统一日志抽象。
 *
 * 插件应优先使用该接口，而不是直接依赖底层日志实现，以保证输出格式
 * 和前缀保持一致。
 */
interface ADXLogger {
    fun verbose(message: String)
    fun debug(message: String)
    fun info(message: String)
    fun warn(message: String)
    fun error(message: String)
    fun error(message: String, error: Throwable)
}

/** 默认日志实现，会自动为日志追加插件 ID 前缀。 */
internal class DefaultADXLogger(
    private val pluginId: String,
) : ADXLogger {
    override fun verbose(message: String) {
        Log.v(prefix(message))
    }

    override fun debug(message: String) {
        Log.d(prefix(message))
    }

    override fun info(message: String) {
        Log.i(prefix(message))
    }

    override fun warn(message: String) {
        Log.w(prefix(message))
    }

    override fun error(message: String) {
        Log.e(prefix(message))
    }

    override fun error(message: String, error: Throwable) {
        Log.e(prefix(message), error)
    }

    private fun prefix(message: String): String = "[plugin:$pluginId] $message"
}
