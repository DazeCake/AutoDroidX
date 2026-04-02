package com.dazecake.autodroidx.api.system.handler

import com.dazecake.autodroidx.api.system.SystemApiHandler
import com.dazecake.autodroidx.api.system.mapper.toFocusedComponentPayload
import com.dazecake.autodroidx.api.system.request.BenchmarkColorReactionSnapshotRequest
import com.dazecake.autodroidx.api.system.request.PrepareBenchmarkColorReactionRequest
import com.dazecake.autodroidx.api.system.response.BenchmarkColorReactionSnapshotResponse
import com.dazecake.autodroidx.api.system.response.FocusedComponentPayload
import com.dazecake.autodroidx.api.system.response.HealthPayload
import com.dazecake.autodroidx.api.system.response.PrepareBenchmarkColorReactionResponse
import com.dazecake.autodroidx.api.system.response.RuntimeProviderPayload
import com.dazecake.autodroidx.runtime.RuntimeMetadata
import com.dazecake.autodroidx.runtime.accessibility.AccessibilityRuntime
import com.dazecake.autodroidx.runtime.benchmark.InternalBenchmarkReactionStore
import com.dazecake.autodroidx.runtime.root.RootRuntime
import com.dazecake.autodroidx.runtime.shell.ShellFocusedComponentRuntime
import com.dazecake.autodroidx.runtime.vision.VisionFrameCoordinator
import com.dazecake.autodroidx.session.PluginManager
import com.dazecake.autodroidx.session.ScriptManager

/**
 * shell provider。
 *
 * 该 provider 除了提供当前聚焦组件探测，还负责组装 `health` 的统一输出，
 * 将其它 runtime 的状态、视觉 provider 描述和静态元信息整合成单一响应。
 */
