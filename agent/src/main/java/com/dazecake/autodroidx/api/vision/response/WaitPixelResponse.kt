package com.dazecake.autodroidx.api.vision.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 原子等待单点像素结果。
 */
@Serializable
data class WaitPixelResponse(
    @SerialName("provider")
    val provider: String,
    @SerialName("frameSourceType")
    val frameSourceType: String,
    @SerialName("remotePath")
    val remotePath: String? = null,
    @SerialName("format")
    val format: String,
    @SerialName("bytes")
    val bytes: Int,
    @SerialName("targetHex")
    val targetHex: String,
    @SerialName("tolerance")
    val tolerance: Int,
    @SerialName("matched")
    val matched: Boolean,
    @SerialName("x")
    val x: Int? = null,
    @SerialName("y")
    val y: Int? = null,
    @SerialName("red")
    val red: Int? = null,
    @SerialName("green")
    val green: Int? = null,
    @SerialName("blue")
    val blue: Int? = null,
    @SerialName("hex")
    val hex: String? = null,
    @SerialName("sequence")
    val sequence: Long,
    @SerialName("frameAcquireWaitMs")
    val frameAcquireWaitMs: Long,
    @SerialName("frameAnalysisMs")
    val frameAnalysisMs: Long,
    @SerialName("matchedFrameElapsedMs")
    val matchedFrameElapsedMs: Long,
    @SerialName("matchedFrameListenerElapsedMs")
    val matchedFrameListenerElapsedMs: Long,
    @SerialName("matchedFrameSampledElapsedMs")
    val matchedFrameSampledElapsedMs: Long,
    @SerialName("resultReturnedElapsedMs")
    val resultReturnedElapsedMs: Long,
    @SerialName("roiPreWaitMs")
    val roiPreWaitMs: Long,
    @SerialName("roiSessionBuildMs")
    val roiSessionBuildMs: Long,
    @SerialName("roiSessionReused")
    val roiSessionReused: Boolean,
    @SerialName("roiLastFrameIntervalMs")
    val roiLastFrameIntervalMs: Long,
    @SerialName("roiAverageFrameIntervalMs")
    val roiAverageFrameIntervalMs: Long,
) : ApiPayload
