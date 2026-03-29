package com.dazecake.autodroidx.api.vision.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * UI 结构导出响应。
 *
 * @property provider 生成该响应的 provider 名称。
 * @property xml 导出的 UI XML 内容。
 * @property length XML 字符串长度。
 */
@Serializable
data class DumpUiResponse(
    @SerialName("provider")
    val provider: String,
    @SerialName("xml")
    val xml: String,
    @SerialName("length")
    val length: Int,
) : ApiPayload
