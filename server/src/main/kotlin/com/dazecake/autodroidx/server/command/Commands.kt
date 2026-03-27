package com.dazecake.autodroidx.server.command

import com.dazecake.autodroidx.server.adb.AdbDevice
import com.dazecake.autodroidx.server.protocol.CurrentActivityResponse
import com.dazecake.autodroidx.server.protocol.AppControlResponse
import com.dazecake.autodroidx.server.protocol.DeviceInfoResponse
import com.dazecake.autodroidx.server.protocol.DumpUiResponse
import com.dazecake.autodroidx.server.protocol.ForegroundAppResponse
import com.dazecake.autodroidx.server.protocol.HealthResponse
import com.dazecake.autodroidx.server.protocol.InputActionResponse
import com.dazecake.autodroidx.server.protocol.ProbeAgentResponse
import com.dazecake.autodroidx.server.protocol.ScreenshotResponse
import com.dazecake.autodroidx.server.protocol.SmokeTestResponse
import com.dazecake.autodroidx.server.protocol.UiNodeActionResponse
import com.dazecake.autodroidx.server.protocol.WaitForAppResponse
import com.dazecake.autodroidx.server.protocol.WaitForUiTextResponse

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

data class LaunchAppCommand(
    val serial: String?,
    val packageName: String,
    val activityName: String?,
) : ServerCommand

data class StopAppCommand(
    val serial: String?,
    val packageName: String,
) : ServerCommand

data class ForegroundAppCommand(
    val serial: String?,
) : ServerCommand

data class WaitForForegroundAppCommand(
    val serial: String?,
    val packageName: String,
    val timeoutMs: Long,
) : ServerCommand

data class WaitForActivityCommand(
    val serial: String?,
    val activityName: String,
    val timeoutMs: Long,
) : ServerCommand

data class WaitForPackageGoneCommand(
    val serial: String?,
    val packageName: String,
    val timeoutMs: Long,
) : ServerCommand

data class WaitForUiTextCommand(
    val serial: String?,
    val text: String,
    val timeoutMs: Long,
) : ServerCommand

data class TapUiTextCommand(
    val serial: String?,
    val text: String,
    val index: Int,
) : ServerCommand

data class TapUiResourceIdCommand(
    val serial: String?,
    val resourceId: String,
    val index: Int,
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

data class InputSwipeCommand(
    val serial: String?,
    val x1: Int,
    val y1: Int,
    val x2: Int,
    val y2: Int,
    val durationMs: Int?,
) : ServerCommand

data class InputKeyeventCommand(
    val serial: String?,
    val keyevent: String,
) : ServerCommand

data class BackCommand(
    val serial: String?,
) : ServerCommand

data class HomeCommand(
    val serial: String?,
) : ServerCommand

data class RecentAppsCommand(
    val serial: String?,
) : ServerCommand

data class SmokeSettingsCommand(
    val serial: String?,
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

data class AppControlResult(
    val response: AppControlResponse,
) : CommandResult

data class ForegroundAppResult(
    val response: ForegroundAppResponse,
) : CommandResult

data class WaitForAppResult(
    val response: WaitForAppResponse,
) : CommandResult

data class WaitForUiTextResult(
    val response: WaitForUiTextResponse,
) : CommandResult

data class UiNodeActionResult(
    val response: UiNodeActionResponse,
) : CommandResult

data class SmokeTestResult(
    val response: SmokeTestResponse,
) : CommandResult
