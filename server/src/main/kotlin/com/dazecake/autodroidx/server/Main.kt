package com.dazecake.autodroidx.server

import com.dazecake.autodroidx.server.adb.AdbClient
import com.dazecake.autodroidx.server.command.CommandDispatcher
import com.dazecake.autodroidx.server.command.CommandResultFormatter
import com.dazecake.autodroidx.server.command.CurrentActivityCommand
import com.dazecake.autodroidx.server.command.DeviceInfoCommand
import com.dazecake.autodroidx.server.command.DumpUiCommand
import com.dazecake.autodroidx.server.command.FindColorCommand
import com.dazecake.autodroidx.server.command.ForegroundAppCommand
import com.dazecake.autodroidx.server.command.HealthCommand
import com.dazecake.autodroidx.server.command.AccessibilityDiagnoseCommand
import com.dazecake.autodroidx.server.command.AccessibilityAuthorizeCommand
import com.dazecake.autodroidx.server.command.InputKeyeventCommand
import com.dazecake.autodroidx.server.command.InputSwipeCommand
import com.dazecake.autodroidx.server.command.InputTapCommand
import com.dazecake.autodroidx.server.command.InputTextCommand
import com.dazecake.autodroidx.server.command.LaunchAppCommand
import com.dazecake.autodroidx.server.command.ListDevicesCommand
import com.dazecake.autodroidx.server.command.SamplePixelCommand
import com.dazecake.autodroidx.server.command.SampleRegionCommand
import com.dazecake.autodroidx.server.command.WaitPixelCommand
import com.dazecake.autodroidx.server.command.BackCommand
import com.dazecake.autodroidx.server.command.HomeCommand
import com.dazecake.autodroidx.server.command.ProbeAgentCommand
import com.dazecake.autodroidx.server.command.RecentAppsCommand
import com.dazecake.autodroidx.server.command.ScriptListCommand
import com.dazecake.autodroidx.server.command.ScriptStatusCommand
import com.dazecake.autodroidx.server.command.ScriptLoadCommand
import com.dazecake.autodroidx.server.command.ScriptRegisterCommand
import com.dazecake.autodroidx.server.command.ScriptUploadCommand
import com.dazecake.autodroidx.server.command.ScriptStartCommand
import com.dazecake.autodroidx.server.command.ScriptCancelCommand
import com.dazecake.autodroidx.server.command.ScriptDisposeCommand
import com.dazecake.autodroidx.server.command.ScriptUpdateCommand
import com.dazecake.autodroidx.server.command.ScreenshotCommand
import com.dazecake.autodroidx.server.command.SmokeLauncherCommand
import com.dazecake.autodroidx.server.command.SmokeSettingsCommand
import com.dazecake.autodroidx.server.command.SmokeTestAppCommand
import com.dazecake.autodroidx.server.command.BenchmarkColorReactionCommand
import com.dazecake.autodroidx.server.command.SmokeTestResult
import kotlin.system.exitProcess
import com.dazecake.autodroidx.server.command.StopAppCommand
import com.dazecake.autodroidx.server.command.StreamStartCommand
import com.dazecake.autodroidx.server.command.StreamRecentCommand
import com.dazecake.autodroidx.server.command.StreamStatusCommand
import com.dazecake.autodroidx.server.command.StreamStopCommand
import com.dazecake.autodroidx.server.command.TapUiResourceIdCommand
import com.dazecake.autodroidx.server.command.TapUiTextCommand
import com.dazecake.autodroidx.server.command.PluginListCommand
import com.dazecake.autodroidx.server.command.PluginRegisterCommand
import com.dazecake.autodroidx.server.command.PluginSetEnabledCommand
import com.dazecake.autodroidx.server.command.WaitForActivityCommand
import com.dazecake.autodroidx.server.command.WaitForForegroundAppCommand
import com.dazecake.autodroidx.server.command.WaitForPackageGoneCommand
import com.dazecake.autodroidx.server.command.WaitForUiTextCommand
import com.dazecake.autodroidx.server.runtime.ServerOptions

