package com.dazecake.autodroidx.api.system.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 查询 benchmark 反应测试状态快照。
 *
 * @property runToken 运行标识。
 */
@Serializable
data class BenchmarkColorReactionSnapshotRequest(
    @SerialName("runToken")
    val runToken: Long,
)
