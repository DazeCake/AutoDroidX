package com.dazecake.autodroidx.api.operation.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 启动应用请求。
 *
 * @property packageName 目标应用包名。
 * @property activityName 可选的目标 Activity；为空时由系统解析默认入口。
 */
@Serializable
data class LaunchAppRequest(
    @SerialName("packageName")
    val packageName: String,
    @SerialName("activityName")
    val activityName: String? = null,
)
