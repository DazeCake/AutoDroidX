package com.dazecake.autodroidx.api.operation.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 文本输入响应。
 *
 * @property accepted 是否接受并执行了该操作。
 * @property provider 实际执行该能力的 provider 名称。
 * @property text 已提交给底层的文本内容。
 * @property detail 底层实现返回的附加细节。
 */
@Serializable
data class InputTextResponse(
    @SerialName("accepted")
    val accepted: Boolean = true,
    @SerialName("provider")
    val provider: String,
    @SerialName("text")
    val text: String,
    @SerialName("detail")
    val detail: String? = null,
) : ApiPayload
