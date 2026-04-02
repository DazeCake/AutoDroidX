package com.dazecake.autodroidx.plugin

import com.dazecake.autodroidx.api.operation.OperationApi
import com.dazecake.autodroidx.api.system.SystemApi
import com.dazecake.autodroidx.api.vision.VisionApi
import com.dazecake.autodroidx.runtime.RuntimeMetadata
import kotlinx.serialization.json.JsonObject

/**
 * 暴露给 session 命令型插件的宿主服务集合。
 *
 * 该接口刻意只暴露公共 API、运行时元数据和单调时钟能力，插件代码应
 * 优先通过这些公开能力工作，而不是直接依赖内部 runtime 实现。
 */
interface PluginHostServices {
    val operationApi: OperationApi
    val visionApi: VisionApi
    val systemApi: SystemApi
    val runtimeMetadata: RuntimeMetadata
    fun monotonicNowMs(): Long
}

/** 由 [DefaultPluginManager] 在运行时绑定的默认不可变实现。 */
data class DefaultPluginHostServices(
    override val operationApi: OperationApi,
    override val visionApi: VisionApi,
    override val systemApi: SystemApi,
    override val runtimeMetadata: RuntimeMetadata,
    private val monotonicNowProvider: () -> Long = { android.os.SystemClock.elapsedRealtime() },
) : PluginHostServices {
    override fun monotonicNowMs(): Long = monotonicNowProvider()
}

/**
 * 暴露自定义 session 命令的插件标记接口。
 *
 * 这是从 session 命令层桥接到插件代码的一层入口。若能力具有通用性，
 * 应优先扩展公共 API；session 命令更适合承载插件专用的编排入口。
 */
interface SessionCommandPlugin : JvmPlugin {
    fun createSessionCommandHandlers(): List<PluginSessionCommandHandler> = emptyList()
}

/** 处理插件导出的单个 session 命令。 */
interface PluginSessionCommandHandler {
    val commandName: String
    fun handle(payload: JsonObject, hostServices: PluginHostServices): JsonObject
}
