package com.dazecake.autodroidx.api.vision.handler

import com.dazecake.autodroidx.api.vision.VisionApiHandler
import com.dazecake.autodroidx.api.vision.mapper.toFindColorResponse
import com.dazecake.autodroidx.api.vision.mapper.toPixelSampleResponse
import com.dazecake.autodroidx.api.vision.mapper.toRegionSampleResponse
import com.dazecake.autodroidx.api.vision.mapper.toScreenshotResponse
import com.dazecake.autodroidx.api.vision.mapper.toStreamRecentResponse
import com.dazecake.autodroidx.api.vision.mapper.toStreamSessionResponse
import com.dazecake.autodroidx.api.vision.mapper.toWaitPixelResponse
import com.dazecake.autodroidx.api.vision.request.FindColorRequest
import com.dazecake.autodroidx.api.vision.request.SamplePixelRequest
import com.dazecake.autodroidx.api.vision.request.SampleRegionRequest
import com.dazecake.autodroidx.api.vision.request.StreamRecentRequest
import com.dazecake.autodroidx.api.vision.request.StreamStartRequest
import com.dazecake.autodroidx.api.vision.request.WaitPixelRequest
import com.dazecake.autodroidx.api.vision.response.DumpUiResponse
import com.dazecake.autodroidx.api.vision.response.FindColorResponse
import com.dazecake.autodroidx.api.vision.response.PixelSampleResponse
import com.dazecake.autodroidx.api.vision.response.RegionSampleResponse
import com.dazecake.autodroidx.api.vision.response.ScreenshotResponse
import com.dazecake.autodroidx.api.vision.response.StreamRecentResponse
import com.dazecake.autodroidx.api.vision.response.StreamSessionResponse
import com.dazecake.autodroidx.api.vision.response.WaitPixelResponse
import com.dazecake.autodroidx.runtime.vision.FrameAnalysisRuntime
import com.dazecake.autodroidx.runtime.vision.VisionFrameCoordinator
import com.dazecake.autodroidx.runtime.vision.parseHexColor

/**
 * 帧源视觉 provider。
 *
 * 它是当前视觉能力的核心实现，负责：
 * - 单帧抓取
 * - 单帧/流帧分析
 * - 帧流会话生命周期
 *
 * 这里不直接关心底层究竟来自 root、shell 还是 `surface_control`，
 * 统一交由 [VisionFrameCoordinator] 选择具体帧源。
 */
internal class FrameSourceVisionApiHandler(
    private val frameCoordinator: VisionFrameCoordinator,
    private val frameAnalysisRuntime: FrameAnalysisRuntime,
) : VisionApiHandler {
    override val providerName: String = "frame_source"
    override fun canScreenshot(): Boolean = frameCoordinator.hasSnapshotSource()
    override fun canSamplePixel(): Boolean = canScreenshot()
    override fun canSampleRegion(): Boolean = canScreenshot()
    override fun canFindColor(): Boolean = canScreenshot()
    override fun canWaitPixel(): Boolean = frameCoordinator.hasAtomicVisionProvider()
    override fun canStreamStart(): Boolean = frameCoordinator.hasStreamSource()
    override fun canStreamStatus(): Boolean = true
    override fun canStreamStop(): Boolean = true
    override fun canStreamRecent(): Boolean = true

    override fun dumpUi(): DumpUiResponse = error("Frame source provider does not support dump_ui")

    override fun screenshot(): ScreenshotResponse =
        frameCoordinator.captureSnapshotFrame().toScreenshotResponse()

    override fun samplePixel(request: SamplePixelRequest): PixelSampleResponse {
        frameCoordinator.samplePixelAtomicallyOrNull(request.x, request.y)?.let { result ->
            return PixelSampleResponse(
                provider = result.providerName,
                frameSourceType = result.frameSourceType,
                remotePath = null,
                format = result.format,
                bytes = result.bytes,
                x = result.x,
                y = result.y,
                red = result.color.red,
                green = result.color.green,
                blue = result.color.blue,
                hex = result.color.toHex(),
            )
        }
        val frame = frameCoordinator.latestStreamAnalysisFrameOrNull()?.frame
            ?: frameCoordinator.captureSnapshotRegionFrame(
                x = request.x,
                y = request.y,
                x2 = request.x,
                y2 = request.y,
            )
        return try {
            frameAnalysisRuntime.samplePixel(frame, request.x, request.y).toPixelSampleResponse(frame)
        } finally {
            frame.release()
        }
    }

    override fun sampleRegion(request: SampleRegionRequest): RegionSampleResponse {
        val frame = frameCoordinator.latestStreamAnalysisFrameOrNull()?.frame
            ?: frameCoordinator.captureSnapshotRegionFrame(
                x = request.x,
                y = request.y,
                x2 = request.x2,
                y2 = request.y2,
            )
        return try {
            frameAnalysisRuntime.sampleRegion(frame, request.x, request.y, request.x2, request.y2)
                .toRegionSampleResponse(frame)
        } finally {
            frame.release()
        }
    }

    override fun findColor(request: FindColorRequest): FindColorResponse {
        val target = parseHexColor(request.targetHex)
        frameCoordinator.findColorAtomicallyOrNull(
            target = target,
            tolerance = request.tolerance,
            x = request.x,
            y = request.y,
            x2 = request.x2,
            y2 = request.y2,
        )?.let { result ->
            return FindColorResponse(
                provider = result.providerName,
                frameSourceType = result.frameSourceType,
                remotePath = null,
                format = result.format,
                bytes = result.bytes,
                targetHex = result.target.toHex(),
                tolerance = result.tolerance,
                matched = result.matched,
                x = result.x,
                y = result.y,
                red = result.color?.red,
                green = result.color?.green,
                blue = result.color?.blue,
                hex = result.color?.toHex(),
            )
        }
        val frame = if (request.x != null && request.y != null && request.x2 != null && request.y2 != null) {
            frameCoordinator.latestStreamAnalysisFrameOrNull()?.frame
                ?: frameCoordinator.captureSnapshotRegionFrame(
                    x = request.x,
                    y = request.y,
                    x2 = request.x2,
                    y2 = request.y2,
                )
        } else {
            frameCoordinator.latestAnalysisFrame()
        }
        return try {
            frameAnalysisRuntime.findColor(
                frame = frame,
                target = target,
                tolerance = request.tolerance,
                x = request.x,
                y = request.y,
                x2 = request.x2,
                y2 = request.y2,
            ).toFindColorResponse(frame)
        } finally {
            frame.release()
        }
    }

    override fun waitPixel(request: WaitPixelRequest): WaitPixelResponse {
        val target = parseHexColor(request.targetHex)
        val result = frameCoordinator.waitPixelAtomicallyOrNull(
            target = target,
            tolerance = request.tolerance,
            x = request.x,
            y = request.y,
            timeoutMs = request.timeoutMs,
            pollMs = request.pollMs,
            strategy = request.strategy,
        ) ?: error("Atomic wait_pixel is unavailable")
        return result.toWaitPixelResponse(target, request.tolerance)
    }

    override fun streamStart(request: StreamStartRequest): StreamSessionResponse =
        frameCoordinator.startStreamSession(request.intervalMs).toStreamSessionResponse()

    override fun streamStatus(): StreamSessionResponse =
        frameCoordinator.streamSessionStatus().toStreamSessionResponse()

    override fun streamStop(): StreamSessionResponse =
        frameCoordinator.stopStreamSession().toStreamSessionResponse()

    override fun streamRecent(request: StreamRecentRequest): StreamRecentResponse =
        frameCoordinator.recentStreamFrames(request.limit).toStreamRecentResponse()
}
