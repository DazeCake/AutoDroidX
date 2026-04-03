package com.dazecake.autodroidx.api.system

import com.dazecake.autodroidx.api.core.ApiMetadata
import com.dazecake.autodroidx.api.core.ApiRegistry
import com.dazecake.autodroidx.api.core.ApiRegistryWriter
import com.dazecake.autodroidx.api.core.NoopApiRegistry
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
    private val accessibilityRuntime: AccessibilityRuntime,
    private val rootRuntime: RootRuntime,
    focusedComponentRuntime: ShellFocusedComponentRuntime,
    frameCoordinator: VisionFrameCoordinator,
    scriptManager: ScriptManager,
    pluginManager: PluginManager,
    metadata: RuntimeMetadata,
    private val apiRegistry: ApiRegistry = NoopApiRegistry,
    pidProvider: () -> Int = { Process.myPid() },
    elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() },
    epochTimeProvider: () -> Long = { System.currentTimeMillis() },
) : AbstractSystemApi(
    metadata = ApiMetadata(
        id = "system",
        version = "1.0.0",
        command = "system",
        name = "System API",
        description = "设备健康、前台应用识别和系统态 benchmark 控制等正式 API。",
    )
) {
    override fun registerCommands(registry: ApiRegistryWriter) {
        command(registry, "health", "查询 agent 健康状态")
        command(registry, "currentActivity", "查询当前聚焦 Activity")
        command(registry, "foregroundApp", "查询当前前台应用")
        command(registry, "prepareBenchmarkColorReaction", "初始化颜色反应 benchmark")
        command(registry, "benchmarkColorReactionSnapshot", "查询颜色反应 benchmark 快照")
    }

    private val shellHandler = ShellSystemApiHandler(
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

    private fun fallback(): SystemApiFallback =
        SystemApiFallback(
            SystemApiRouter(
                SystemApiRegistry(
                    handlers = buildList {
                        addAll(apiRegistry.systemHandlers())
                        add(AccessibilitySystemApiHandler(accessibilityRuntime))
                        add(RootSystemApiHandler(rootRuntime))
                        add(shellHandler)
                    }
                )
            )
        )

    override fun health(port: Int): HealthPayload = fallback().health(port)
    override fun currentActivity(): FocusedComponentPayload = fallback().currentActivity()
    override fun foregroundApp(): FocusedComponentPayload = fallback().foregroundApp()
    override fun prepareBenchmarkColorReaction(request: PrepareBenchmarkColorReactionRequest): PrepareBenchmarkColorReactionResponse =
        fallback().prepareBenchmarkColorReaction(request)
    override fun benchmarkColorReactionSnapshot(request: BenchmarkColorReactionSnapshotRequest): BenchmarkColorReactionSnapshotResponse? =
        fallback().benchmarkColorReactionSnapshot(request)
}
