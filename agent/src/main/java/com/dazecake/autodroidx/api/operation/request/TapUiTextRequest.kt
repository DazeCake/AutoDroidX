package com.dazecake.autodroidx.api.operation.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 通过文本点击 UI 节点的请求。
 *
 * @property text 要匹配的节点文本。
 * @property index 当存在多个同名节点时，要点击的匹配序号，从 0 开始。
 */
@Serializable
data class TapUiTextRequest(
    @SerialName("text")
    val text: String,
    @SerialName("index")
    val index: Int = 0,
)
