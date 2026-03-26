package com.dazecake.autodroidx.server.command

import com.dazecake.autodroidx.server.adb.AdbClient
import com.dazecake.autodroidx.server.runtime.AgentLauncher

class CommandDispatcher(
    private val adbClient: AdbClient,
) {
    fun execute(command: ServerCommand): CommandResult = when (command) {
        ListDevicesCommand -> ListDevicesResult(adbClient.listDevices())
        is ProbeAgentCommand -> ProbeAgentResult(
            AgentLauncher(adbClient).probe(resolveSerial(command.serial))
        )
        is DeviceInfoCommand -> DeviceInfoResult(
            AgentLauncher(adbClient).deviceInfo(resolveSerial(command.serial))
        )
        is HealthCommand -> HealthResult(
            AgentLauncher(adbClient).health(resolveSerial(command.serial))
        )
        is CurrentActivityCommand -> CurrentActivityResult(
            AgentLauncher(adbClient).currentActivity(resolveSerial(command.serial))
        )
        is DumpUiCommand -> DumpUiResult(
            AgentLauncher(adbClient).dumpUi(resolveSerial(command.serial))
        )
        is ScreenshotCommand -> ScreenshotResult(
            AgentLauncher(adbClient).screenshot(resolveSerial(command.serial))
        )
        is InputTapCommand -> InputActionResult(
            AgentLauncher(adbClient).inputTap(resolveSerial(command.serial), command.x, command.y)
        )
        is InputTextCommand -> InputActionResult(
            AgentLauncher(adbClient).inputText(resolveSerial(command.serial), command.text)
        )
        is InputKeyeventCommand -> InputActionResult(
            AgentLauncher(adbClient).inputKeyevent(resolveSerial(command.serial), command.keyevent)
        )
    }

    private fun resolveSerial(explicitSerial: String?): String {
        if (!explicitSerial.isNullOrBlank()) {
            return explicitSerial
        }

        val onlineDevices = adbClient.listDevices().filter { it.state == "device" }
        require(onlineDevices.isNotEmpty()) { "No online adb devices found." }
        require(onlineDevices.size == 1) {
            "Multiple online adb devices found. Use --serial to select one."
        }
        return onlineDevices.first().serial
    }
}
