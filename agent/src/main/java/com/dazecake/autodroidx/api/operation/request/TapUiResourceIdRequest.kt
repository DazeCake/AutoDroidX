package com.dazecake.autodroidx.api.operation.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 通过资源 id 点击 UI 节点的请求。
 *
 * @property resourceId 要匹配的节点资源 id。
 * @property index 当存在多个同资源 id 节点时，要点击的匹配序号，从 0 开始。
 */
@Serializable
data class TapUiResourceIdRequest(
    @SerialName("resourceId")
    val resourceId: String,
    @SerialName("index")
    val index: Int = 0,
)
