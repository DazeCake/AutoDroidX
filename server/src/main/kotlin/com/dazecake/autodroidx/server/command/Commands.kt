package com.dazecake.autodroidx.server.command

import com.dazecake.autodroidx.server.adb.AdbDevice
import com.dazecake.autodroidx.server.protocol.CurrentActivityResponse
import com.dazecake.autodroidx.server.protocol.AppControlResponse
import com.dazecake.autodroidx.server.protocol.BenchmarkColorReactionResponse
import com.dazecake.autodroidx.server.protocol.ColorSearchResponse
import com.dazecake.autodroidx.server.protocol.DeviceInfoResponse
import com.dazecake.autodroidx.server.protocol.DumpUiResponse
import com.dazecake.autodroidx.server.protocol.ForegroundAppResponse
import com.dazecake.autodroidx.server.protocol.HealthResponse
import com.dazecake.autodroidx.server.protocol.InputActionResponse
import com.dazecake.autodroidx.server.protocol.PixelSampleResponse
import com.dazecake.autodroidx.server.protocol.ProbeAgentResponse
import com.dazecake.autodroidx.server.protocol.RegionSampleResponse
import com.dazecake.autodroidx.server.protocol.ScreenshotResponse
import com.dazecake.autodroidx.server.protocol.ScriptListResponse
import com.dazecake.autodroidx.server.protocol.SmokeTestResponse
import com.dazecake.autodroidx.server.protocol.ScriptStatusResponse
import com.dazecake.autodroidx.server.protocol.StreamSessionResponse
import com.dazecake.autodroidx.server.protocol.StreamRecentFramesResponse
import com.dazecake.autodroidx.server.protocol.UiNodeActionResponse
import com.dazecake.autodroidx.server.protocol.WaitPixelResponse
import com.dazecake.autodroidx.server.protocol.WaitForAppResponse
import com.dazecake.autodroidx.server.protocol.WaitForUiTextResponse
import com.dazecake.autodroidx.server.protocol.PluginListResponse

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

data class AccessibilityDiagnoseCommand(
    val serial: String?,
) : ServerCommand

data class AccessibilityAuthorizeCommand(
    val serial: String?,
    val mode: String,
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

data class SamplePixelCommand(
    val serial: String?,
    val x: Int,
    val y: Int,
) : ServerCommand

data class FindColorCommand(
    val serial: String?,
    val text: String,
    val tolerance: Int,
    val x: Int?,
    val y: Int?,
    val x2: Int?,
    val y2: Int?,
) : ServerCommand

data class WaitPixelCommand(
    val serial: String?,
    val text: String,
    val tolerance: Int,
    val x: Int,
    val y: Int,
    val timeoutMs: Long?,
    val intervalMs: Int?,
    val mode: String?,
) : ServerCommand

data class SampleRegionCommand(
    val serial: String?,
    val x: Int,
    val y: Int,
    val x2: Int,
    val y2: Int,
) : ServerCommand

data class StreamStartCommand(
    val serial: String?,
    val intervalMs: Int?,
) : ServerCommand

data class StreamStatusCommand(
    val serial: String?,
) : ServerCommand

data class StreamStopCommand(
    val serial: String?,
) : ServerCommand

data class StreamRecentCommand(
    val serial: String?,
    val limit: Int?,
) : ServerCommand

data class ScriptListCommand(
    val serial: String?,
) : ServerCommand

data class ScriptStatusCommand(
    val serial: String?,
    val id: String,
) : ServerCommand

data class ScriptRegisterCommand(
    val serial: String?,
    val id: String,
    val entryPath: String,
    val engine: String?,
    val autoStart: Boolean?,
) : ServerCommand

data class ScriptUploadCommand(
    val serial: String?,
    val localPath: String,
    val remoteDir: String?,
    val entryRelative: String?,
) : ServerCommand

data class ScriptLoadCommand(
    val serial: String?,
    val id: String,
) : ServerCommand

data class ScriptStartCommand(
    val serial: String?,
    val id: String,
) : ServerCommand

data class ScriptCancelCommand(
    val serial: String?,
    val id: String,
) : ServerCommand

data class ScriptDisposeCommand(
    val serial: String?,
    val id: String,
) : ServerCommand

data class ScriptUpdateCommand(
    val serial: String?,
    val id: String,
    val state: String,
    val detail: String?,
) : ServerCommand

data class PluginListCommand(
    val serial: String?,
) : ServerCommand

data class PluginRegisterCommand(
    val serial: String?,
    val id: String,
    val type: String,
    val capabilityMetadata: List<String>,
) : ServerCommand

data class PluginSetEnabledCommand(
    val serial: String?,
    val id: String,
    val enabled: Boolean,
    val detail: String?,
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
    val provider: String?,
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

data class SmokeLauncherCommand(
    val serial: String?,
) : ServerCommand

data class SmokeTestAppCommand(
    val serial: String?,
) : ServerCommand

data class BenchmarkColorReactionCommand(
    val serial: String?,
    val rounds: Int?,
    val intervalMs: Int?,
    val timeoutMs: Long?,
    val tolerance: Int?,
    val mode: String?,
    val provider: String?,
    val atomicWait: String?,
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

data class AccessibilityDiagnoseResult(
    val response: AccessibilityDiagnoseResponse,
) : CommandResult

data class AccessibilityAuthorizeResult(
    val response: AccessibilityAuthorizeResponse,
) : CommandResult

data class AccessibilityDiagnoseResponse(
    val serial: String,
    val serviceId: String,
    val installed: Boolean,
    val configuredEnabled: Boolean,
    val dumpsysEnabled: Boolean,
    val binding: Boolean,
    val bound: Boolean,
    val settingsAccessibilityEnabled: Boolean,
    val enabledServicesRaw: String,
    val runtimeProviders: List<AccessibilityDiagnoseProviderState>,
)

data class AccessibilityDiagnoseProviderState(
    val name: String,
    val enabled: Boolean,
    val detail: String?,
)

data class AccessibilityAuthorizeResponse(
    val serial: String,
    val requestedMode: String,
    val effectiveMode: String,
    val rootAvailable: Boolean,
    val configureSucceeded: Boolean,
    val recoveryAttempted: Boolean,
    val recoverySucceeded: Boolean,
    val diagnose: AccessibilityDiagnoseResponse,
)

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

data class PixelSampleResult(
    val response: PixelSampleResponse,
) : CommandResult

data class ColorSearchResult(
    val response: ColorSearchResponse,
) : CommandResult

data class WaitPixelResult(
    val response: WaitPixelResponse,
) : CommandResult

data class RegionSampleResult(
    val response: RegionSampleResponse,
) : CommandResult

data class StreamSessionResult(
    val response: StreamSessionResponse,
) : CommandResult

data class StreamRecentFramesResult(
    val response: StreamRecentFramesResponse,
) : CommandResult

data class ScriptListResult(
    val response: ScriptListResponse,
) : CommandResult

data class ScriptStatusResult(
    val response: ScriptStatusResponse,
) : CommandResult

data class ScriptUploadResult(
    val response: ScriptUploadResponse,
) : CommandResult

data class ScriptUploadResponse(
    val serial: String,
    val localPath: String,
    val remoteDir: String,
    val remotePath: String,
    val remoteEntryPath: String,
    val pushedType: String,
    val entryRelative: String?,
) 

data class PluginListResult(
    val response: PluginListResponse,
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

data class BenchmarkColorReactionResult(
    val response: BenchmarkColorReactionResponse,
) : CommandResult
