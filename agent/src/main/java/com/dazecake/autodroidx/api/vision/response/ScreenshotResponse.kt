package com.dazecake.autodroidx.api.vision.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 单帧截图元数据响应。
 *
 * @property provider 生成该响应的 provider 名称。
 * @property frameSourceType 具体帧源类型。
 * @property remotePath 远端截图路径。
 * @property format 图像格式或像素布局。
 * @property bytes 图像字节数。
 */
@Serializable
data class ScreenshotResponse(
    @SerialName("provider")
    val provider: String,
    @SerialName("frameSourceType")
    val frameSourceType: String,
    @SerialName("remotePath")
    val remotePath: String? = null,
    @SerialName("format")
    val format: String,
    @SerialName("bytes")
    val bytes: Int,
) : ApiPayload
