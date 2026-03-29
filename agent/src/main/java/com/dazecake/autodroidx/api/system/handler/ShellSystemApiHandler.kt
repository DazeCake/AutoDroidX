package com.dazecake.autodroidx.api.system.handler

import com.dazecake.autodroidx.api.system.SystemApiHandler
import com.dazecake.autodroidx.api.system.mapper.toFocusedComponentPayload
import com.dazecake.autodroidx.api.system.response.FocusedComponentPayload
import com.dazecake.autodroidx.api.system.response.HealthPayload
import com.dazecake.autodroidx.api.system.response.RuntimeProviderPayload
import com.dazecake.autodroidx.runtime.RuntimeMetadata
import com.dazecake.autodroidx.runtime.accessibility.AccessibilityRuntime
import com.dazecake.autodroidx.runtime.root.RootRuntime
import com.dazecake.autodroidx.runtime.shell.ShellFocusedComponentRuntime
import com.dazecake.autodroidx.runtime.vision.VisionFrameCoordinator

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
    private val metadata: RuntimeMetadata,
    private val pidProvider: () -> Int,
    private val elapsedRealtimeProvider: () -> Long,
    private val epochTimeProvider: () -> Long,
) : SystemApiHandler {
    override val providerName: String = "shell"
    override fun canHealth(): Boolean = true
    override fun canCurrentActivity(): Boolean = true
    override fun canForegroundApp(): Boolean = true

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
            },
        )
    }

    override fun currentActivity(): FocusedComponentPayload = focusedComponentRuntime.detectFocusedComponent().toFocusedComponentPayload(providerName)
    override fun foregroundApp(): FocusedComponentPayload = focusedComponentRuntime.detectFocusedComponent().toFocusedComponentPayload(providerName)
}
