package com.dazecake.autodroidx.api.vision.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 缓冲帧元数据响应。
 *
 * @property sequence 帧序号。
 * @property capturedAtEpochMs 捕获时间戳。
 * @property provider 生成该帧的 provider 名称。
 * @property frameSourceType 具体帧源类型。
 * @property format 图像格式或像素布局。
 * @property bytes 图像字节数。
 * @property hasBitmap 当前帧是否仍携带 Bitmap。
 * @property remotePath 远端截图路径。
 */
@Serializable
data class StreamFrameMetadataResponse(
    @SerialName("sequence")
    val sequence: Long,
    @SerialName("capturedAtEpochMs")
    val capturedAtEpochMs: Long,
    @SerialName("provider")
    val provider: String,
    @SerialName("frameSourceType")
    val frameSourceType: String,
    @SerialName("format")
    val format: String,
    @SerialName("bytes")
    val bytes: Int,
    @SerialName("hasBitmap")
    val hasBitmap: Boolean,
    @SerialName("remotePath")
    val remotePath: String? = null,
) : ApiPayload
