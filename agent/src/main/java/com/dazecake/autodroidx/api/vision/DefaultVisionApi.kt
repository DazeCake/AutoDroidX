package com.dazecake.autodroidx.api.vision

import com.dazecake.autodroidx.api.vision.handler.AccessibilityVisionApiHandler
import com.dazecake.autodroidx.api.vision.handler.FrameSourceVisionApiHandler
import com.dazecake.autodroidx.api.vision.handler.ShellDumpUiVisionApiHandler
import com.dazecake.autodroidx.api.vision.request.FindColorRequest
import com.dazecake.autodroidx.api.vision.request.SamplePixelRequest
import com.dazecake.autodroidx.api.vision.request.SampleRegionRequest
import com.dazecake.autodroidx.api.vision.request.StreamRecentRequest
import com.dazecake.autodroidx.api.vision.request.StreamStartRequest
import com.dazecake.autodroidx.api.vision.response.DumpUiResponse
import com.dazecake.autodroidx.api.vision.response.FindColorResponse
import com.dazecake.autodroidx.api.vision.response.PixelSampleResponse
import com.dazecake.autodroidx.api.vision.response.RegionSampleResponse
import com.dazecake.autodroidx.api.vision.response.ScreenshotResponse
import com.dazecake.autodroidx.api.vision.response.StreamRecentResponse
import com.dazecake.autodroidx.api.vision.response.StreamSessionResponse
import com.dazecake.autodroidx.runtime.accessibility.AccessibilityRuntime
import com.dazecake.autodroidx.runtime.shell.ShellUiRuntime
import com.dazecake.autodroidx.runtime.vision.AndroidBitmapFrameAnalysisRuntime
import com.dazecake.autodroidx.runtime.vision.VisionFrameCoordinator

/**
 * [VisionApi] 默认实现。
 *
 * 当前 provider 组织方式：
 * - `accessibility` / `shell` 负责 UI 结构类视觉语义入口
 * - `frame_source` 负责截图、像素分析和连续帧流
 */
class DefaultVisionApi(
    frameCoordinator: VisionFrameCoordinator,
    accessibilityRuntime: AccessibilityRuntime,
    shellUiRuntime: ShellUiRuntime,
) : VisionApi {
    private val registry = VisionApiRegistry(
        handlers = listOf(
            AccessibilityVisionApiHandler(accessibilityRuntime),
            FrameSourceVisionApiHandler(
                frameCoordinator = frameCoordinator,
                frameAnalysisRuntime = AndroidBitmapFrameAnalysisRuntime(),
            ),
            ShellDumpUiVisionApiHandler(shellUiRuntime),
        )
    )
    private val router = VisionApiRouter(registry)
    private val fallback = VisionApiFallback(router)

    override fun dumpUi(): DumpUiResponse = fallback.dumpUi()
    override fun screenshot(): ScreenshotResponse = fallback.screenshot()
    override fun samplePixel(request: SamplePixelRequest): PixelSampleResponse = fallback.samplePixel(request)
    override fun sampleRegion(request: SampleRegionRequest): RegionSampleResponse = fallback.sampleRegion(request)
    override fun findColor(request: FindColorRequest): FindColorResponse = fallback.findColor(request)
    override fun streamStart(request: StreamStartRequest): StreamSessionResponse = fallback.streamStart(request)
    override fun streamStatus(): StreamSessionResponse = fallback.streamStatus()
    override fun streamStop(): StreamSessionResponse = fallback.streamStop()
    override fun streamRecent(request: StreamRecentRequest): StreamRecentResponse = fallback.streamRecent(request)
}
