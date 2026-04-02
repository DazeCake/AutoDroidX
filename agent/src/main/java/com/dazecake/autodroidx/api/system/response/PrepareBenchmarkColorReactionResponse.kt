package com.dazecake.autodroidx.api.system.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * benchmark 反应测试初始化响应。
 *
 * @property runToken 本次运行标识。
 * @property applicationId 当前 agent 应用包名。
 */
@Serializable
data class PrepareBenchmarkColorReactionResponse(
    @SerialName("runToken")
    val runToken: Long,
    @SerialName("applicationId")
    val applicationId: String,
) : ApiPayload
