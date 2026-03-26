package com.dazecake.autodroidx.runtime

enum class AgentExitCode(val code: Int) {
    OK(0),
    INVALID_ARGUMENT(10),
    BOOTSTRAP_FAILED(11),
    NATIVE_LOAD_FAILED(12),
    NATIVE_BOOTSTRAP_FAILED(13),
    UNCAUGHT_EXCEPTION(99),
}
