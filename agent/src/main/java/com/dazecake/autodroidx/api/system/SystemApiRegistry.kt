package com.dazecake.autodroidx.api.system

/** 保存系统 API 当前可路由的 provider 列表。 */
internal class SystemApiRegistry(
    val handlers: List<SystemApiHandler>,
)
