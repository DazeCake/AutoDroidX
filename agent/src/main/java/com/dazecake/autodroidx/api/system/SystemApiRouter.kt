package com.dazecake.autodroidx.api.system

import com.dazecake.autodroidx.api.system.request.BenchmarkColorReactionSnapshotRequest
import com.dazecake.autodroidx.api.system.request.PrepareBenchmarkColorReactionRequest
import com.dazecake.autodroidx.api.system.response.BenchmarkColorReactionSnapshotResponse
import com.dazecake.autodroidx.api.system.response.FocusedComponentPayload
import com.dazecake.autodroidx.api.system.response.HealthPayload
import com.dazecake.autodroidx.api.system.response.PrepareBenchmarkColorReactionResponse

/**
 * 系统 API 路由器。
 *
 * 与其它 API 一样，它按 provider 顺序尝试执行，直到得到一个成功结果，
 * 从而把“能力探测 + 自动回退”的逻辑收敛在 API 内部。
 */
internal class SystemApiRouter(
    private val registry: SystemApiRegistry,
) {
    fun health(port: Int): HealthPayload = route("health", { it.canHealth() }) { it.health(port) }
    fun currentActivity(): FocusedComponentPayload = route("current_activity", { it.canCurrentActivity() }) { it.currentActivity() }
    fun foregroundApp(): FocusedComponentPayload = route("foreground_app", { it.canForegroundApp() }) { it.foregroundApp() }
    fun prepareBenchmarkColorReaction(request: PrepareBenchmarkColorReactionRequest): PrepareBenchmarkColorReactionResponse =
        route("prepare_benchmark_color_reaction", { it.canPrepareBenchmarkColorReaction() }) { it.prepareBenchmarkColorReaction(request) }
    fun benchmarkColorReactionSnapshot(request: BenchmarkColorReactionSnapshotRequest): BenchmarkColorReactionSnapshotResponse? =
        route("benchmark_color_reaction_snapshot", { it.canBenchmarkColorReactionSnapshot() }) { it.benchmarkColorReactionSnapshot(request) }

    private fun <T> route(
        command: String,
        predicate: (SystemApiHandler) -> Boolean,
        block: (SystemApiHandler) -> T,
    ): T {
        var lastError: Throwable? = null
        var matchedHandler = false
        for (handler in registry.handlers) {
            val supported = runCatching { predicate(handler) }.getOrElse { error ->
                lastError = error
                false
            }
            if (!supported) {
                continue
            }
            matchedHandler = true
            val result = runCatching { block(handler) }
            if (result.isSuccess) {
                return result.getOrThrow()
            }
            lastError = result.exceptionOrNull()
        }
        check(matchedHandler) { "No system provider available for $command" }
        throw (lastError ?: error("No system provider available for $command"))
    }
}
