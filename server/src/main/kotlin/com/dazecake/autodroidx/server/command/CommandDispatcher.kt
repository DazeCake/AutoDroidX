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
        is LaunchAppCommand -> AppControlResult(
            AgentLauncher(adbClient).launchApp(
                resolveSerial(command.serial),
                command.packageName,
                command.activityName,
            )
        )
        is StopAppCommand -> AppControlResult(
            AgentLauncher(adbClient).stopApp(resolveSerial(command.serial), command.packageName)
        )
        is ForegroundAppCommand -> ForegroundAppResult(
            AgentLauncher(adbClient).foregroundApp(resolveSerial(command.serial))
        )
        is WaitForForegroundAppCommand -> WaitForAppResult(
            AgentLauncher(adbClient).waitForForegroundApp(
                resolveSerial(command.serial),
                command.packageName,
                command.timeoutMs,
            )
        )
        is WaitForActivityCommand -> WaitForAppResult(
            AgentLauncher(adbClient).waitForActivity(
                resolveSerial(command.serial),
                command.activityName,
                command.timeoutMs,
            )
        )
        is WaitForPackageGoneCommand -> WaitForAppResult(
            AgentLauncher(adbClient).waitForPackageGone(
                resolveSerial(command.serial),
                command.packageName,
                command.timeoutMs,
            )
        )
        is WaitForUiTextCommand -> WaitForUiTextResult(
            AgentLauncher(adbClient).waitForUiText(
                resolveSerial(command.serial),
                command.text,
                command.timeoutMs,
            )
        )
        is TapUiTextCommand -> UiNodeActionResult(
            AgentLauncher(adbClient).tapUiText(
                resolveSerial(command.serial),
                command.text,
                command.index,
            )
        )
        is TapUiResourceIdCommand -> UiNodeActionResult(
            AgentLauncher(adbClient).tapUiResourceId(
                resolveSerial(command.serial),
                command.resourceId,
                command.index,
            )
        )
        is InputTapCommand -> InputActionResult(
            AgentLauncher(adbClient).inputTap(resolveSerial(command.serial), command.x, command.y)
        )
        is InputSwipeCommand -> InputActionResult(
            AgentLauncher(adbClient).inputSwipe(
                resolveSerial(command.serial),
                command.x1,
                command.y1,
                command.x2,
                command.y2,
                command.durationMs,
            )
        )
        is InputTextCommand -> InputActionResult(
            AgentLauncher(adbClient).inputText(resolveSerial(command.serial), command.text)
        )
        is InputKeyeventCommand -> InputActionResult(
            AgentLauncher(adbClient).inputKeyevent(resolveSerial(command.serial), command.keyevent)
        )
        is BackCommand -> InputActionResult(
            AgentLauncher(adbClient).inputKeyevent(resolveSerial(command.serial), "4")
        )
        is HomeCommand -> InputActionResult(
            AgentLauncher(adbClient).inputKeyevent(resolveSerial(command.serial), "3")
        )
        is RecentAppsCommand -> InputActionResult(
            AgentLauncher(adbClient).inputKeyevent(resolveSerial(command.serial), "187")
        )
        is SmokeSettingsCommand -> SmokeTestResult(
            AgentLauncher(adbClient).smokeSettings(resolveSerial(command.serial))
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
