package com.dazecake.autodroidx.runner.benchmark.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 找色点击基准测试响应。
 *
 * @property packageName 参与测试的应用包名。
 * @property success 是否全部轮次均成功完成。
 * @property rounds 总轮次。
 * @property completedRounds 已完成轮次。
 * @property streamIntervalMs 实际使用的帧流间隔。
 * @property targetHex 目标颜色。
 * @property tolerance 实际使用的容差。
 * @property atomicWaitStrategy 实际使用的 atomic 单点等待策略。
 * @property totalDurationMs 整个基准测试总耗时。
 * @property averageObservationLatencyMs agent 平均观察段耗时。
 * @property averageDispatchLatencyMs agent 平均派发段耗时。
 * @property averageEndToEndLatencyMs 应用侧平均总延迟。
 * @property minEndToEndLatencyMs 应用侧最小总延迟。
 * @property maxEndToEndLatencyMs 应用侧最大总延迟。
 * @property averageFindColorLatencyMs runner 平均找色延迟。
 * @property averageFrameAcquireWaitMs 找色阶段平均帧等待时长。
 * @property averageFrameAnalysisMs 找色阶段平均分析时长。
 * @property averageCompletionLatencyMs 应用确认点击完成的平均延迟。
 * @property averageUiRenderFps 页面平均 UI 渲染 fps。
 * @property maxUiRenderFps 页面最高 UI 渲染 fps。
 * @property averageVisibleUiFps 目标出现时的平均 UI fps。
 * @property averageClickedUiFps 点击完成时的平均 UI fps。
 * @property averageRoiFrameIntervalMs ROI 会话平均帧间隔。
 * @property lastRoiFrameIntervalMs 最后一轮命中时 ROI 会话最近帧间隔。
 * @property averageStreamFrameIntervalMs 帧流平均帧间隔。
 * @property averageStreamCaptureDurationMs 帧流平均抓帧耗时。
 * @property maxStreamCaptureDurationMs 帧流最大抓帧耗时。
 * @property averageBridgeFrameIntervalMs bridge 平均帧间隔。
 * @property frameSourceType 本次测试主要帧源类型。
 * @property clickProvider 本次测试主要点击 provider。
 * @property roundsResult 每轮详细结果。
 */
@Serializable
data class BenchmarkColorReactionResponse(
    @SerialName("packageName")
    val packageName: String,
    @SerialName("success")
    val success: Boolean,
    @SerialName("rounds")
    val rounds: Int,
    @SerialName("completedRounds")
    val completedRounds: Int,
    @SerialName("streamIntervalMs")
    val streamIntervalMs: Int,
    @SerialName("targetHex")
    val targetHex: String,
    @SerialName("tolerance")
    val tolerance: Int,
    @SerialName("atomicWaitStrategy")
    val atomicWaitStrategy: String,
    @SerialName("totalDurationMs")
    val totalDurationMs: Long,
    @SerialName("averageObservationLatencyMs")
    val averageObservationLatencyMs: Long,
    @SerialName("averageDispatchLatencyMs")
    val averageDispatchLatencyMs: Long,
    @SerialName("averageEndToEndLatencyMs")
    val averageEndToEndLatencyMs: Long,
    @SerialName("minEndToEndLatencyMs")
    val minEndToEndLatencyMs: Long,
    @SerialName("maxEndToEndLatencyMs")
    val maxEndToEndLatencyMs: Long,
    @SerialName("averageFindColorLatencyMs")
    val averageFindColorLatencyMs: Long,
    @SerialName("averageFrameAcquireWaitMs")
    val averageFrameAcquireWaitMs: Long,
    @SerialName("averageFrameAnalysisMs")
    val averageFrameAnalysisMs: Long,
    @SerialName("averageCompletionLatencyMs")
    val averageCompletionLatencyMs: Long,
    @SerialName("averageUiRenderFps")
    val averageUiRenderFps: Int,
    @SerialName("maxUiRenderFps")
    val maxUiRenderFps: Int,
    @SerialName("averageVisibleUiFps")
    val averageVisibleUiFps: Int,
    @SerialName("averageClickedUiFps")
    val averageClickedUiFps: Int,
    @SerialName("averageRoiFrameIntervalMs")
    val averageRoiFrameIntervalMs: Long,
    @SerialName("lastRoiFrameIntervalMs")
    val lastRoiFrameIntervalMs: Long,
    @SerialName("averageStreamFrameIntervalMs")
    val averageStreamFrameIntervalMs: Long?,
    @SerialName("averageStreamCaptureDurationMs")
    val averageStreamCaptureDurationMs: Long?,
    @SerialName("maxStreamCaptureDurationMs")
    val maxStreamCaptureDurationMs: Long?,
    @SerialName("averageBridgeFrameIntervalMs")
    val averageBridgeFrameIntervalMs: Long?,
    @SerialName("frameSourceType")
    val frameSourceType: String?,
    @SerialName("clickProvider")
    val clickProvider: String?,
    @SerialName("roundsResult")
    val roundsResult: List<BenchmarkColorReactionRoundResult>,
) : ApiPayload
