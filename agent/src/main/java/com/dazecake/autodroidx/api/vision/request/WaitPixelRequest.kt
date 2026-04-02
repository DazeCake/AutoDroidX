package com.dazecake.autodroidx.api.vision.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 原子等待单点像素变为目标颜色的请求。
 *
 * @property targetHex 目标颜色，十六进制格式。
 * @property tolerance 颜色容差。
 * @property x 目标像素横坐标。
 * @property y 目标像素纵坐标。
 * @property timeoutMs 最长等待时长。
 * @property pollMs 非 ROI 策略下的轮询间隔。
 * @property strategy 等待策略，支持 `auto`、`roi`、`full_frame`。
 */
@Serializable
data class WaitPixelRequest(
    @SerialName("targetHex")
    val targetHex: String,
    @SerialName("tolerance")
    val tolerance: Int = 18,
    @SerialName("x")
    val x: Int,
    @SerialName("y")
    val y: Int,
    @SerialName("timeoutMs")
    val timeoutMs: Long = 5_000L,
    @SerialName("pollMs")
    val pollMs: Long = 4L,
    @SerialName("strategy")
    val strategy: String? = null,
)
