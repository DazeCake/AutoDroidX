package com.dazecake.autodroidx.api.operation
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

/**
 * 操作 API 路由器。
 *
 * 职责：
 * - 按命令筛选可用 provider
 * - 按注册顺序尝试执行
 * - 在前一个 provider 失败时自动回退到下一个 provider
 */
    internal class OperationApiRouter(
        private val registry: OperationApiRegistry,
    ) {
        fun inputTap(request: InputTapRequest): InputTapResponse = route(
            command = "input_tap",
            handlers = selectHandlersForInputTap(registry.handlers, request.provider),
            predicate = { it.canInputTap() },
        ) { handler -> handler.inputTap(request) }
    fun inputSwipe(request: InputSwipeRequest): InputSwipeResponse = route("input_swipe", registry.handlers, { it.canInputSwipe() }) { it.inputSwipe(request) }
    fun inputText(request: InputTextRequest): InputTextResponse = route("input_text", registry.handlers, { it.canInputText() }) { it.inputText(request) }
    fun inputKeyevent(request: InputKeyeventRequest): InputKeyeventResponse =
        route("input_keyevent", registry.handlers, { it.canInputKeyevent() }) { it.inputKeyevent(request) }
    fun tapUiText(request: TapUiTextRequest): UiNodeActionResponse = route("tap_ui_text", registry.handlers, { it.canTapUiText() }) { it.tapUiText(request) }
    fun tapUiResourceId(request: TapUiResourceIdRequest): UiNodeActionResponse =
        route("tap_ui_resource_id", registry.handlers, { it.canTapUiResourceId() }) { it.tapUiResourceId(request) }
    fun launchApp(request: LaunchAppRequest): LaunchAppResponse = route("launch_app", registry.handlers, { it.canLaunchApp() }) { it.launchApp(request) }
    fun stopApp(request: StopAppRequest): StopAppResponse = route("stop_app", registry.handlers, { it.canStopApp() }) { it.stopApp(request) }

    private fun <T> route(
        command: String,
        handlers: List<OperationApiHandler>,
        predicate: (OperationApiHandler) -> Boolean,
        block: (OperationApiHandler) -> T,
    ): T {
        var lastError: Throwable? = null
        var matchedHandler = false
        for (handler in handlers) {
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
        check(matchedHandler) { "No operation provider available for $command" }
        throw (lastError ?: error("No operation provider available for $command"))
    }

    private fun selectHandlersForInputTap(
        handlers: List<OperationApiHandler>,
        provider: String?,
    ): List<OperationApiHandler> {
        if (provider.isNullOrBlank()) {
            return handlers
        }
        return handlers.filter { handler ->
            when {
                provider.startsWith("root") -> handler.providerName == "root"
                provider.startsWith("accessibility") -> handler.providerName == "accessibility"
                provider.startsWith("shell") -> handler.providerName == "shell"
                else -> false
            }
        }
    }
}
