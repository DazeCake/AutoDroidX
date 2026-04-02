package com.dazecake.autodroidx.api.system

import com.dazecake.autodroidx.api.system.request.BenchmarkColorReactionSnapshotRequest
import com.dazecake.autodroidx.api.system.request.PrepareBenchmarkColorReactionRequest
import com.dazecake.autodroidx.api.system.response.BenchmarkColorReactionSnapshotResponse
import com.dazecake.autodroidx.api.system.response.FocusedComponentPayload
import com.dazecake.autodroidx.api.system.response.HealthPayload
import com.dazecake.autodroidx.api.system.response.PrepareBenchmarkColorReactionResponse

/** 系统类 provider 的统一契约。 */
interface SystemApiHandler {
    val providerName: String
    fun canHealth(): Boolean = false
    fun canCurrentActivity(): Boolean = false
    fun canForegroundApp(): Boolean = false
    fun canPrepareBenchmarkColorReaction(): Boolean = false
    fun canBenchmarkColorReactionSnapshot(): Boolean = false
    fun health(port: Int): HealthPayload
    fun currentActivity(): FocusedComponentPayload
    fun foregroundApp(): FocusedComponentPayload
    fun prepareBenchmarkColorReaction(request: PrepareBenchmarkColorReactionRequest): PrepareBenchmarkColorReactionResponse
    fun benchmarkColorReactionSnapshot(request: BenchmarkColorReactionSnapshotRequest): BenchmarkColorReactionSnapshotResponse?
}
