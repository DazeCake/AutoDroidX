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
import com.dazecake.autodroidx.runtime.shell.ShellAppRuntime
import com.dazecake.autodroidx.runtime.shell.ShellInputRuntime

/** shell 回退 provider，负责几何输入与应用控制等稳定基础能力。 */
internal class ShellOperationApiHandler(
    private val shellInputRuntime: ShellInputRuntime,
    private val shellAppRuntime: ShellAppRuntime,
) : OperationApiHandler {
    override val providerName: String = "shell"
    override fun canInputTap(): Boolean = true
    override fun canInputSwipe(): Boolean = true
    override fun canInputText(): Boolean = true
    override fun canInputKeyevent(): Boolean = true
    override fun canTapUiText(): Boolean = false
    override fun canTapUiResourceId(): Boolean = false
    override fun canLaunchApp(): Boolean = true
    override fun canStopApp(): Boolean = true

    override fun inputTap(request: InputTapRequest): InputTapResponse {
        shellInputRuntime.tap(request.x, request.y)
        return InputTapResponse(provider = providerName, x = request.x, y = request.y)
    }

    override fun inputSwipe(request: InputSwipeRequest): InputSwipeResponse {
        shellInputRuntime.swipe(request.x, request.y, request.x2, request.y2, request.durationMs)
        return InputSwipeResponse(
            provider = providerName,
            x = request.x,
            y = request.y,
            x2 = request.x2,
            y2 = request.y2,
            durationMs = request.durationMs,
        )
    }

    override fun inputText(request: InputTextRequest): InputTextResponse {
        shellInputRuntime.text(request.text)
        return InputTextResponse(provider = providerName, text = request.text)
    }

    override fun inputKeyevent(request: InputKeyeventRequest): InputKeyeventResponse {
        shellInputRuntime.keyevent(request.keyevent)
        return InputKeyeventResponse(provider = providerName, keyevent = request.keyevent)
    }

    override fun tapUiText(request: TapUiTextRequest): UiNodeActionResponse = unsupportedOperationHandler()
    override fun tapUiResourceId(request: TapUiResourceIdRequest): UiNodeActionResponse = unsupportedOperationHandler()

    override fun launchApp(request: LaunchAppRequest): LaunchAppResponse {
        shellAppRuntime.launchApp(request.packageName, request.activityName)
        return LaunchAppResponse(
            provider = providerName,
            packageName = request.packageName,
            activityName = request.activityName,
        )
    }

    override fun stopApp(request: StopAppRequest): StopAppResponse {
        shellAppRuntime.stopApp(request.packageName)
        return StopAppResponse(provider = providerName, packageName = request.packageName)
    }
}
