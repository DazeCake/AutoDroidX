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
 * 视觉 API 路由器。
 *
 * 它负责把每条视觉命令送到当前最合适的 provider，并在失败时自动继续回退。
 * 这样调用方只面向视觉能力本身，不需要感知 provider 细节。
 */
internal class VisionApiRouter(
    private val registry: VisionApiRegistry,
) {
    fun dumpUi(): DumpUiResponse = route("dump_ui", { it.canDumpUi() }) { it.dumpUi() }
    fun screenshot(): ScreenshotResponse = route("screenshot", { it.canScreenshot() }) { it.screenshot() }
    fun samplePixel(request: SamplePixelRequest): PixelSampleResponse =
        route("sample_pixel", { it.canSamplePixel() }) { it.samplePixel(request) }

    fun sampleRegion(request: SampleRegionRequest): RegionSampleResponse =
        route("sample_region", { it.canSampleRegion() }) { it.sampleRegion(request) }

    fun findColor(request: FindColorRequest): FindColorResponse =
        route("find_color", { it.canFindColor() }) { it.findColor(request) }

    fun waitPixel(request: WaitPixelRequest): WaitPixelResponse =
        route("wait_pixel", { it.canWaitPixel() }) { it.waitPixel(request) }

    fun streamStart(request: StreamStartRequest): StreamSessionResponse =
        route("stream_start", { it.canStreamStart() }) { it.streamStart(request) }

    fun streamStatus(): StreamSessionResponse =
        route("stream_status", { it.canStreamStatus() }) { it.streamStatus() }

    fun streamStop(): StreamSessionResponse =
        route("stream_stop", { it.canStreamStop() }) { it.streamStop() }

    fun streamRecent(request: StreamRecentRequest): StreamRecentResponse =
        route("stream_recent", { it.canStreamRecent() }) { it.streamRecent(request) }

    private fun <T> route(
        command: String,
        predicate: (VisionApiHandler) -> Boolean,
        block: (VisionApiHandler) -> T,
    ): T {
        var lastError: Throwable? = null
        var matchedHandler = false
        for (handler in registry.handlers) {
            val supported = runCatching { predicate(handler) }.getOrElse { error ->
                lastError = error
                false
            }
            if (!supported) {
                continue
            }
            matchedHandler = true
            val result = runCatching { block(handler) }
            if (result.isSuccess) {
                return result.getOrThrow()
            }
            lastError = result.exceptionOrNull()
        }
        check(matchedHandler) { "No vision provider available for $command" }
        throw (lastError ?: error("No vision provider available for $command"))
    }
}
