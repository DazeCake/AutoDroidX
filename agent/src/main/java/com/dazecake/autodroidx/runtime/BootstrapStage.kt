package com.dazecake.autodroidx.runtime

enum class BootstrapStage {
    STARTUP,
    CONFIGURATION,
    METADATA,
    NATIVE_INIT,
    READY,
    SHUTDOWN,
    FAILURE,
}
