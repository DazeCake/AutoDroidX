package com.dazecake.autodroidx.server.command

import com.dazecake.autodroidx.server.adb.AdbDevice
import com.dazecake.autodroidx.server.protocol.CurrentActivityResponse
import com.dazecake.autodroidx.server.protocol.DeviceInfoResponse
import com.dazecake.autodroidx.server.protocol.DumpUiResponse
import com.dazecake.autodroidx.server.protocol.HealthResponse
import com.dazecake.autodroidx.server.protocol.InputActionResponse
import com.dazecake.autodroidx.server.protocol.ProbeAgentResponse
import com.dazecake.autodroidx.server.protocol.ScreenshotResponse

sealed interface ServerCommand

data object ListDevicesCommand : ServerCommand

data class ProbeAgentCommand(
    val serial: String?,
) : ServerCommand

data class DeviceInfoCommand(
    val serial: String?,
) : ServerCommand

data class HealthCommand(
    val serial: String?,
) : ServerCommand

data class CurrentActivityCommand(
    val serial: String?,
) : ServerCommand

data class DumpUiCommand(
    val serial: String?,
) : ServerCommand

data class ScreenshotCommand(
    val serial: String?,
) : ServerCommand

data class InputTapCommand(
    val serial: String?,
    val x: Int,
    val y: Int,
) : ServerCommand

data class InputTextCommand(
    val serial: String?,
    val text: String,
) : ServerCommand

data class InputKeyeventCommand(
    val serial: String?,
    val keyevent: String,
) : ServerCommand

sealed interface CommandResult

data class ListDevicesResult(
    val devices: List<AdbDevice>,
) : CommandResult

data class ProbeAgentResult(
    val response: ProbeAgentResponse,
) : CommandResult

data class DeviceInfoResult(
    val response: DeviceInfoResponse,
) : CommandResult

data class HealthResult(
    val response: HealthResponse,
) : CommandResult

data class CurrentActivityResult(
    val response: CurrentActivityResponse,
) : CommandResult

data class DumpUiResult(
    val response: DumpUiResponse,
) : CommandResult

data class InputActionResult(
    val response: InputActionResponse,
) : CommandResult

data class ScreenshotResult(
    val response: ScreenshotResponse,
) : CommandResult
