package com.dazecake.autodroidx.api.system

import com.dazecake.autodroidx.api.system.response.FocusedComponentPayload
import com.dazecake.autodroidx.api.system.response.HealthPayload

/** 系统类 provider 的统一契约。 */
internal interface SystemApiHandler {
    val providerName: String
    fun canHealth(): Boolean = false
    fun canCurrentActivity(): Boolean = false
    fun canForegroundApp(): Boolean = false
    fun health(port: Int): HealthPayload
    fun currentActivity(): FocusedComponentPayload
    fun foregroundApp(): FocusedComponentPayload
}
