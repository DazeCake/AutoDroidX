package com.dazecake.autodroidx.api.system

import com.dazecake.autodroidx.api.system.request.BenchmarkColorReactionSnapshotRequest
import com.dazecake.autodroidx.api.system.request.PrepareBenchmarkColorReactionRequest
import com.dazecake.autodroidx.api.system.response.BenchmarkColorReactionSnapshotResponse
import com.dazecake.autodroidx.api.system.response.FocusedComponentPayload
import com.dazecake.autodroidx.api.system.response.HealthPayload
import com.dazecake.autodroidx.api.system.response.PrepareBenchmarkColorReactionResponse

/** 系统 API 的轻量门面，当前主要承担语义分层作用。 */
internal class SystemApiFallback(
    private val router: SystemApiRouter,
) {
    fun health(port: Int): HealthPayload = router.health(port)
    fun currentActivity(): FocusedComponentPayload = router.currentActivity()
    fun foregroundApp(): FocusedComponentPayload = router.foregroundApp()
    fun prepareBenchmarkColorReaction(request: PrepareBenchmarkColorReactionRequest): PrepareBenchmarkColorReactionResponse =
        router.prepareBenchmarkColorReaction(request)
    fun benchmarkColorReactionSnapshot(request: BenchmarkColorReactionSnapshotRequest): BenchmarkColorReactionSnapshotResponse? =
        router.benchmarkColorReactionSnapshot(request)
}
