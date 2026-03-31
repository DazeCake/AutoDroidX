package com.dazecake.autodroidx.runner.benchmark.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 找色点击基准测试请求。
 *
 * @property rounds 要执行的总轮数。
 * @property streamIntervalMs 帧流间隔，单位毫秒。
 * @property timeoutPerRoundMs 单轮等待超时，单位毫秒。
 * @property targetHex 目标色块颜色。
 * @property tolerance 找色容差。
 * @property observationMode 观察模式，支持 `auto`、`atomic`、`surface_mirror_atomic`、`native_snapshot`。
 * @property atomicWaitStrategy atomic 单点等待策略，支持 `auto`、`roi`、`full_frame`。
 * @property tapProvider 点击派发 provider，可选。
 */
@Serializable
data class BenchmarkColorReactionRequest(
    @SerialName("rounds")
    val rounds: Int = 5,
    @SerialName("streamIntervalMs")
    val streamIntervalMs: Int = 80,
    @SerialName("timeoutPerRoundMs")
    val timeoutPerRoundMs: Long = 8_000L,
    @SerialName("targetHex")
    val targetHex: String = "#FF4DDB",
    @SerialName("tolerance")
    val tolerance: Int = 12,
    @SerialName("observationMode")
    val observationMode: String = "auto",
    @SerialName("atomicWaitStrategy")
    val atomicWaitStrategy: String = "auto",
    @SerialName("tapProvider")
    val tapProvider: String? = null,
)
