package com.dazecake.autodroidx.api.system.handler

import com.dazecake.autodroidx.api.system.SystemApiHandler
import com.dazecake.autodroidx.api.system.mapper.requireFocusedComponentPayload
import com.dazecake.autodroidx.api.system.mapper.unsupportedSystemHandler
import com.dazecake.autodroidx.api.system.request.BenchmarkColorReactionSnapshotRequest
import com.dazecake.autodroidx.api.system.request.PrepareBenchmarkColorReactionRequest
import com.dazecake.autodroidx.api.system.response.BenchmarkColorReactionSnapshotResponse
import com.dazecake.autodroidx.api.system.response.FocusedComponentPayload
import com.dazecake.autodroidx.api.system.response.HealthPayload
import com.dazecake.autodroidx.api.system.response.PrepareBenchmarkColorReactionResponse
import com.dazecake.autodroidx.runtime.accessibility.AccessibilityRuntime

/** 无障碍 provider，优先提供更贴近语义层的前台页面识别能力。 */
internal class AccessibilitySystemApiHandler(
    private val accessibilityRuntime: AccessibilityRuntime,
) : SystemApiHandler {
    override val providerName: String = "accessibility"
    override fun canHealth(): Boolean = false
    override fun canCurrentActivity(): Boolean = accessibilityRuntime.state().enabled
    override fun canForegroundApp(): Boolean = accessibilityRuntime.state().enabled
    override fun canPrepareBenchmarkColorReaction(): Boolean = false
    override fun canBenchmarkColorReactionSnapshot(): Boolean = false
    override fun health(port: Int): HealthPayload = unsupportedSystemHandler()
    override fun currentActivity(): FocusedComponentPayload = accessibilityRuntime.currentActivity().requireFocusedComponentPayload(providerName)
    override fun foregroundApp(): FocusedComponentPayload = accessibilityRuntime.currentActivity().requireFocusedComponentPayload(providerName)
    override fun prepareBenchmarkColorReaction(request: PrepareBenchmarkColorReactionRequest): PrepareBenchmarkColorReactionResponse = unsupportedSystemHandler()
    override fun benchmarkColorReactionSnapshot(request: BenchmarkColorReactionSnapshotRequest): BenchmarkColorReactionSnapshotResponse? = unsupportedSystemHandler()
}
