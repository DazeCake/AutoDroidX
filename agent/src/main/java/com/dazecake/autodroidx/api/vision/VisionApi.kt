package com.dazecake.autodroidx.api.vision

import com.dazecake.autodroidx.api.core.Api
import com.dazecake.autodroidx.api.core.ApiMetadata
import com.dazecake.autodroidx.api.core.BaseApi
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
 * 视觉能力 API。
 *
 * 该接口统一暴露：
 * - UI 结构导出
 * - 单帧截图
 * - 像素/区域采样
 * - 颜色查找
 * - 连续帧流会话
 *
 * 设计要求：
 * - API 层只定义能力，不把具体帧源实现泄漏给调用者。
 * - API 层入参使用明确的请求对象，协议层 JSON 只在边界完成解析。
 * - 分析优先消费 agent 端内存帧，避免让 server 承担图像处理职责。
 * - 当高性能流不可用时，允许自动回退到稳定的单帧模式。
 */
interface VisionApi : Api {
    /** 导出当前 UI 结构快照，优先使用无障碍，必要时回退到 shell dump。 */
    fun dumpUi(): DumpUiResponse

    /** 获取单帧截图元数据。 */
    fun screenshot(): ScreenshotResponse

    /** 对单点像素取样。 */
    fun samplePixel(request: SamplePixelRequest): PixelSampleResponse

    /** 对矩形区域做采样。 */
    fun sampleRegion(request: SampleRegionRequest): RegionSampleResponse

    /** 在指定区域内查找目标颜色。 */
    fun findColor(request: FindColorRequest): FindColorResponse

    /** 原子等待单点像素命中目标颜色。 */
    fun waitPixel(request: WaitPixelRequest): WaitPixelResponse

    /** 启动持续帧流会话，可选 `intervalMs`。 */
    fun streamStart(request: StreamStartRequest): StreamSessionResponse

    /** 查询当前持续帧流会话状态。 */
    fun streamStatus(): StreamSessionResponse

    /** 停止持续帧流会话。 */
    fun streamStop(): StreamSessionResponse

    /** 读取最近缓冲的帧元数据，可选 `limit`。 */
    fun streamRecent(request: StreamRecentRequest): StreamRecentResponse
}

abstract class AbstractVisionApi(
    metadata: ApiMetadata,
) : BaseApi(metadata), VisionApi
