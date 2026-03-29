package com.dazecake.autodroidx.api.operation.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 点按响应。
 *
 * @property accepted 是否接受并执行了该操作。
 * @property provider 实际执行该能力的 provider 名称。
 * @property x 最终使用的横坐标。
 * @property y 最终使用的纵坐标。
 * @property detail 底层实现返回的附加细节。
 */
@Serializable
data class InputTapResponse(
    @SerialName("accepted")
    val accepted: Boolean = true,
    @SerialName("provider")
    val provider: String,
    @SerialName("x")
    val x: Int,
    @SerialName("y")
    val y: Int,
    @SerialName("detail")
    val detail: String? = null,
) : ApiPayload
