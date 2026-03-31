package com.dazecake.autodroidx.runner.benchmark.response

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 找色点击基准测试单轮结果。
 *
 * @property roundIndex 轮次序号，从 1 开始。
 * @property targetVisibleAtMs 测试应用记录的目标出现时刻。
 * @property detectedAtMs runner 命中目标颜色的时刻。
 * @property clickDispatchedAtMs runner 发出点击动作的时刻。
 * @property clickCompletedAtMs 测试应用确认点击完成的时刻。
 * @property observationLatencyMs agent 从目标出现到观察到目标的时长。
 * @property dispatchLatencyMs agent 从观察到目标到发出点击的时长。
 * @property endToEndLatencyMs 应用侧真实记录的目标出现到点击完成总耗时。
 * @property findColorLatencyMs 目标出现到 runner 命中颜色的时长。
 * @property appActionLatencyMs 应用侧从完成找色到点击完成的动作耗时。
 * @property appRenderedFrameCount 目标出现到点击完成之间的应用渲染平均帧数。
 * @property singleFrameAcquireMs native 底层处理一帧 full_frame 的基准耗时，不含会话等待。
 * @property singlePointActionMs native 底层执行一次点击的基准耗时。
 * @property frameAcquireWaitMs 找色阶段中等待新帧可见的时长。
 * @property frameAnalysisMs 找色阶段中实际做像素分析的时长。
 * @property roiLastFrameIntervalMs 本轮命中时 ROI 会话最近一帧间隔。
 * @property roiAverageFrameIntervalMs 本轮命中时 ROI 会话平均帧间隔。
 * @property completionLatencyMs 发出点击到应用确认点击完成的时长。
 * @property targetVisibleUiFps 目标出现时页面实时 UI fps。
 * @property clickCompletedUiFps 点击完成时页面实时 UI fps。
 * @property matchedX 命中点击横坐标。
 * @property matchedY 命中点击纵坐标。
 * @property matchedHex 命中的颜色值。
 * @property frameSourceType 本轮使用的帧源类型。
 * @property clickProvider 本轮使用的点击 provider。
 */
@Serializable
data class BenchmarkColorReactionRoundResult(
    @SerialName("roundIndex")
    val roundIndex: Int,
    @SerialName("targetVisibleAtMs")
    val targetVisibleAtMs: Long,
    @SerialName("detectedAtMs")
    val detectedAtMs: Long,
    @SerialName("clickDispatchedAtMs")
    val clickDispatchedAtMs: Long,
    @SerialName("clickCompletedAtMs")
    val clickCompletedAtMs: Long,
    @SerialName("observationLatencyMs")
    val observationLatencyMs: Long,
    @SerialName("dispatchLatencyMs")
    val dispatchLatencyMs: Long,
    @SerialName("endToEndLatencyMs")
    val endToEndLatencyMs: Long,
    @SerialName("findColorLatencyMs")
    val findColorLatencyMs: Long,
    @SerialName("appActionLatencyMs")
    val appActionLatencyMs: Long,
    @SerialName("appRenderedFrameCount")
    val appRenderedFrameCount: Double,
    @SerialName("singleFrameAcquireMs")
    val singleFrameAcquireMs: Long,
    @SerialName("singlePointActionMs")
    val singlePointActionMs: Long,
    @SerialName("frameAcquireWaitMs")
    val frameAcquireWaitMs: Long,
    @SerialName("frameAnalysisMs")
    val frameAnalysisMs: Long,
    @SerialName("roiLastFrameIntervalMs")
    val roiLastFrameIntervalMs: Long,
    @SerialName("roiAverageFrameIntervalMs")
    val roiAverageFrameIntervalMs: Long,
    @SerialName("completionLatencyMs")
    val completionLatencyMs: Long,
    @SerialName("targetVisibleUiFps")
    val targetVisibleUiFps: Int,
    @SerialName("clickCompletedUiFps")
    val clickCompletedUiFps: Int,
    @SerialName("matchedX")
    val matchedX: Int,
    @SerialName("matchedY")
    val matchedY: Int,
    @SerialName("matchedHex")
    val matchedHex: String,
    @SerialName("frameSourceType")
    val frameSourceType: String,
    @SerialName("clickProvider")
    val clickProvider: String,
)
