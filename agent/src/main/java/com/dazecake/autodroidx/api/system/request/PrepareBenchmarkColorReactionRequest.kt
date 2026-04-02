package com.dazecake.autodroidx.api.system.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 初始化 benchmark 反应测试运行配置。
 *
 * @property rounds 本次运行轮数。
 * @property targetHex 目标颜色。
 */
@Serializable
data class PrepareBenchmarkColorReactionRequest(
    @SerialName("rounds")
    val rounds: Int,
    @SerialName("targetHex")
    val targetHex: String,
)
