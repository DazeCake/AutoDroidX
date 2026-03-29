package com.dazecake.autodroidx.api.operation.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 停止应用响应。
 *
 * @property accepted 是否接受并执行了该操作。
 * @property provider 实际执行该能力的 provider 名称。
 * @property packageName 已请求停止的应用包名。
 */
@Serializable
data class StopAppResponse(
    @SerialName("accepted")
    val accepted: Boolean = true,
    @SerialName("provider")
    val provider: String,
    @SerialName("packageName")
    val packageName: String,
) : ApiPayload
