package com.dazecake.autodroidx.api.system.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 当前前台组件响应。
 *
 * @property packageName 当前前台包名。
 * @property activityName 当前前台 Activity 名称。
 * @property componentName 当前前台完整组件名。
 * @property provider 生成该响应的 provider 名称。
 * @property source 原始识别来源。
 * @property rawLine 原始识别字符串。
 */
@Serializable
data class FocusedComponentPayload(
    @SerialName("packageName")
    val packageName: String? = null,
    @SerialName("activityName")
    val activityName: String? = null,
    @SerialName("componentName")
    val componentName: String? = null,
    @SerialName("provider")
    val provider: String,
    @SerialName("source")
    val source: String,
    @SerialName("rawLine")
    val rawLine: String? = null,
) : ApiPayload
