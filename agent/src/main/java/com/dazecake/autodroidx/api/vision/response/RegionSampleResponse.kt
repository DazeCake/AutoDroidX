package com.dazecake.autodroidx.api.vision.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 区域采样响应。
 *
 * @property provider 生成该响应的 provider 名称。
 * @property frameSourceType 具体帧源类型。
 * @property remotePath 远端截图路径。
 * @property format 图像格式或像素布局。
 * @property bytes 图像字节数。
 * @property x 实际区域左上角横坐标。
 * @property y 实际区域左上角纵坐标。
 * @property x2 实际区域右下角横坐标。
 * @property y2 实际区域右下角纵坐标。
 * @property width 实际区域宽度。
 * @property height 实际区域高度。
 * @property sampleCount 实际采样点数量。
 * @property red 平均红色通道值。
 * @property green 平均绿色通道值。
 * @property blue 平均蓝色通道值。
 * @property hex 平均颜色的十六进制表示。
 */
@Serializable
data class RegionSampleResponse(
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
    @SerialName("x2")
    val x2: Int,
    @SerialName("y2")
    val y2: Int,
    @SerialName("width")
    val width: Int,
    @SerialName("height")
    val height: Int,
    @SerialName("sampleCount")
    val sampleCount: Int,
    @SerialName("red")
    val red: Int,
    @SerialName("green")
    val green: Int,
    @SerialName("blue")
    val blue: Int,
    @SerialName("hex")
    val hex: String,
) : ApiPayload
