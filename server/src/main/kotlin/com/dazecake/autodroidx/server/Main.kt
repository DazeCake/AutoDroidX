package com.dazecake.autodroidx.server

import com.dazecake.autodroidx.server.adb.AdbClient
import com.dazecake.autodroidx.server.command.CommandDispatcher
import com.dazecake.autodroidx.server.command.CommandResultFormatter
import com.dazecake.autodroidx.server.command.CurrentActivityCommand
import com.dazecake.autodroidx.server.command.DeviceInfoCommand
import com.dazecake.autodroidx.server.command.DumpUiCommand
import com.dazecake.autodroidx.server.command.HealthCommand
import com.dazecake.autodroidx.server.command.InputKeyeventCommand
import com.dazecake.autodroidx.server.command.InputTapCommand
import com.dazecake.autodroidx.server.command.InputTextCommand
import com.dazecake.autodroidx.server.command.ListDevicesCommand
import com.dazecake.autodroidx.server.command.ProbeAgentCommand
import com.dazecake.autodroidx.server.command.ScreenshotCommand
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
        ServerOptions.Command.CURRENT_ACTIVITY -> dispatcher.execute(CurrentActivityCommand(options.serial))
        ServerOptions.Command.DUMP_UI -> dispatcher.execute(DumpUiCommand(options.serial))
        ServerOptions.Command.SCREENSHOT -> dispatcher.execute(ScreenshotCommand(options.serial))
        ServerOptions.Command.INPUT_TAP -> dispatcher.execute(
            InputTapCommand(options.serial, options.x!!, options.y!!)
        )
        ServerOptions.Command.INPUT_TEXT -> dispatcher.execute(
            InputTextCommand(options.serial, options.text!!)
        )
        ServerOptions.Command.INPUT_KEYEVENT -> dispatcher.execute(
            InputKeyeventCommand(options.serial, options.keyevent!!)
        )
    }

    println(CommandResultFormatter.format(result))
}
