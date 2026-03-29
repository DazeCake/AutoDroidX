package com.dazecake.autodroidx.api.vision.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 像素采样响应。
 *
 * @property provider 生成该响应的 provider 名称。
 * @property frameSourceType 具体帧源类型。
 * @property remotePath 远端截图路径。
 * @property format 图像格式或像素布局。
 * @property bytes 图像字节数。
 * @property x 实际采样横坐标。
 * @property y 实际采样纵坐标。
 * @property red 红色通道值。
 * @property green 绿色通道值。
 * @property blue 蓝色通道值。
 * @property hex 采样颜色的十六进制表示。
 */
@Serializable
data class PixelSampleResponse(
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
    @SerialName("x")
    val x: Int,
    @SerialName("y")
    val y: Int,
    @SerialName("red")
    val red: Int,
    @SerialName("green")
    val green: Int,
    @SerialName("blue")
    val blue: Int,
    @SerialName("hex")
    val hex: String,
) : ApiPayload
