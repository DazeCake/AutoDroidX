package com.dazecake.autodroidx.api.vision

import com.dazecake.autodroidx.api.core.ApiMetadata
import com.dazecake.autodroidx.api.core.ApiRegistry
import com.dazecake.autodroidx.api.core.ApiRegistryWriter
import com.dazecake.autodroidx.api.core.NoopApiRegistry
import com.dazecake.autodroidx.api.vision.handler.AccessibilityVisionApiHandler
import com.dazecake.autodroidx.api.vision.handler.FrameSourceVisionApiHandler
import com.dazecake.autodroidx.api.vision.handler.ShellDumpUiVisionApiHandler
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
    private val frameCoordinator: VisionFrameCoordinator,
    private val accessibilityRuntime: AccessibilityRuntime,
    private val shellUiRuntime: ShellUiRuntime,
    private val apiRegistry: ApiRegistry = NoopApiRegistry,
) : AbstractVisionApi(
    metadata = ApiMetadata(
        id = "vision",
        version = "1.0.0",
        command = "vision",
        name = "Vision API",
        description = "图像观测、像素等待、帧流管理等正式视觉 API。",
    )
) {
    override fun registerCommands(registry: ApiRegistryWriter) {
        command(registry, "dumpUi", "导出 UI 结构快照")
        command(registry, "screenshot", "获取单帧截图")
        command(registry, "samplePixel", "采样单点像素")
        command(registry, "sampleRegion", "采样区域像素")
        command(registry, "findColor", "查找目标颜色")
        command(registry, "waitPixel", "等待单点像素命中")
        command(registry, "streamStart", "启动视觉流")
        command(registry, "streamStatus", "查询视觉流状态")
        command(registry, "streamStop", "停止视觉流")
        command(registry, "streamRecent", "读取最近帧元数据")
    }

    private fun fallback(): VisionApiFallback =
        VisionApiFallback(
            VisionApiRouter(
                VisionApiRegistry(
                    handlers = buildList {
                        addAll(apiRegistry.visionHandlers())
                        add(AccessibilityVisionApiHandler(accessibilityRuntime))
                        add(
                            FrameSourceVisionApiHandler(
                                frameCoordinator = frameCoordinator,
                                frameAnalysisRuntime = AndroidBitmapFrameAnalysisRuntime(),
                            )
                        )
                        add(ShellDumpUiVisionApiHandler(shellUiRuntime))
                    }
                )
            )
        )

    override fun dumpUi(): DumpUiResponse = fallback().dumpUi()
    override fun screenshot(): ScreenshotResponse = fallback().screenshot()
    override fun samplePixel(request: SamplePixelRequest): PixelSampleResponse = fallback().samplePixel(request)
    override fun sampleRegion(request: SampleRegionRequest): RegionSampleResponse = fallback().sampleRegion(request)
    override fun findColor(request: FindColorRequest): FindColorResponse = fallback().findColor(request)
    override fun waitPixel(request: WaitPixelRequest): WaitPixelResponse = fallback().waitPixel(request)
    override fun streamStart(request: StreamStartRequest): StreamSessionResponse = fallback().streamStart(request)
    override fun streamStatus(): StreamSessionResponse = fallback().streamStatus()
    override fun streamStop(): StreamSessionResponse = fallback().streamStop()
    override fun streamRecent(request: StreamRecentRequest): StreamRecentResponse = fallback().streamRecent(request)
}
