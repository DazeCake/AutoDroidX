package com.dazecake.autodroidx.api.operation.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 滑动响应。
 *
 * @property accepted 是否接受并执行了该操作。
 * @property provider 实际执行该能力的 provider 名称。
 * @property x 起点横坐标。
 * @property y 起点纵坐标。
 * @property x2 终点横坐标。
 * @property y2 终点纵坐标。
 * @property durationMs 实际使用的滑动时长。
 * @property detail 底层实现返回的附加细节。
 */
@Serializable
data class InputSwipeResponse(
    @SerialName("accepted")
    val accepted: Boolean = true,
    @SerialName("provider")
    val provider: String,
    @SerialName("x")
    val x: Int,
    @SerialName("y")
    val y: Int,
    @SerialName("x2")
    val x2: Int,
    @SerialName("y2")
    val y2: Int,
    @SerialName("durationMs")
    val durationMs: Int? = null,
    @SerialName("detail")
    val detail: String? = null,
) : ApiPayload
