package com.dazecake.autodroidx.api.operation.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 停止应用请求。
 *
 * @property packageName 要停止的目标应用包名。
 */
@Serializable
data class StopAppRequest(
    @SerialName("packageName")
    val packageName: String,
)
