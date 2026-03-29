package com.dazecake.autodroidx.api.vision.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 区域采样请求。
 *
 * @property x 左上角横坐标。
 * @property y 左上角纵坐标。
 * @property x2 右下角横坐标。
 * @property y2 右下角纵坐标。
 */
@Serializable
data class SampleRegionRequest(
    @SerialName("x")
    val x: Int,
    @SerialName("y")
    val y: Int,
    @SerialName("x2")
    val x2: Int,
    @SerialName("y2")
    val y2: Int,
)
