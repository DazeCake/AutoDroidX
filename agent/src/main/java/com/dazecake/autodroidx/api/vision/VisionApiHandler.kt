package com.dazecake.autodroidx.api.vision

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

/**
 * 视觉 provider 的统一契约。
 *
 * 这里把“能否处理某条视觉命令”与“如何执行该命令”绑定在一起，
 * 便于后续继续扩展 OCR、detector 或其它视觉 provider。
 */
interface VisionApiHandler {
    val providerName: String
    fun canDumpUi(): Boolean = false
    fun canScreenshot(): Boolean = false
    fun canSamplePixel(): Boolean = false
    fun canSampleRegion(): Boolean = false
    fun canFindColor(): Boolean = false
    fun canWaitPixel(): Boolean = false
    fun canStreamStart(): Boolean = false
    fun canStreamStatus(): Boolean = false
    fun canStreamStop(): Boolean = false
    fun canStreamRecent(): Boolean = false
    fun dumpUi(): DumpUiResponse
    fun screenshot(): ScreenshotResponse
    fun samplePixel(request: SamplePixelRequest): PixelSampleResponse
    fun sampleRegion(request: SampleRegionRequest): RegionSampleResponse
    fun findColor(request: FindColorRequest): FindColorResponse
    fun waitPixel(request: WaitPixelRequest): WaitPixelResponse = error("$providerName does not support wait_pixel")
    fun streamStart(request: StreamStartRequest): StreamSessionResponse
    fun streamStatus(): StreamSessionResponse
    fun streamStop(): StreamSessionResponse
    fun streamRecent(request: StreamRecentRequest): StreamRecentResponse
}
