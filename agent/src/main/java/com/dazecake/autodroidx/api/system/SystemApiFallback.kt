package com.dazecake.autodroidx.api.system

import com.dazecake.autodroidx.api.system.response.FocusedComponentPayload
import com.dazecake.autodroidx.api.system.response.HealthPayload

/** 系统 API 的轻量门面，当前主要承担语义分层作用。 */
internal class SystemApiFallback(
    private val router: SystemApiRouter,
) {
    fun health(port: Int): HealthPayload = router.health(port)
    fun currentActivity(): FocusedComponentPayload = router.currentActivity()
    fun foregroundApp(): FocusedComponentPayload = router.foregroundApp()
}
