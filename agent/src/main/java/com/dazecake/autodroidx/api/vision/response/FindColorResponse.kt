package com.dazecake.autodroidx.api.vision.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 颜色查找响应。
 *
 * @property provider 生成该响应的 provider 名称。
 * @property frameSourceType 具体帧源类型。
 * @property remotePath 远端截图路径。
 * @property format 图像格式或像素布局。
 * @property bytes 图像字节数。
 * @property targetHex 目标颜色。
 * @property tolerance 使用的颜色容差。
 * @property matched 是否成功找到匹配颜色。
 * @property x 命中像素横坐标。
 * @property y 命中像素纵坐标。
 * @property red 命中像素红色通道值。
 * @property green 命中像素绿色通道值。
 * @property blue 命中像素蓝色通道值。
 * @property hex 命中颜色的十六进制表示。
 */
@Serializable
data class FindColorResponse(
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
    @SerialName("targetHex")
    val targetHex: String,
    @SerialName("tolerance")
    val tolerance: Int,
    @SerialName("matched")
    val matched: Boolean,
    @SerialName("x")
    val x: Int? = null,
    @SerialName("y")
    val y: Int? = null,
    @SerialName("red")
    val red: Int? = null,
    @SerialName("green")
    val green: Int? = null,
    @SerialName("blue")
    val blue: Int? = null,
    @SerialName("hex")
    val hex: String? = null,
) : ApiPayload
