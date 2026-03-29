package com.dazecake.autodroidx.api.operation.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 滑动请求。
 *
 * @property x 起点横坐标。
 * @property y 起点纵坐标。
 * @property x2 终点横坐标。
 * @property y2 终点纵坐标。
 * @property durationMs 滑动时长，单位毫秒；为空时由底层实现决定。
 */
@Serializable
data class InputSwipeRequest(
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
)