internal class ShellSystemApiHandler(
    private val focusedComponentRuntime: ShellFocusedComponentRuntime,
    private val accessibilityRuntime: AccessibilityRuntime,
    private val rootRuntime: RootRuntime,
    private val frameCoordinator: VisionFrameCoordinator,
    private val scriptManager: ScriptManager,
    private val pluginManager: PluginManager,
    private val metadata: RuntimeMetadata,
    private val pidProvider: () -> Int,
    private val elapsedRealtimeProvider: () -> Long,
    private val epochTimeProvider: () -> Long,
) : SystemApiHandler {
    override val providerName: String = "shell"
    override fun canHealth(): Boolean = true
    override fun canCurrentActivity(): Boolean = true
    override fun canForegroundApp(): Boolean = true
    override fun canPrepareBenchmarkColorReaction(): Boolean = true
    override fun canBenchmarkColorReactionSnapshot(): Boolean = true

    private val startedAtEpochMs = epochTimeProvider()
    private val startedAtElapsedMs = elapsedRealtimeProvider()

    override fun health(port: Int): HealthPayload {
        val accessibilityState = accessibilityRuntime.state()
        val rootState = rootRuntime.state()
        val snapshotDescriptors = frameCoordinator.snapshotDescriptors()
        val streamDescriptors = frameCoordinator.streamDescriptors()
        return HealthPayload(
            pid = pidProvider(),
            port = port,
            provider = providerName,
            startedAtEpochMs = startedAtEpochMs,
            uptimeMs = elapsedRealtimeProvider() - startedAtElapsedMs,
            applicationId = metadata.applicationId,
            versionName = metadata.versionName,
            versionCode = metadata.versionCode,
            sdkInt = metadata.sdkInt,
            primaryAbi = metadata.primaryAbi,
            capabilities = metadata.capabilities,
            runtimeProviders = buildList {
                add(RuntimeProviderPayload(accessibilityState.providerName, accessibilityState.enabled, accessibilityState.detail))
                add(RuntimeProviderPayload(rootState.providerName, rootState.enabled, rootState.detail))
                add(RuntimeProviderPayload(providerName, true, "fallback"))
                snapshotDescriptors.forEach { descriptor ->
                    add(RuntimeProviderPayload(descriptor.providerName, descriptor.enabled, "snapshot_mode:${descriptor.detail ?: ""}"))
                }
                streamDescriptors.forEach { descriptor ->
                    add(RuntimeProviderPayload(descriptor.providerName, descriptor.enabled, "stream_mode:${descriptor.detail ?: ""}"))
                }
                scriptManager.runtimeStates().forEach { state ->
                    add(RuntimeProviderPayload(state.name, state.enabled, state.detail))
                }
                pluginManager.runtimeStates().forEach { state ->
                    add(RuntimeProviderPayload(state.name, state.enabled, state.detail))
                }
            },
        )
    }

    override fun currentActivity(): FocusedComponentPayload = focusedComponentRuntime.detectFocusedComponent().toFocusedComponentPayload(providerName)
    override fun foregroundApp(): FocusedComponentPayload = focusedComponentRuntime.detectFocusedComponent().toFocusedComponentPayload(providerName)

    override fun prepareBenchmarkColorReaction(request: PrepareBenchmarkColorReactionRequest): PrepareBenchmarkColorReactionResponse =
        PrepareBenchmarkColorReactionResponse(
            runToken = InternalBenchmarkReactionStore.prepareRun(
                applicationId = metadata.applicationId,
                rounds = request.rounds,
                targetHex = request.targetHex.uppercase(),
            ),
            applicationId = metadata.applicationId,
        )

    override fun benchmarkColorReactionSnapshot(request: BenchmarkColorReactionSnapshotRequest): BenchmarkColorReactionSnapshotResponse? =
        InternalBenchmarkReactionStore.snapshot(metadata.applicationId, request.runToken)
            ?.let { snapshot ->
                BenchmarkColorReactionSnapshotResponse(
                    runToken = snapshot.runToken,
                    rounds = snapshot.rounds,
                    completedRounds = snapshot.completedRounds,
                    cycleId = snapshot.cycleId,
                    state = snapshot.state,
                    activityReady = snapshot.activityReady,
                    blockCenterX = snapshot.blockCenterX,
                    blockCenterY = snapshot.blockCenterY,
                    armedAtMs = snapshot.armedAtMs,
                    targetVisible = snapshot.targetVisible,
                    targetVisibleCycleId = snapshot.targetVisibleCycleId,
                    targetHex = snapshot.targetHex,
                    targetVisibleAtMs = snapshot.targetVisibleAtMs,
                    targetClickedAtMs = snapshot.targetClickedAtMs,
                    currentUiFps = snapshot.currentUiFps,
                    averageUiFps = snapshot.averageUiFps,
                    maxUiFps = snapshot.maxUiFps,
                    frameSampleCount = snapshot.frameSampleCount,
                    targetVisibleUiFps = snapshot.targetVisibleUiFps,
                    lastCompletedCycleId = snapshot.lastCompletedCycleId,
                    lastCompletedArmedAtMs = snapshot.lastCompletedArmedAtMs,
                    lastCompletedVisibleAtMs = snapshot.lastCompletedVisibleAtMs,
                    lastCompletedClickedAtMs = snapshot.lastCompletedClickedAtMs,
                    lastCompletedVisibleUiFps = snapshot.lastCompletedVisibleUiFps,
                    lastCompletedClickedUiFps = snapshot.lastCompletedClickedUiFps,
                    lastLatencyMs = snapshot.lastLatencyMs,
                    activityDownCount = snapshot.activityDownCount,
                    activityUpCount = snapshot.activityUpCount,
                    blockDownCount = snapshot.blockDownCount,
                    blockUpCount = snapshot.blockUpCount,
                    blockClickCount = snapshot.blockClickCount,
                    acceptedClickCount = snapshot.acceptedClickCount,
                    rejectedClickCount = snapshot.rejectedClickCount,
                    lastTapAccepted = snapshot.lastTapAccepted,
                    lastTapReason = snapshot.lastTapReason,
                )
            }
}
