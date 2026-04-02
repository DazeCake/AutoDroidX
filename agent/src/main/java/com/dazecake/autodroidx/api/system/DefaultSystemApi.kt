package com.dazecake.autodroidx.api.system

import com.dazecake.autodroidx.api.system.handler.AccessibilitySystemApiHandler
import com.dazecake.autodroidx.api.system.handler.RootSystemApiHandler
import com.dazecake.autodroidx.api.system.handler.ShellSystemApiHandler
import com.dazecake.autodroidx.api.system.request.BenchmarkColorReactionSnapshotRequest
import com.dazecake.autodroidx.api.system.request.PrepareBenchmarkColorReactionRequest
import com.dazecake.autodroidx.api.system.response.BenchmarkColorReactionSnapshotResponse
import com.dazecake.autodroidx.api.system.response.FocusedComponentPayload
import com.dazecake.autodroidx.api.system.response.HealthPayload
import com.dazecake.autodroidx.api.system.response.PrepareBenchmarkColorReactionResponse
import android.os.Process
import android.os.SystemClock
import com.dazecake.autodroidx.plugin.NoopPluginExtensionRegistry
import com.dazecake.autodroidx.plugin.PluginExtensionRegistry
import com.dazecake.autodroidx.runtime.RuntimeMetadata
import com.dazecake.autodroidx.runtime.accessibility.AccessibilityRuntime
import com.dazecake.autodroidx.runtime.root.RootRuntime
import com.dazecake.autodroidx.runtime.shell.ShellFocusedComponentRuntime
import com.dazecake.autodroidx.runtime.vision.VisionFrameCoordinator
import com.dazecake.autodroidx.session.PluginManager
import com.dazecake.autodroidx.session.ScriptManager

/**
 * [SystemApi] 默认实现。
 *
 * 当前策略是：
 * - `health` 统一由 shell 视角汇总，因为它最适合做跨 runtime 的总装配
 * - `current_activity` / `foreground_app` 优先尝试无障碍，其次退回 shell
 */
class DefaultSystemApi(
    accessibilityRuntime: AccessibilityRuntime,
    rootRuntime: RootRuntime,
    focusedComponentRuntime: ShellFocusedComponentRuntime,
    frameCoordinator: VisionFrameCoordinator,
    scriptManager: ScriptManager,
    pluginManager: PluginManager,
    metadata: RuntimeMetadata,
    pluginExtensionRegistry: PluginExtensionRegistry = NoopPluginExtensionRegistry,
    pidProvider: () -> Int = { Process.myPid() },
    elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() },
    epochTimeProvider: () -> Long = { System.currentTimeMillis() },
) : SystemApi {
    private val registry = SystemApiRegistry(
        handlers = buildList {
            addAll(pluginExtensionRegistry.systemHandlers())
            add(AccessibilitySystemApiHandler(accessibilityRuntime))
            add(RootSystemApiHandler(rootRuntime))
            add(
                ShellSystemApiHandler(
                    focusedComponentRuntime = focusedComponentRuntime,
                    accessibilityRuntime = accessibilityRuntime,
                    rootRuntime = rootRuntime,
                    frameCoordinator = frameCoordinator,
                    scriptManager = scriptManager,
                    pluginManager = pluginManager,
                    metadata = metadata,
                    pidProvider = pidProvider,
                    elapsedRealtimeProvider = elapsedRealtimeProvider,
                    epochTimeProvider = epochTimeProvider,
                )
            )
        }
    )
    private val router = SystemApiRouter(registry)
    private val fallback = SystemApiFallback(router)

    override fun health(port: Int): HealthPayload = fallback.health(port)
    override fun currentActivity(): FocusedComponentPayload = fallback.currentActivity()
    override fun foregroundApp(): FocusedComponentPayload = fallback.foregroundApp()
    override fun prepareBenchmarkColorReaction(request: PrepareBenchmarkColorReactionRequest): PrepareBenchmarkColorReactionResponse =
        fallback.prepareBenchmarkColorReaction(request)
    override fun benchmarkColorReactionSnapshot(request: BenchmarkColorReactionSnapshotRequest): BenchmarkColorReactionSnapshotResponse? =
        fallback.benchmarkColorReactionSnapshot(request)
}
