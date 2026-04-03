package com.dazecake.autodroidx.api.operation

import com.dazecake.autodroidx.api.core.Api
import com.dazecake.autodroidx.api.core.ApiMetadata
import com.dazecake.autodroidx.api.core.BaseApi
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
 * 操作能力 API。
 *
 * 该接口面向“执行动作”这一类能力，对上为 runner、脚本和后续插件提供统一入口，
 * 对下通过 router + fallback 选择无障碍、root 或 shell 等具体实现。
 *
 * 约束：
 * - API 层入参使用明确的请求对象，协议层 JSON 只在边界完成解析。
 * - API 层返回明确的响应对象，协议序列化由边界层负责。
 * - API 只定义能力契约，不直接暴露 provider 选择逻辑。
 */
interface OperationApi : Api {
    /** 执行点按操作。 */
    fun inputTap(request: InputTapRequest): InputTapResponse

    /** 执行滑动操作。 */
    fun inputSwipe(request: InputSwipeRequest): InputSwipeResponse

    /** 输入文本。 */
    fun inputText(request: InputTextRequest): InputTextResponse

    /** 发送按键事件。 */
    fun inputKeyevent(request: InputKeyeventRequest): InputKeyeventResponse

    /** 通过无障碍语义树按文本点击节点。 */
    fun tapUiText(request: TapUiTextRequest): UiNodeActionResponse

    /** 通过资源 id 点击节点。 */
    fun tapUiResourceId(request: TapUiResourceIdRequest): UiNodeActionResponse

    /** 启动应用。 */
    fun launchApp(request: LaunchAppRequest): LaunchAppResponse

    /** 停止应用。 */
    fun stopApp(request: StopAppRequest): StopAppResponse
}

abstract class AbstractOperationApi(
    metadata: ApiMetadata,
) : BaseApi(metadata), OperationApi
