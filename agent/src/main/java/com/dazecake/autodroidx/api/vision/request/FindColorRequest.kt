package com.dazecake.autodroidx.api.vision.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 颜色查找请求。
 *
 * @property targetHex 目标颜色，十六进制格式。
 * @property tolerance 颜色容差。
 * @property x 限定搜索区域左上角横坐标。
 * @property y 限定搜索区域左上角纵坐标。
 * @property x2 限定搜索区域右下角横坐标。
 * @property y2 限定搜索区域右下角纵坐标。
 */
@Serializable
data class FindColorRequest(
    @SerialName("targetHex")
    val targetHex: String,
    @SerialName("tolerance")
    val tolerance: Int = 18,
    @SerialName("x")
    val x: Int? = null,
    @SerialName("y")
    val y: Int? = null,
    @SerialName("x2")
    val x2: Int? = null,
    @SerialName("y2")
    val y2: Int? = null,
)
