package com.dazecake.autodroidx.runtime

data class BootstrapResult(
    val exitCode: AgentExitCode,
    val metadata: RuntimeMetadata,
    val nativeSummary: String,
)
