package com.dazecake.autodroidx.api.core

/**
 * 所有正式 API 的顶层接口。
 *
 * API 是 agent 内部能力定义、能力组织和能力导出的唯一正式抽象。
 */
interface Api {
    val metadata: ApiMetadata
}

/** API 级元数据。 */
data class ApiMetadata(
    val id: String,
    val version: String,
    val command: String,
    val name: String? = null,
    val description: String? = null,
)

/** 方法级命令元数据。 */
data class ApiCommandMetadata(
    val apiId: String,
    val methodName: String,
    val command: String,
    val description: String? = null,
)
