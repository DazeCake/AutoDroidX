package com.dazecake.autodroidx.api.vision.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 最近缓冲帧查询响应。
 *
 * @property running 当前流会话是否正在运行。
 * @property requestedLimit 本次请求的帧数量上限。
 * @property availableFrames 当前可读取帧数量。
 * @property frames 返回的最近帧元数据列表。
 */
@Serializable
data class StreamRecentResponse(
    @SerialName("running")
    val running: Boolean,
    @SerialName("requestedLimit")
    val requestedLimit: Int,
    @SerialName("availableFrames")
    val availableFrames: Int,
    @SerialName("frames")
    val frames: List<StreamFrameMetadataResponse>,
) : ApiPayload
