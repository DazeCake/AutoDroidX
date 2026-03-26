package com.dazecake.autodroidx.runtime

class BootstrapException(
    val exitCode: AgentExitCode,
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
