package com.dazecake.autodroidx.api.operation.handler

import com.dazecake.autodroidx.api.operation.OperationApiHandler
import com.dazecake.autodroidx.api.operation.mapper.toUiNodeActionResponse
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
import com.dazecake.autodroidx.runtime.accessibility.AccessibilityRuntime
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** 无障碍 provider，负责基于语义树的节点查找与节点动作。 */
internal class AccessibilityOperationApiHandler(
    private val accessibilityRuntime: AccessibilityRuntime,
) : OperationApiHandler {
    override val providerName: String = "accessibility"

    override fun canInputTap(): Boolean = accessibilityRuntime.state().enabled
    override fun canInputSwipe(): Boolean = false
    override fun canInputText(): Boolean = false
    override fun canInputKeyevent(): Boolean = false
    override fun canTapUiText(): Boolean = accessibilityRuntime.state().enabled
    override fun canTapUiResourceId(): Boolean = accessibilityRuntime.state().enabled
    override fun canLaunchApp(): Boolean = false
    override fun canStopApp(): Boolean = false

    override fun inputTap(request: InputTapRequest): InputTapResponse {
        val payload = accessibilityRuntime.inputTap(request.x, request.y)
            ?: error("Accessibility input_tap returned empty payload")
        return InputTapResponse(
            accepted = payload["accepted"]?.jsonPrimitive?.contentOrNull == "true",
            provider = payload["provider"]?.jsonPrimitive?.contentOrNull ?: providerName,
            x = payload["x"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: request.x,
            y = payload["y"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: request.y,
            detail = payload["detail"]?.jsonPrimitive?.contentOrNull,
        )
    }
    override fun inputSwipe(request: InputSwipeRequest): InputSwipeResponse = unsupportedOperationHandler()
    override fun inputText(request: InputTextRequest): InputTextResponse = unsupportedOperationHandler()
    override fun inputKeyevent(request: InputKeyeventRequest): InputKeyeventResponse = unsupportedOperationHandler()

    override fun tapUiText(request: TapUiTextRequest): UiNodeActionResponse {
        val payload = accessibilityRuntime.tapUiText(request.text, request.index)
            ?: error("Accessibility tap_ui_text returned empty payload")
        return payload.toUiNodeActionResponse()
    }

    override fun tapUiResourceId(request: TapUiResourceIdRequest): UiNodeActionResponse {
        val payload = accessibilityRuntime.tapUiResourceId(request.resourceId, request.index)
            ?: error("Accessibility tap_ui_resource_id returned empty payload")
        return payload.toUiNodeActionResponse()
    }

    override fun launchApp(request: LaunchAppRequest): LaunchAppResponse = unsupportedOperationHandler()
    override fun stopApp(request: StopAppRequest): StopAppResponse = unsupportedOperationHandler()
}