fun main(args: Array<String>) {
    val options = ServerOptions.parse(args)
    val adbClient = AdbClient()
    val dispatcher = CommandDispatcher(adbClient)

    val result = when (options.command) {
        ServerOptions.Command.LIST_DEVICES -> dispatcher.execute(ListDevicesCommand)
        ServerOptions.Command.PROBE -> dispatcher.execute(ProbeAgentCommand(options.serial))
        ServerOptions.Command.DEVICE_INFO -> dispatcher.execute(DeviceInfoCommand(options.serial))
        ServerOptions.Command.HEALTH -> dispatcher.execute(HealthCommand(options.serial))
        ServerOptions.Command.ACCESSIBILITY_DIAGNOSE -> dispatcher.execute(AccessibilityDiagnoseCommand(options.serial))
        ServerOptions.Command.ACCESSIBILITY_AUTHORIZE -> dispatcher.execute(
            AccessibilityAuthorizeCommand(options.serial, options.mode ?: "auto")
        )
        ServerOptions.Command.CURRENT_ACTIVITY -> dispatcher.execute(CurrentActivityCommand(options.serial))
        ServerOptions.Command.DUMP_UI -> dispatcher.execute(DumpUiCommand(options.serial))
        ServerOptions.Command.SCREENSHOT -> dispatcher.execute(ScreenshotCommand(options.serial))
        ServerOptions.Command.SAMPLE_PIXEL -> dispatcher.execute(
            SamplePixelCommand(options.serial, options.x!!, options.y!!)
        )
        ServerOptions.Command.SAMPLE_REGION -> dispatcher.execute(
            SampleRegionCommand(options.serial, options.x!!, options.y!!, options.x2!!, options.y2!!)
        )
        ServerOptions.Command.WAIT_PIXEL -> dispatcher.execute(
            WaitPixelCommand(
                serial = options.serial,
                text = options.text!!,
                tolerance = options.tolerance ?: 18,
                x = options.x!!,
                y = options.y!!,
                timeoutMs = options.timeoutMs,
                intervalMs = options.intervalMs,
                mode = options.mode,
            )
        )
        ServerOptions.Command.STREAM_START -> dispatcher.execute(
            StreamStartCommand(options.serial, options.intervalMs)
        )
        ServerOptions.Command.STREAM_STATUS -> dispatcher.execute(
            StreamStatusCommand(options.serial)
        )
        ServerOptions.Command.STREAM_STOP -> dispatcher.execute(
            StreamStopCommand(options.serial)
        )
        ServerOptions.Command.STREAM_RECENT -> dispatcher.execute(
            StreamRecentCommand(options.serial, options.limit)
        )
        ServerOptions.Command.SCRIPT_LIST -> dispatcher.execute(
            ScriptListCommand(options.serial)
        )
        ServerOptions.Command.SCRIPT_STATUS -> dispatcher.execute(
            ScriptStatusCommand(
                serial = options.serial,
                id = options.id!!,
            )
        )
        ServerOptions.Command.SCRIPT_REGISTER -> dispatcher.execute(
            ScriptRegisterCommand(
                serial = options.serial,
                id = options.id!!,
                entryPath = options.entryPath!!,
                engine = options.engine,
                autoStart = options.enabled,
            )
        )
        ServerOptions.Command.SCRIPT_UPLOAD -> dispatcher.execute(
            ScriptUploadCommand(
                serial = options.serial,
                localPath = options.localPath!!,
                remoteDir = options.remoteDir,
                entryRelative = options.entryRelative,
            )
        )
        ServerOptions.Command.SCRIPT_LOAD -> dispatcher.execute(
            ScriptLoadCommand(
                serial = options.serial,
                id = options.id!!,
            )
        )
        ServerOptions.Command.SCRIPT_START -> dispatcher.execute(
            ScriptStartCommand(
                serial = options.serial,
                id = options.id!!,
            )
        )
        ServerOptions.Command.SCRIPT_CANCEL -> dispatcher.execute(
            ScriptCancelCommand(
                serial = options.serial,
                id = options.id!!,
            )
        )
        ServerOptions.Command.SCRIPT_DISPOSE -> dispatcher.execute(
            ScriptDisposeCommand(
                serial = options.serial,
                id = options.id!!,
            )
        )
        ServerOptions.Command.SCRIPT_UPDATE -> dispatcher.execute(
            ScriptUpdateCommand(
                serial = options.serial,
                id = options.id!!,
                state = options.state!!,
                detail = options.detail,
            )
        )
        ServerOptions.Command.PLUGIN_LIST -> dispatcher.execute(
            PluginListCommand(options.serial)
        )
        ServerOptions.Command.PLUGIN_REGISTER -> dispatcher.execute(
            PluginRegisterCommand(
                serial = options.serial,
                id = options.id!!,
                type = options.type!!,
                capabilityMetadata = options.capabilityMetadata,
            )
        )
        ServerOptions.Command.PLUGIN_SET_ENABLED -> dispatcher.execute(
            PluginSetEnabledCommand(
                serial = options.serial,
                id = options.id!!,
                enabled = options.enabled ?: false,
                detail = options.detail,
            )
        )
        ServerOptions.Command.FIND_COLOR -> dispatcher.execute(
            FindColorCommand(
                serial = options.serial,
                text = options.text!!,
                tolerance = options.tolerance ?: 18,
                x = options.x,
                y = options.y,
                x2 = options.x2,
                y2 = options.y2,
            )
        )
        ServerOptions.Command.LAUNCH_APP -> dispatcher.execute(
            LaunchAppCommand(options.serial, options.packageName!!, options.activityName)
        )
        ServerOptions.Command.STOP_APP -> dispatcher.execute(
            StopAppCommand(options.serial, options.packageName!!)
        )
        ServerOptions.Command.FOREGROUND_APP -> dispatcher.execute(
            ForegroundAppCommand(options.serial)
        )
        ServerOptions.Command.WAIT_FOR_FOREGROUND_APP -> dispatcher.execute(
            WaitForForegroundAppCommand(options.serial, options.packageName!!, options.timeoutMs ?: 5000L)
        )
        ServerOptions.Command.WAIT_FOR_ACTIVITY -> dispatcher.execute(
            WaitForActivityCommand(options.serial, options.activityName!!, options.timeoutMs ?: 5000L)
        )
        ServerOptions.Command.WAIT_FOR_PACKAGE_GONE -> dispatcher.execute(
            WaitForPackageGoneCommand(options.serial, options.packageName!!, options.timeoutMs ?: 5000L)
        )
        ServerOptions.Command.WAIT_FOR_UI_TEXT -> dispatcher.execute(
            WaitForUiTextCommand(options.serial, options.text!!, options.timeoutMs ?: 5000L)
        )
        ServerOptions.Command.TAP_UI_TEXT -> dispatcher.execute(
            TapUiTextCommand(options.serial, options.text!!, options.index ?: 0)
        )
        ServerOptions.Command.TAP_UI_RESOURCE_ID -> dispatcher.execute(
            TapUiResourceIdCommand(options.serial, options.resourceId!!, options.index ?: 0)
        )
        ServerOptions.Command.SMOKE_SETTINGS -> dispatcher.execute(
            SmokeSettingsCommand(options.serial)
        )
        ServerOptions.Command.SMOKE_LAUNCHER -> dispatcher.execute(
            SmokeLauncherCommand(options.serial)
        )
        ServerOptions.Command.SMOKE_TEST_APP -> dispatcher.execute(
            SmokeTestAppCommand(options.serial)
        )
        ServerOptions.Command.BENCHMARK_COLOR_REACTION -> dispatcher.execute(
            BenchmarkColorReactionCommand(
                serial = options.serial,
                rounds = options.rounds,
                intervalMs = options.intervalMs,
                timeoutMs = options.timeoutMs,
                tolerance = options.tolerance,
                mode = options.mode,
                provider = options.provider,
                atomicWait = options.atomicWait,
            )
        )
        ServerOptions.Command.INPUT_TAP -> dispatcher.execute(
            InputTapCommand(options.serial, options.x!!, options.y!!, options.provider)
        )
        ServerOptions.Command.INPUT_SWIPE -> dispatcher.execute(
            InputSwipeCommand(options.serial, options.x!!, options.y!!, options.x2!!, options.y2!!, options.durationMs)
        )
        ServerOptions.Command.INPUT_TEXT -> dispatcher.execute(
            InputTextCommand(options.serial, options.text!!)
        )
        ServerOptions.Command.INPUT_KEYEVENT -> dispatcher.execute(
            InputKeyeventCommand(options.serial, options.keyevent!!)
        )
        ServerOptions.Command.BACK -> dispatcher.execute(BackCommand(options.serial))
        ServerOptions.Command.HOME -> dispatcher.execute(HomeCommand(options.serial))
        ServerOptions.Command.RECENT_APPS -> dispatcher.execute(RecentAppsCommand(options.serial))
    }

    println(CommandResultFormatter.format(result))

    if (result is SmokeTestResult && !result.response.success) {
        exitProcess(1)
    }
}
