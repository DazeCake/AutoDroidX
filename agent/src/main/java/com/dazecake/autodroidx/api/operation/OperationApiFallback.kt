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

/** 对外暴露的轻量回退门面，便于后续单独扩展策略层。 */
internal class OperationApiFallback(
    private val router: OperationApiRouter,
) {
    fun inputTap(request: InputTapRequest): InputTapResponse = router.inputTap(request)
    fun inputSwipe(request: InputSwipeRequest): InputSwipeResponse = router.inputSwipe(request)
    fun inputText(request: InputTextRequest): InputTextResponse = router.inputText(request)
    fun inputKeyevent(request: InputKeyeventRequest): InputKeyeventResponse = router.inputKeyevent(request)
    fun tapUiText(request: TapUiTextRequest): UiNodeActionResponse = router.tapUiText(request)
    fun tapUiResourceId(request: TapUiResourceIdRequest): UiNodeActionResponse = router.tapUiResourceId(request)
    fun launchApp(request: LaunchAppRequest): LaunchAppResponse = router.launchApp(request)
    fun stopApp(request: StopAppRequest): StopAppResponse = router.stopApp(request)
}
