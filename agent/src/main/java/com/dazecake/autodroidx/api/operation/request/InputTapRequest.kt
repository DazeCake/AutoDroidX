package com.dazecake.autodroidx.api.operation.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 点按请求。
 *
 * @property x 点按目标的屏幕横坐标。
 * @property y 点按目标的屏幕纵坐标。
 */
@Serializable
data class InputTapRequest(
    @SerialName("x")
    val x: Int,
    @SerialName("y")
    val y: Int,
    @SerialName("provider")
    val provider: String? = null,
)
