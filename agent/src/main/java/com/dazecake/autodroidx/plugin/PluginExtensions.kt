package com.dazecake.autodroidx.plugin

import com.dazecake.autodroidx.api.operation.OperationApiHandler
import com.dazecake.autodroidx.api.system.SystemApiHandler
import com.dazecake.autodroidx.api.vision.VisionApiHandler

/** 为公共 `operation` API 域扩展额外 handler。 */
interface OperationApiExtension : JvmPlugin {
    fun createOperationHandlers(): List<OperationApiHandler> = emptyList()
}

/** 为公共 `vision` API 域扩展额外 handler。 */
interface VisionApiExtension : JvmPlugin {
    fun createVisionHandlers(): List<VisionApiHandler> = emptyList()
}

/** 为公共 `system` API 域扩展额外 handler。 */
interface SystemApiExtension : JvmPlugin {
    fun createSystemHandlers(): List<SystemApiHandler> = emptyList()
}

/** 聚合所有已启用插件导出的 API handler。 */
interface PluginExtensionRegistry {
    fun operationHandlers(): List<OperationApiHandler>
    fun visionHandlers(): List<VisionApiHandler>
    fun systemHandlers(): List<SystemApiHandler>
}

/** 当运行时未接入插件支持时使用的空注册表实现。 */
data object NoopPluginExtensionRegistry : PluginExtensionRegistry {
    override fun operationHandlers(): List<OperationApiHandler> = emptyList()
    override fun visionHandlers(): List<VisionApiHandler> = emptyList()
    override fun systemHandlers(): List<SystemApiHandler> = emptyList()
}
