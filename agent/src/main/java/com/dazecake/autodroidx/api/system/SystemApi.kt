package com.dazecake.autodroidx.api.system

import com.dazecake.autodroidx.api.system.response.FocusedComponentPayload
import com.dazecake.autodroidx.api.system.response.HealthPayload

/**
 * 系统能力 API。
 *
 * 该接口提供设备健康状态、前台界面识别和前台应用识别等控制面能力。
 * 它主要服务于 session_manager、runner 和 server 侧的人机管理，
 * 不直接承担具体自动化动作。
 */
interface SystemApi {
    /** 返回 agent 健康状态、能力注册情况与当前运行时提供者状态。 */
    fun health(port: Int): HealthPayload

    /** 返回当前聚焦 Activity 信息。 */
    fun currentActivity(): FocusedComponentPayload

    /** 返回当前前台应用信息。 */
    fun foregroundApp(): FocusedComponentPayload
}
