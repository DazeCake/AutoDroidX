package com.dazecake.autodroidx.api.vision.handler

import com.dazecake.autodroidx.api.vision.VisionApiHandler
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

/** 无障碍视觉 provider 当前只承接基于语义树的 UI 导出。 */
internal class AccessibilityVisionApiHandler(
    private val accessibilityRuntime: AccessibilityRuntime,
) : VisionApiHandler {
    override val providerName: String = "accessibility"
    override fun canDumpUi(): Boolean = accessibilityRuntime.state().enabled
    override fun canScreenshot(): Boolean = false

    override fun dumpUi(): DumpUiResponse {
        val xml = accessibilityRuntime.dumpUi() ?: error("Accessibility dump_ui returned empty xml")
        return DumpUiResponse(provider = providerName, xml = xml, length = xml.length)
    }

    override fun screenshot(): ScreenshotResponse = error("Accessibility provider does not support screenshot")
    override fun samplePixel(request: SamplePixelRequest): PixelSampleResponse = error("Accessibility provider does not support sample_pixel")
    override fun sampleRegion(request: SampleRegionRequest): RegionSampleResponse = error("Accessibility provider does not support sample_region")
    override fun findColor(request: FindColorRequest): FindColorResponse = error("Accessibility provider does not support find_color")
    override fun streamStart(request: StreamStartRequest): StreamSessionResponse = error("Accessibility provider does not support stream_start")
    override fun streamStatus(): StreamSessionResponse = error("Accessibility provider does not support stream_status")
    override fun streamStop(): StreamSessionResponse = error("Accessibility provider does not support stream_stop")
    override fun streamRecent(request: StreamRecentRequest): StreamRecentResponse = error("Accessibility provider does not support stream_recent")
}
