package com.dazecake.autodroidx.api.vision.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 最近缓冲帧查询请求。
 *
 * @property limit 期望返回的最近帧数量上限。
 */
@Serializable
data class StreamRecentRequest(
    @SerialName("limit")
    val limit: Int = 5,
)
