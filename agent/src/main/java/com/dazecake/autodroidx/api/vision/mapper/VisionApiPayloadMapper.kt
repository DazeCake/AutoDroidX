package com.dazecake.autodroidx.api.vision.mapper

import com.dazecake.autodroidx.api.vision.response.FindColorResponse
import com.dazecake.autodroidx.api.vision.response.PixelSampleResponse
import com.dazecake.autodroidx.api.vision.response.RegionSampleResponse
import com.dazecake.autodroidx.api.vision.response.ScreenshotResponse
import com.dazecake.autodroidx.api.vision.response.StreamFrameMetadataResponse
import com.dazecake.autodroidx.api.vision.response.StreamRecentResponse
import com.dazecake.autodroidx.api.vision.response.StreamSessionResponse
import com.dazecake.autodroidx.api.vision.response.WaitPixelResponse
import com.dazecake.autodroidx.runtime.vision.AtomicWaitPixelResult
import com.dazecake.autodroidx.runtime.vision.CapturedFrame
import com.dazecake.autodroidx.runtime.vision.ColorMatch
import com.dazecake.autodroidx.runtime.vision.PixelSample
import com.dazecake.autodroidx.runtime.vision.RegionSample
import com.dazecake.autodroidx.runtime.vision.RgbColor
import com.dazecake.autodroidx.runtime.vision.stream.StreamRecentFramesSnapshot
import com.dazecake.autodroidx.runtime.vision.stream.StreamSessionStatus

/** 将单帧结果归一化成统一响应。 */
internal fun CapturedFrame.toScreenshotResponse(): ScreenshotResponse =
    ScreenshotResponse(
        provider = providerName,
        frameSourceType = frameSourceType,
        remotePath = remotePath,
        format = format,
        bytes = bytes,
    )

/** 将像素采样结果与帧来源元数据合并。 */
internal fun PixelSample.toPixelSampleResponse(frame: CapturedFrame): PixelSampleResponse = PixelSampleResponse(
    provider = frame.providerName,
    frameSourceType = frame.frameSourceType,
    remotePath = frame.remotePath,
    format = frame.format,
    bytes = frame.bytes,
    x = x,
    y = y,
    red = color.red,
    green = color.green,
    blue = color.blue,
    hex = color.toHex(),
)

/** 将区域采样结果与帧来源元数据合并。 */
internal fun RegionSample.toRegionSampleResponse(frame: CapturedFrame): RegionSampleResponse = RegionSampleResponse(
    provider = frame.providerName,
    frameSourceType = frame.frameSourceType,
    remotePath = frame.remotePath,
    format = frame.format,
    bytes = frame.bytes,
    x = bounds.left,
    y = bounds.top,
    x2 = bounds.right,
    y2 = bounds.bottom,
    width = bounds.width,
    height = bounds.height,
    sampleCount = sampleCount,
    red = averageColor.red,
    green = averageColor.green,
    blue = averageColor.blue,
    hex = averageColor.toHex(),
)

/** 将颜色查找结果与帧来源元数据合并。 */
internal fun ColorMatch.toFindColorResponse(frame: CapturedFrame): FindColorResponse = FindColorResponse(
    provider = frame.providerName,
    frameSourceType = frame.frameSourceType,
    remotePath = frame.remotePath,
    format = frame.format,
    bytes = frame.bytes,
    targetHex = target.toHex(),
    tolerance = tolerance,
    matched = matched,
    x = x,
    y = y,
    red = color?.red,
    green = color?.green,
    blue = color?.blue,
    hex = color?.toHex(),
)

internal fun AtomicWaitPixelResult.toWaitPixelResponse(
    target: RgbColor,
    tolerance: Int,
): WaitPixelResponse = WaitPixelResponse(
    provider = providerName,
    frameSourceType = frameSourceType,
    remotePath = null,
    format = format,
    bytes = bytes,
    targetHex = target.toHex(),
    tolerance = tolerance,
    matched = matched,
    x = x,
    y = y,
    red = color?.red,
    green = color?.green,
    blue = color?.blue,
    hex = color?.toHex(),
    sequence = sequence,
    frameAcquireWaitMs = frameAcquireWaitMs,
    frameAnalysisMs = frameAnalysisMs,
    matchedFrameElapsedMs = matchedFrameElapsedMs,
    matchedFrameListenerElapsedMs = matchedFrameListenerElapsedMs,
    matchedFrameSampledElapsedMs = matchedFrameSampledElapsedMs,
    resultReturnedElapsedMs = resultReturnedElapsedMs,
    roiPreWaitMs = roiPreWaitMs,
    roiSessionBuildMs = roiSessionBuildMs,
    roiSessionReused = roiSessionReused,
    roiLastFrameIntervalMs = roiLastFrameIntervalMs,
    roiAverageFrameIntervalMs = roiAverageFrameIntervalMs,
)

/** 将流会话状态标准化为协议输出。 */
internal fun StreamSessionStatus.toStreamSessionResponse(): StreamSessionResponse =
    StreamSessionResponse(
        running = running,
        intervalMs = intervalMs,
        capturedFrames = capturedFrames,
        bufferedFrames = bufferedFrames,
        lastCaptureEpochMs = lastCaptureEpochMs,
        lastFrameIntervalMs = lastFrameIntervalMs,
        averageFrameIntervalMs = averageFrameIntervalMs,
        averageCaptureDurationMs = averageCaptureDurationMs,
        maxCaptureDurationMs = maxCaptureDurationMs,
        latestProvider = latestProvider,
        latestFrameSourceType = latestFrameSourceType,
        lastError = lastError,
    )

/** 将最近缓冲的帧元数据输出给调用方，而不泄漏帧实体本身。 */
internal fun StreamRecentFramesSnapshot.toStreamRecentResponse(): StreamRecentResponse =
    StreamRecentResponse(
        running = running,
        requestedLimit = requestedLimit,
        availableFrames = availableFrames,
        frames = frames.map { frame ->
            StreamFrameMetadataResponse(
                sequence = frame.sequence,
                capturedAtEpochMs = frame.capturedAtEpochMs,
                provider = frame.providerName,
                frameSourceType = frame.frameSourceType,
                format = frame.format,
                bytes = frame.bytes,
                hasBitmap = frame.hasBitmap,
                remotePath = frame.remotePath,
            )
        },
    )
