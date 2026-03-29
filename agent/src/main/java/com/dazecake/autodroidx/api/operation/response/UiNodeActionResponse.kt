package com.dazecake.autodroidx.api.operation.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * UI 节点动作响应。
 *
 * @property selectorType 使用的节点选择器类型，例如 `text` 或 `resource_id`。
 * @property selectorValue 选择器对应的匹配值。
 * @property matched 是否成功命中并执行了节点动作。
 * @property index 本次命中的匹配序号。
 * @property provider 实际执行该能力的 provider 名称。
 * @property x 命中节点中心点横坐标。
 * @property y 命中节点中心点纵坐标。
 * @property bounds 命中节点边界字符串。
 * @property text 命中节点文本。
 * @property resourceId 命中节点资源 id。
 */
@Serializable
data class UiNodeActionResponse(
    @SerialName("selectorType")
    val selectorType: String,
    @SerialName("selectorValue")
    val selectorValue: String,
    @SerialName("matched")
    val matched: Boolean,
    @SerialName("index")
    val index: Int,
    @SerialName("provider")
    val provider: String,
    @SerialName("x")
    val x: Int? = null,
    @SerialName("y")
    val y: Int? = null,
    @SerialName("bounds")
    val bounds: String? = null,
    @SerialName("text")
    val text: String? = null,
    @SerialName("resourceId")
    val resourceId: String? = null,
) : ApiPayload
