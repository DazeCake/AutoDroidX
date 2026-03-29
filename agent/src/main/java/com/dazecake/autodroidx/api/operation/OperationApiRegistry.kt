package com.dazecake.autodroidx.api.operation

/** 保存操作 API 当前注册的 provider 列表。 */
internal class OperationApiRegistry(
    val handlers: List<OperationApiHandler>,
)
