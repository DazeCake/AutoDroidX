package com.dazecake.autodroidx.server.adb

data class AdbDevice(
    val serial: String,
    val state: String,
    val details: Map<String, String>,
)

data class ProcessResult(
    val exitCode: Int,
    val stdout: List<String>,
    val stderr: List<String>,
)
