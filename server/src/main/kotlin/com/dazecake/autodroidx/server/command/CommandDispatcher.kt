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
        is AccessibilityDiagnoseCommand -> AccessibilityDiagnoseResult(
            AgentLauncher(adbClient).accessibilityDiagnose(resolveSerial(command.serial))
        )
        is AccessibilityAuthorizeCommand -> AccessibilityAuthorizeResult(
            AgentLauncher(adbClient).accessibilityAuthorize(
                serial = resolveSerial(command.serial),
                requestedMode = command.mode,
            )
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
        is SamplePixelCommand -> PixelSampleResult(
            AgentLauncher(adbClient).samplePixel(
                resolveSerial(command.serial),
                command.x,
                command.y,
            )
        )
        is SampleRegionCommand -> RegionSampleResult(
            AgentLauncher(adbClient).sampleRegion(
                serial = resolveSerial(command.serial),
                x = command.x,
                y = command.y,
                x2 = command.x2,
                y2 = command.y2,
            )
        )
        is StreamStartCommand -> StreamSessionResult(
            AgentLauncher(adbClient).streamStart(
                serial = resolveSerial(command.serial),
                intervalMs = command.intervalMs,
            )
        )
        is StreamStatusCommand -> StreamSessionResult(
            AgentLauncher(adbClient).streamStatus(resolveSerial(command.serial))
        )
        is StreamStopCommand -> StreamSessionResult(
            AgentLauncher(adbClient).streamStop(resolveSerial(command.serial))
        )
        is StreamRecentCommand -> StreamRecentFramesResult(
            AgentLauncher(adbClient).streamRecent(
                serial = resolveSerial(command.serial),
                limit = command.limit,
            )
        )
        is ScriptListCommand -> ScriptListResult(
            AgentLauncher(adbClient).scriptList(resolveSerial(command.serial))
        )
        is ScriptStatusCommand -> ScriptStatusResult(
            AgentLauncher(adbClient).scriptStatus(
                serial = resolveSerial(command.serial),
                id = command.id,
            )
        )
        is ScriptRegisterCommand -> ScriptListResult(
            AgentLauncher(adbClient).scriptRegister(
                serial = resolveSerial(command.serial),
                id = command.id,
                entryPath = command.entryPath,
                engine = command.engine,
                autoStart = command.autoStart,
            )
        )
        is ScriptUploadCommand -> ScriptUploadResult(
            AgentLauncher(adbClient).scriptUpload(
                serial = resolveSerial(command.serial),
                localPath = command.localPath,
                remoteDir = command.remoteDir,
                entryRelative = command.entryRelative,
            )
        )
        is ScriptLoadCommand -> ScriptListResult(
            AgentLauncher(adbClient).scriptLoad(
                serial = resolveSerial(command.serial),
                id = command.id,
            )
        )
        is ScriptStartCommand -> ScriptListResult(
            AgentLauncher(adbClient).scriptStart(
                serial = resolveSerial(command.serial),
                id = command.id,
            )
        )
        is ScriptCancelCommand -> ScriptListResult(
            AgentLauncher(adbClient).scriptCancel(
                serial = resolveSerial(command.serial),
                id = command.id,
            )
        )
        is ScriptDisposeCommand -> ScriptListResult(
            AgentLauncher(adbClient).scriptDispose(
                serial = resolveSerial(command.serial),
                id = command.id,
            )
        )
        is ScriptUpdateCommand -> ScriptListResult(
            AgentLauncher(adbClient).scriptUpdate(
                serial = resolveSerial(command.serial),
                id = command.id,
                state = command.state,
                detail = command.detail,
            )
        )
        is PluginListCommand -> PluginListResult(
            AgentLauncher(adbClient).pluginList(resolveSerial(command.serial))
        )
        is PluginRegisterCommand -> PluginListResult(
            AgentLauncher(adbClient).pluginRegister(
                serial = resolveSerial(command.serial),
                id = command.id,
                type = command.type,
                capabilityMetadata = command.capabilityMetadata,
            )
        )
        is PluginSetEnabledCommand -> PluginListResult(
            AgentLauncher(adbClient).pluginSetEnabled(
                serial = resolveSerial(command.serial),
                id = command.id,
                enabled = command.enabled,
                detail = command.detail,
            )
        )
        is FindColorCommand -> ColorSearchResult(
            AgentLauncher(adbClient).findColor(
                serial = resolveSerial(command.serial),
                targetHex = command.text,
                tolerance = command.tolerance,
                x = command.x,
                y = command.y,
                x2 = command.x2,
                y2 = command.y2,
            )
        )
        is WaitPixelCommand -> WaitPixelResult(
            AgentLauncher(adbClient).waitPixel(
                serial = resolveSerial(command.serial),
                targetHex = command.text,
                tolerance = command.tolerance,
                x = command.x,
                y = command.y,
                timeoutMs = command.timeoutMs,
                pollMs = command.intervalMs,
                strategy = command.mode,
            )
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
            AgentLauncher(adbClient).inputTap(
                resolveSerial(command.serial),
                command.x,
                command.y,
                command.provider,
            )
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
        is SmokeLauncherCommand -> SmokeTestResult(
            AgentLauncher(adbClient).smokeLauncher(resolveSerial(command.serial))
        )
        is SmokeTestAppCommand -> SmokeTestResult(
            AgentLauncher(adbClient).smokeTestApp(resolveSerial(command.serial))
        )
        is BenchmarkColorReactionCommand -> BenchmarkColorReactionResult(
            AgentLauncher(adbClient).benchmarkColorReaction(
                serial = resolveSerial(command.serial),
                rounds = command.rounds,
                intervalMs = command.intervalMs,
                timeoutMs = command.timeoutMs,
                tolerance = command.tolerance,
                mode = command.mode,
                provider = command.provider,
                atomicWait = command.atomicWait,
            )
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
