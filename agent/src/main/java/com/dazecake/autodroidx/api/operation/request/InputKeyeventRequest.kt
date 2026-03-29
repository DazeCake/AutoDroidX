package com.dazecake.autodroidx.api.operation.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 按键事件请求。
 *
 * @property keyevent 要发送的 Android keyevent 名称或编号。
 */
@Serializable
data class InputKeyeventRequest(
    @SerialName("keyevent")
    val keyevent: String,
)
