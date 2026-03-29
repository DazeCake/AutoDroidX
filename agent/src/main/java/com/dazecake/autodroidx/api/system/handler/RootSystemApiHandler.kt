package com.dazecake.autodroidx.api.system.handler

import com.dazecake.autodroidx.api.system.SystemApiHandler
import com.dazecake.autodroidx.api.system.mapper.unsupportedSystemHandler
import com.dazecake.autodroidx.api.system.response.FocusedComponentPayload
import com.dazecake.autodroidx.api.system.response.HealthPayload
import com.dazecake.autodroidx.runtime.root.RootRuntime

/** root provider 在系统域暂未承接对外能力，当前仅保留扩展插槽。 */
internal class RootSystemApiHandler(
    private val rootRuntime: RootRuntime,
) : SystemApiHandler {
    override val providerName: String = "root"
    override fun canHealth(): Boolean = false
    override fun canCurrentActivity(): Boolean = false
    override fun canForegroundApp(): Boolean = false
    override fun health(port: Int): HealthPayload = unsupportedSystemHandler()
    override fun currentActivity(): FocusedComponentPayload = unsupportedSystemHandler()
    override fun foregroundApp(): FocusedComponentPayload = unsupportedSystemHandler()
}
