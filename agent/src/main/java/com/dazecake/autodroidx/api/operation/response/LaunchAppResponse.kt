package com.dazecake.autodroidx.api.operation.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 启动应用响应。
 *
 * @property accepted 是否接受并执行了该操作。
 * @property provider 实际执行该能力的 provider 名称。
 * @property packageName 已请求启动的应用包名。
 * @property activityName 已请求启动的 Activity。
 */
@Serializable
data class LaunchAppResponse(
    @SerialName("accepted")
    val accepted: Boolean = true,
    @SerialName("provider")
    val provider: String,
    @SerialName("packageName")
    val packageName: String,
    @SerialName("activityName")
    val activityName: String? = null,
) : ApiPayload
