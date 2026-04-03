package com.dazecake.autodroidx.api.operation.handler
import com.dazecake.autodroidx.api.operation.OperationApiHandler
import com.dazecake.autodroidx.api.operation.mapper.unsupportedOperationHandler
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
import com.dazecake.autodroidx.runtime.RoutingPolicy
import com.dazecake.autodroidx.runtime.root.RootRuntime

/** root provider，负责高权限输入路径。 */
internal class RootOperationApiHandler(
    private val rootRuntime: RootRuntime,
) : OperationApiHandler {
    override val providerName: String = "root"

    override fun canInputTap(): Boolean = rootRuntime.state().enabled
    override fun canInputSwipe(): Boolean = rootRuntime.state().enabled
    override fun canInputText(): Boolean = rootRuntime.state().enabled
    override fun canInputKeyevent(): Boolean = rootRuntime.state().enabled
    override fun canTapUiText(): Boolean = false
    override fun canTapUiResourceId(): Boolean = false
    override fun canLaunchApp(): Boolean = false
    override fun canStopApp(): Boolean = false

    override fun inputTap(request: InputTapRequest): InputTapResponse {
        val preferredProvider = request.provider ?: RoutingPolicy.RootTapProviderOrder.PERFORMANCE_DESCENDING.firstOrNull()
        val result = runCatching {
            rootRuntime.inputTap(request.x, request.y, preferredProvider)
        }.recoverCatching {
            if (request.provider != null) {
                throw it
            }
            rootRuntime.inputTap(request.x, request.y, null)
        }.getOrThrow() ?: error("Root tap returned empty result")
        return InputTapResponse(
            provider = result.providerName,
            x = request.x,
            y = request.y,
            detail = result.detail,
        )
    }

    override fun inputSwipe(request: InputSwipeRequest): InputSwipeResponse {
        val result = rootRuntime.inputSwipe(request.x, request.y, request.x2, request.y2, request.durationMs)
            ?: error("Root swipe returned empty result")
        return InputSwipeResponse(
            provider = result.providerName,
            x = request.x,
            y = request.y,
            x2 = request.x2,
            y2 = request.y2,
            durationMs = request.durationMs,
            detail = result.detail,
        )
    }

    override fun inputText(request: InputTextRequest): InputTextResponse {
        val result = rootRuntime.inputText(request.text) ?: error("Root text returned empty result")
        return InputTextResponse(
            provider = result.providerName,
            text = request.text,
            detail = result.detail,
        )
    }

    override fun inputKeyevent(request: InputKeyeventRequest): InputKeyeventResponse {
        val result = rootRuntime.inputKeyevent(request.keyevent) ?: error("Root keyevent returned empty result")
        return InputKeyeventResponse(
            provider = result.providerName,
            keyevent = request.keyevent,
            detail = result.detail,
        )
    }

    override fun tapUiText(request: TapUiTextRequest): UiNodeActionResponse = unsupportedOperationHandler()
    override fun tapUiResourceId(request: TapUiResourceIdRequest): UiNodeActionResponse = unsupportedOperationHandler()
    override fun launchApp(request: LaunchAppRequest): LaunchAppResponse = unsupportedOperationHandler()
    override fun stopApp(request: StopAppRequest): StopAppResponse = unsupportedOperationHandler()
}
