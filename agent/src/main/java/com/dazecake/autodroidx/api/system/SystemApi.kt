package com.dazecake.autodroidx.api.system

import com.dazecake.autodroidx.api.core.Api
import com.dazecake.autodroidx.api.core.ApiMetadata
import com.dazecake.autodroidx.api.core.BaseApi
import com.dazecake.autodroidx.api.system.request.BenchmarkColorReactionSnapshotRequest
import com.dazecake.autodroidx.api.system.request.PrepareBenchmarkColorReactionRequest
import com.dazecake.autodroidx.api.system.response.BenchmarkColorReactionSnapshotResponse
import com.dazecake.autodroidx.api.system.response.FocusedComponentPayload
import com.dazecake.autodroidx.api.system.response.HealthPayload
import com.dazecake.autodroidx.api.system.response.PrepareBenchmarkColorReactionResponse

/**
 * 系统能力 API。
 *
 * 该接口提供设备健康状态、前台界面识别和前台应用识别等控制面能力。
 * 它主要服务于 session_manager、runner 和 server 侧的人机管理，
 * 不直接承担具体自动化动作。
 */
interface SystemApi : Api {
    /** 返回 agent 健康状态、能力注册情况与当前运行时提供者状态。 */
    fun health(port: Int): HealthPayload

    /** 返回当前聚焦 Activity 信息。 */
    fun currentActivity(): FocusedComponentPayload

    /** 返回当前前台应用信息。 */
    fun foregroundApp(): FocusedComponentPayload

    /** 初始化 benchmark 反应测试运行配置。 */
    fun prepareBenchmarkColorReaction(request: PrepareBenchmarkColorReactionRequest): PrepareBenchmarkColorReactionResponse

    /** 查询 benchmark 反应测试状态快照。 */
    fun benchmarkColorReactionSnapshot(request: BenchmarkColorReactionSnapshotRequest): BenchmarkColorReactionSnapshotResponse?
}

abstract class AbstractSystemApi(
    metadata: ApiMetadata,
) : BaseApi(metadata), SystemApi
