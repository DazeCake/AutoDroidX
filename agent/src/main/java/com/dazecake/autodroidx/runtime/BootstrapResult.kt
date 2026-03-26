package com.dazecake.autodroidx.runtime

data class BootstrapResult(
    val command: AgentCommand,
    val exitCode: AgentExitCode,
    val metadata: RuntimeMetadata,
    val nativeSummary: String?,
    val port: Int?,
)
