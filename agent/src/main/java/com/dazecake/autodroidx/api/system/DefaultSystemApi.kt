package com.dazecake.autodroidx.api.system

import com.dazecake.autodroidx.api.system.handler.AccessibilitySystemApiHandler
import com.dazecake.autodroidx.api.system.handler.RootSystemApiHandler
import com.dazecake.autodroidx.api.system.handler.ShellSystemApiHandler
import com.dazecake.autodroidx.api.system.response.FocusedComponentPayload
import com.dazecake.autodroidx.api.system.response.HealthPayload
import android.os.Process
import android.os.SystemClock
import com.dazecake.autodroidx.runtime.RuntimeMetadata
import com.dazecake.autodroidx.runtime.accessibility.AccessibilityRuntime
import com.dazecake.autodroidx.runtime.root.RootRuntime
import com.dazecake.autodroidx.runtime.shell.ShellFocusedComponentRuntime
import com.dazecake.autodroidx.runtime.vision.VisionFrameCoordinator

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
    metadata: RuntimeMetadata,
    pidProvider: () -> Int = { Process.myPid() },
    elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() },
    epochTimeProvider: () -> Long = { System.currentTimeMillis() },
) : SystemApi {
    private val registry = SystemApiRegistry(
        handlers = listOf(
            AccessibilitySystemApiHandler(accessibilityRuntime),
            RootSystemApiHandler(rootRuntime),
            ShellSystemApiHandler(
                focusedComponentRuntime = focusedComponentRuntime,
                accessibilityRuntime = accessibilityRuntime,
                rootRuntime = rootRuntime,
                frameCoordinator = frameCoordinator,
                metadata = metadata,
                pidProvider = pidProvider,
                elapsedRealtimeProvider = elapsedRealtimeProvider,
                epochTimeProvider = epochTimeProvider,
            ),
        )
    )
    private val router = SystemApiRouter(registry)
    private val fallback = SystemApiFallback(router)

    override fun health(port: Int): HealthPayload = fallback.health(port)
    override fun currentActivity(): FocusedComponentPayload = fallback.currentActivity()
    override fun foregroundApp(): FocusedComponentPayload = fallback.foregroundApp()
}
