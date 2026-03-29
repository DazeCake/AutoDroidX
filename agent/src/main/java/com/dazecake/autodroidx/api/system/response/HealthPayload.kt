package com.dazecake.autodroidx.api.system.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 健康检查响应。
 *
 * @property pid agent 当前进程 id。
 * @property port agent 当前监听端口。
 * @property provider 生成该响应的 provider 名称。
 * @property startedAtEpochMs agent 启动时间戳。
 * @property uptimeMs agent 已运行时长，单位毫秒。
 * @property applicationId 应用包名。
 * @property versionName 应用版本名。
 * @property versionCode 应用版本号。
 * @property sdkInt 当前设备 SDK 版本。
 * @property primaryAbi 当前主 ABI。
 * @property capabilities 当前注册的能力列表。
 * @property runtimeProviders 当前运行时 provider 状态列表。
 */
@Serializable
data class HealthPayload(
    @SerialName("pid")
    val pid: Int,
    @SerialName("port")
    val port: Int,
    @SerialName("provider")
    val provider: String,
    @SerialName("startedAtEpochMs")
    val startedAtEpochMs: Long,
    @SerialName("uptimeMs")
    val uptimeMs: Long,
    @SerialName("applicationId")
    val applicationId: String,
    @SerialName("versionName")
    val versionName: String,
    @SerialName("versionCode")
    val versionCode: Int,
    @SerialName("sdkInt")
    val sdkInt: Int,
    @SerialName("primaryAbi")
    val primaryAbi: String,
    @SerialName("capabilities")
    val capabilities: List<String>,
    @SerialName("runtimeProviders")
    val runtimeProviders: List<RuntimeProviderPayload>,
) : ApiPayload
