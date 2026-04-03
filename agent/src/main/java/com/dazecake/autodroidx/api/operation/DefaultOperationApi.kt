package com.dazecake.autodroidx.api.operation

import com.dazecake.autodroidx.api.core.ApiMetadata
import com.dazecake.autodroidx.api.core.ApiRegistry
import com.dazecake.autodroidx.api.core.ApiRegistryWriter
import com.dazecake.autodroidx.api.core.NoopApiRegistry
import com.dazecake.autodroidx.api.operation.handler.AccessibilityOperationApiHandler
import com.dazecake.autodroidx.api.operation.handler.RootOperationApiHandler
import com.dazecake.autodroidx.api.operation.handler.ShellOperationApiHandler
import com.dazecake.autodroidx.api.operation.request.InputKeyeventRequest
import com.dazecake.autodroidx.api.operation.request.InputSwipeRequest
import com.dazecake.autodroidx.api.operation.request.InputTapRequest
import com.dazecake.autodroidx.api.operation.request.InputTextRequest
import com.dazecake.autodroidx.api.operation.request.LaunchAppRequest
import com.dazecake.autodroidx.api.operation.request.StopAppRequest
import com.dazecake.autodroidx.api.operation.request.TapUiResourceIdRequest
import com.dazecake.autodroidx.api.operation.request.TapUiTextRequest
import com.dazecake.autodroidx.api.operation.response.InputKeyeventResponse
import com.dazecake.autodroidx.api.operation.response.InputSwipeResponse
import com.dazecake.autodroidx.api.operation.response.InputTapResponse
import com.dazecake.autodroidx.api.operation.response.InputTextResponse
import com.dazecake.autodroidx.api.operation.response.LaunchAppResponse
import com.dazecake.autodroidx.api.operation.response.StopAppResponse
import com.dazecake.autodroidx.api.operation.response.UiNodeActionResponse
import com.dazecake.autodroidx.runtime.accessibility.AccessibilityRuntime
import com.dazecake.autodroidx.runtime.root.RootRuntime
import com.dazecake.autodroidx.runtime.shell.ShellAppRuntime
import com.dazecake.autodroidx.runtime.shell.ShellInputRuntime

/**
 * [OperationApi] 默认实现。
 *
 * 这里不直接执行业务逻辑，而是组装一组按优先级排列的 handler：
 * - `root` 负责高性能高权限输入
 * - `accessibility` 负责语义节点操作
 * - `shell` 负责最终回退
 */
class DefaultOperationApi(
    private val accessibilityRuntime: AccessibilityRuntime,
    private val rootRuntime: RootRuntime,
    private val shellInputRuntime: ShellInputRuntime,
    private val shellAppRuntime: ShellAppRuntime,
    private val apiRegistry: ApiRegistry = NoopApiRegistry,
) : AbstractOperationApi(
    metadata = ApiMetadata(
        id = "operation",
        version = "1.0.0",
        command = "operation",
        name = "Operation API",
        description = "执行点击、输入、应用控制等交互动作的正式 API。",
    )
) {
    override fun registerCommands(registry: ApiRegistryWriter) {
        command(registry, "inputTap", "执行点按操作")
        command(registry, "inputSwipe", "执行滑动操作")
        command(registry, "inputText", "输入文本")
        command(registry, "inputKeyevent", "发送按键事件")
        command(registry, "tapUiText", "按文本点击 UI 节点")
        command(registry, "tapUiResourceId", "按资源 ID 点击 UI 节点")
        command(registry, "launchApp", "启动应用")
        command(registry, "stopApp", "停止应用")
    }

    private fun fallback(): OperationApiFallback =
        OperationApiFallback(
            OperationApiRouter(
                OperationApiRegistry(
                    handlers = buildList {
                        addAll(apiRegistry.operationHandlers())
                        add(RootOperationApiHandler(rootRuntime))
                        add(AccessibilityOperationApiHandler(accessibilityRuntime))
                        add(
                            ShellOperationApiHandler(
                                shellInputRuntime = shellInputRuntime,
                                shellAppRuntime = shellAppRuntime,
                            )
                        )
                    }
                )
            )
        )

    override fun inputTap(request: InputTapRequest): InputTapResponse = fallback().inputTap(request)
    override fun inputSwipe(request: InputSwipeRequest): InputSwipeResponse = fallback().inputSwipe(request)
    override fun inputText(request: InputTextRequest): InputTextResponse = fallback().inputText(request)
    override fun inputKeyevent(request: InputKeyeventRequest): InputKeyeventResponse = fallback().inputKeyevent(request)
    override fun tapUiText(request: TapUiTextRequest): UiNodeActionResponse = fallback().tapUiText(request)
    override fun tapUiResourceId(request: TapUiResourceIdRequest): UiNodeActionResponse = fallback().tapUiResourceId(request)
    override fun launchApp(request: LaunchAppRequest): LaunchAppResponse = fallback().launchApp(request)
    override fun stopApp(request: StopAppRequest): StopAppResponse = fallback().stopApp(request)
}
