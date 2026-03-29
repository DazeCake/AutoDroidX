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
import com.dazecake.autodroidx.runtime.shell.ShellUiRuntime

/** shell 视觉 provider 当前只承接 `dump_ui` 回退链。 */
internal class ShellDumpUiVisionApiHandler(
    private val shellUiRuntime: ShellUiRuntime,
) : VisionApiHandler {
    override val providerName: String = "shell"
    override fun canDumpUi(): Boolean = true

    override fun dumpUi(): DumpUiResponse {
        val xml = shellUiRuntime.dumpUiXml()
        return DumpUiResponse(provider = providerName, xml = xml, length = xml.length)
    }

    override fun screenshot(): ScreenshotResponse = error("Shell dump_ui provider does not support screenshot")
    override fun samplePixel(request: SamplePixelRequest): PixelSampleResponse = error("Shell dump_ui provider does not support sample_pixel")
    override fun sampleRegion(request: SampleRegionRequest): RegionSampleResponse = error("Shell dump_ui provider does not support sample_region")
    override fun findColor(request: FindColorRequest): FindColorResponse = error("Shell dump_ui provider does not support find_color")
    override fun streamStart(request: StreamStartRequest): StreamSessionResponse = error("Shell dump_ui provider does not support stream_start")
    override fun streamStatus(): StreamSessionResponse = error("Shell dump_ui provider does not support stream_status")
    override fun streamStop(): StreamSessionResponse = error("Shell dump_ui provider does not support stream_stop")
    override fun streamRecent(request: StreamRecentRequest): StreamRecentResponse = error("Shell dump_ui provider does not support stream_recent")
}
