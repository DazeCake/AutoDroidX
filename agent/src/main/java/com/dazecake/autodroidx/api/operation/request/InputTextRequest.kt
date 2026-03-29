package com.dazecake.autodroidx.api.operation.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 文本输入请求。
 *
 * @property text 要输入的文本内容。
 */
@Serializable
data class InputTextRequest(
    @SerialName("text")
    val text: String,
)
