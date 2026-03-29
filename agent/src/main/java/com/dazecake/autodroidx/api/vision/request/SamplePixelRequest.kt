package com.dazecake.autodroidx.api.vision.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 像素采样请求。
 *
 * @property x 目标像素横坐标。
 * @property y 目标像素纵坐标。
 */
@Serializable
data class SamplePixelRequest(
    @SerialName("x")
    val x: Int,
    @SerialName("y")
    val y: Int,
)
