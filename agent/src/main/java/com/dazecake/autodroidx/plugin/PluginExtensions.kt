package com.dazecake.autodroidx.plugin

import com.dazecake.autodroidx.api.core.ApiExtension
import com.dazecake.autodroidx.api.core.ApiOverride

/**
 * 新式 API 扩展插件接口。
 *
 * 插件可通过它向 [com.dazecake.autodroidx.api.core.ApiRegistry] 注册
 * API extension，而不再只局限于旧式 handler 扩展接口。
 */
interface ApiRegistryExtensionPlugin : JvmPlugin {
    fun createApiExtensions(): List<ApiExtension> = emptyList()
}

/**
 * 新式 API override 插件接口。
 *
 * 插件可通过它包装并重载现有正式 API 的实现。
 */
interface ApiRegistryOverridePlugin : JvmPlugin {
    fun createApiOverrides(): List<ApiOverride<*>> = emptyList()
}
