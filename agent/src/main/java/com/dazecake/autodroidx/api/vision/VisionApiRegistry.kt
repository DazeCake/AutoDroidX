package com.dazecake.autodroidx.api.vision

/** 保存视觉 API 当前注册的 provider 列表。 */
internal class VisionApiRegistry(
    val handlers: List<VisionApiHandler>,
)
