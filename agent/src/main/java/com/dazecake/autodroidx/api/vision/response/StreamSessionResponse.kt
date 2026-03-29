package com.dazecake.autodroidx.api.vision.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 帧流会话状态响应。
 *
 * @property running 当前流会话是否正在运行。
 * @property intervalMs 当前取帧间隔。
 * @property capturedFrames 已捕获帧总数。
 * @property bufferedFrames 当前缓冲帧数量。
 * @property lastCaptureEpochMs 最近一次捕获时间戳。
 * @property lastFrameIntervalMs 最近两帧之间的间隔。
 * @property averageFrameIntervalMs 当前会话平均帧间隔。
 * @property averageCaptureDurationMs 当前会话平均抓帧耗时。
 * @property maxCaptureDurationMs 当前会话最大抓帧耗时。
 * @property latestProvider 最近一帧使用的 provider。
 * @property latestFrameSourceType 最近一帧使用的帧源类型。
 * @property lastError 最近一次错误信息。
 */
@Serializable
data class StreamSessionResponse(
    @SerialName("running")
    val running: Boolean,
    @SerialName("intervalMs")
    val intervalMs: Int,
    @SerialName("capturedFrames")
    val capturedFrames: Long,
    @SerialName("bufferedFrames")
    val bufferedFrames: Int,
    @SerialName("lastCaptureEpochMs")
    val lastCaptureEpochMs: Long?,
    @SerialName("lastFrameIntervalMs")
    val lastFrameIntervalMs: Long?,
    @SerialName("averageFrameIntervalMs")
    val averageFrameIntervalMs: Long?,
    @SerialName("averageCaptureDurationMs")
    val averageCaptureDurationMs: Long?,
    @SerialName("maxCaptureDurationMs")
    val maxCaptureDurationMs: Long?,
    @SerialName("latestProvider")
    val latestProvider: String?,
    @SerialName("latestFrameSourceType")
    val latestFrameSourceType: String?,
    @SerialName("lastError")
    val lastError: String?,
) : ApiPayload
