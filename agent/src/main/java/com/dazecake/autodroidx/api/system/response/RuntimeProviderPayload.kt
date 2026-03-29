package com.dazecake.autodroidx.api.system.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 运行时 provider 状态响应。
 *
 * @property name provider 名称。
 * @property enabled provider 当前是否可用。
 * @property detail provider 的附加状态说明。
 */
@Serializable
data class RuntimeProviderPayload(
    @SerialName("name")
    val name: String,
    @SerialName("enabled")
    val enabled: Boolean,
    @SerialName("detail")
    val detail: String? = null,
) : ApiPayload
