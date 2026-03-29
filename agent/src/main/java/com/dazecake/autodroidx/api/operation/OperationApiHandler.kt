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
 * 操作类 provider 的最小实现契约。
 *
 * `canXxx()` 用于声明当前 provider 在当前设备状态下是否可被路由，
 * 真正执行时若失败，则交由 router 继续尝试后续 provider。
 */
internal interface OperationApiHandler {
    val providerName: String
    fun canInputTap(): Boolean = false
    fun canInputSwipe(): Boolean = false
    fun canInputText(): Boolean = false
    fun canInputKeyevent(): Boolean = false
    fun canTapUiText(): Boolean = false
    fun canTapUiResourceId(): Boolean = false
    fun canLaunchApp(): Boolean = false
    fun canStopApp(): Boolean = false
    fun inputTap(request: InputTapRequest): InputTapResponse
    fun inputSwipe(request: InputSwipeRequest): InputSwipeResponse
    fun inputText(request: InputTextRequest): InputTextResponse
    fun inputKeyevent(request: InputKeyeventRequest): InputKeyeventResponse
    fun tapUiText(request: TapUiTextRequest): UiNodeActionResponse
    fun tapUiResourceId(request: TapUiResourceIdRequest): UiNodeActionResponse
    fun launchApp(request: LaunchAppRequest): LaunchAppResponse
    fun stopApp(request: StopAppRequest): StopAppResponse
}
