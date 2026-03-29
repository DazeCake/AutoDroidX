package com.dazecake.autodroidx.api.vision.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 启动帧流会话请求。
 *
 * @property intervalMs 目标取帧间隔，单位毫秒。
 */
@Serializable
data class StreamStartRequest(
    @SerialName("intervalMs")
    val intervalMs: Int? = null,
)
