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

/** 视觉 API 的对外门面，当前负责把能力入口收敛到 router。 */
internal class VisionApiFallback(
    private val router: VisionApiRouter,
) {
    fun dumpUi(): DumpUiResponse = router.dumpUi()
    fun screenshot(): ScreenshotResponse = router.screenshot()
    fun samplePixel(request: SamplePixelRequest): PixelSampleResponse = router.samplePixel(request)
    fun sampleRegion(request: SampleRegionRequest): RegionSampleResponse = router.sampleRegion(request)
    fun findColor(request: FindColorRequest): FindColorResponse = router.findColor(request)
    fun waitPixel(request: WaitPixelRequest): WaitPixelResponse = router.waitPixel(request)
    fun streamStart(request: StreamStartRequest): StreamSessionResponse = router.streamStart(request)
    fun streamStatus(): StreamSessionResponse = router.streamStatus()
    fun streamStop(): StreamSessionResponse = router.streamStop()
    fun streamRecent(request: StreamRecentRequest): StreamRecentResponse = router.streamRecent(request)
}
