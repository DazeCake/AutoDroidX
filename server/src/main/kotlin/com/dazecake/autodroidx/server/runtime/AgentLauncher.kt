package com.dazecake.autodroidx.server.runtime

import com.dazecake.autodroidx.server.adb.AdbClient
import com.dazecake.autodroidx.server.protocol.CurrentActivityResponse
import com.dazecake.autodroidx.server.protocol.DeviceInfoResponse
import com.dazecake.autodroidx.server.protocol.DumpUiResponse
import com.dazecake.autodroidx.server.protocol.ForegroundAppResponse
import com.dazecake.autodroidx.server.protocol.HealthResponse
import com.dazecake.autodroidx.server.protocol.InputActionResponse
import com.dazecake.autodroidx.server.protocol.ProbeAgentResponse
import com.dazecake.autodroidx.server.protocol.ProtocolVersion
import com.dazecake.autodroidx.server.protocol.ScreenshotResponse
import com.dazecake.autodroidx.server.protocol.AppControlResponse
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import com.dazecake.autodroidx.server.protocol.SmokeStepResult
import com.dazecake.autodroidx.server.protocol.SmokeTestResponse
import com.dazecake.autodroidx.server.protocol.UiNodeActionResponse
import com.dazecake.autodroidx.server.protocol.WaitForUiTextResponse

class AgentLauncher(
    private val adbClient: AdbClient,
) {
    private val pollIntervalMs: Long = 250

    fun probe(serial: String): ProbeAgentResponse {
        val result = adbClient.shell(
            serial = serial,
            command = "rm -rf /data/local/tmp/oat /data/dalvik-cache/*autodroidx-agent* 2>/dev/null || true; CLASSPATH=/data/local/tmp/autodroidx-agent.jar app_process / com.dazecake.autodroidx.Main --print-metadata"
        )

        val output = result.stdout + result.stderr
        val stages = StructuredLogParser.parse(output)
        val metadata = StructuredLogParser.extractMetadata(stages)

        return ProbeAgentResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            exitCode = result.exitCode,
            metadata = metadata,
            stages = stages,
            rawOutput = output,
        )
    }

    fun deviceInfo(serial: String): DeviceInfoResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request("device_info")
            return ResultFrameParser.parseDeviceInfo(serial, frame)
        }
    }

    fun health(serial: String): HealthResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request("health")
            return ResultFrameParser.parseHealth(serial, frame)
        }
    }

    fun currentActivity(serial: String): CurrentActivityResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request("current_activity")
            return ResultFrameParser.parseCurrentActivity(serial, frame)
        }
    }

    fun dumpUi(serial: String): DumpUiResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request("dump_ui")
            return ResultFrameParser.parseDumpUi(serial, frame)
        }
    }

    fun screenshot(serial: String): ScreenshotResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request("screenshot")
            val metadata = ResultFrameParser.parseScreenshotMetadata(serial, frame)
            val localPath = prepareScreenshotPath(serial)
            val pull = adbClient.pull(serial, metadata.remotePath, localPath.toString())
            require(pull.exitCode == 0) {
                "adb pull failed: ${pull.stderr.joinToString("\n")}"
            }
            runCatching { adbClient.shell(serial, "rm -f ${metadata.remotePath}") }
            return metadata.copy(localPath = localPath.toAbsolutePath().toString())
        }
    }

    fun launchApp(serial: String, packageName: String, activityName: String?): AppControlResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request(
                "launch_app",
                buildJsonObject {
                    put("packageName", packageName)
                    activityName?.let { put("activityName", it) }
                }
            )
            return ResultFrameParser.parseAppControl(serial, frame, "launch_app")
        }
    }

    fun stopApp(serial: String, packageName: String): AppControlResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request(
                "stop_app",
                buildJsonObject {
                    put("packageName", packageName)
                }
            )
            return ResultFrameParser.parseAppControl(serial, frame, "stop_app")
        }
    }

    fun foregroundApp(serial: String): ForegroundAppResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request("foreground_app")
            return ResultFrameParser.parseForegroundApp(serial, frame)
        }
    }

    fun waitForForegroundApp(serial: String, packageName: String, timeoutMs: Long): com.dazecake.autodroidx.server.protocol.WaitForAppResponse {
        val startedAt = System.currentTimeMillis()
        while (true) {
            val foreground = foregroundApp(serial)
            val elapsed = System.currentTimeMillis() - startedAt
            if (foreground.packageName == packageName) {
                return com.dazecake.autodroidx.server.protocol.WaitForAppResponse(
                    protocolVersion = ProtocolVersion.CURRENT,
                    serial = serial,
                    waitType = "foreground_package",
                    matched = true,
                    expectedPackageName = packageName,
                    expectedActivityName = null,
                    timeoutMs = timeoutMs,
                    elapsedMs = elapsed,
                    observedPackageName = foreground.packageName,
                    observedActivityName = foreground.activityName,
                    observedComponentName = foreground.componentName,
                )
            }
            if (elapsed >= timeoutMs) {
                return com.dazecake.autodroidx.server.protocol.WaitForAppResponse(
                    protocolVersion = ProtocolVersion.CURRENT,
                    serial = serial,
                    waitType = "foreground_package",
                    matched = false,
                    expectedPackageName = packageName,
                    expectedActivityName = null,
                    timeoutMs = timeoutMs,
                    elapsedMs = elapsed,
                    observedPackageName = foreground.packageName,
                    observedActivityName = foreground.activityName,
                    observedComponentName = foreground.componentName,
                )
            }
            Thread.sleep(pollIntervalMs)
        }
    }

    fun waitForActivity(serial: String, activityName: String, timeoutMs: Long): com.dazecake.autodroidx.server.protocol.WaitForAppResponse {
        val startedAt = System.currentTimeMillis()
        while (true) {
            val foreground = foregroundApp(serial)
            val elapsed = System.currentTimeMillis() - startedAt
            if (foreground.activityName == activityName) {
                return com.dazecake.autodroidx.server.protocol.WaitForAppResponse(
                    protocolVersion = ProtocolVersion.CURRENT,
                    serial = serial,
                    waitType = "foreground_activity",
                    matched = true,
                    expectedPackageName = null,
                    expectedActivityName = activityName,
                    timeoutMs = timeoutMs,
                    elapsedMs = elapsed,
                    observedPackageName = foreground.packageName,
                    observedActivityName = foreground.activityName,
                    observedComponentName = foreground.componentName,
                )
            }
            if (elapsed >= timeoutMs) {
                return com.dazecake.autodroidx.server.protocol.WaitForAppResponse(
                    protocolVersion = ProtocolVersion.CURRENT,
                    serial = serial,
                    waitType = "foreground_activity",
                    matched = false,
                    expectedPackageName = null,
                    expectedActivityName = activityName,
                    timeoutMs = timeoutMs,
                    elapsedMs = elapsed,
                    observedPackageName = foreground.packageName,
                    observedActivityName = foreground.activityName,
                    observedComponentName = foreground.componentName,
                )
            }
            Thread.sleep(pollIntervalMs)
        }
    }

    fun waitForPackageGone(serial: String, packageName: String, timeoutMs: Long): com.dazecake.autodroidx.server.protocol.WaitForAppResponse {
        val startedAt = System.currentTimeMillis()
        while (true) {
            val foreground = foregroundApp(serial)
            val elapsed = System.currentTimeMillis() - startedAt
            if (foreground.packageName != packageName) {
                return com.dazecake.autodroidx.server.protocol.WaitForAppResponse(
                    protocolVersion = ProtocolVersion.CURRENT,
                    serial = serial,
                    waitType = "package_gone",
                    matched = true,
                    expectedPackageName = packageName,
                    expectedActivityName = null,
                    timeoutMs = timeoutMs,
                    elapsedMs = elapsed,
                    observedPackageName = foreground.packageName,
                    observedActivityName = foreground.activityName,
                    observedComponentName = foreground.componentName,
                )
            }
            if (elapsed >= timeoutMs) {
                return com.dazecake.autodroidx.server.protocol.WaitForAppResponse(
                    protocolVersion = ProtocolVersion.CURRENT,
                    serial = serial,
                    waitType = "package_gone",
                    matched = false,
                    expectedPackageName = packageName,
                    expectedActivityName = null,
                    timeoutMs = timeoutMs,
                    elapsedMs = elapsed,
                    observedPackageName = foreground.packageName,
                    observedActivityName = foreground.activityName,
                    observedComponentName = foreground.componentName,
                )
            }
            Thread.sleep(pollIntervalMs)
        }
    }

    fun waitForUiText(serial: String, text: String, timeoutMs: Long): WaitForUiTextResponse {
        val startedAt = System.currentTimeMillis()
        while (true) {
            val dump = dumpUi(serial)
            val elapsed = System.currentTimeMillis() - startedAt
            val matchCount = dump.xml.countOccurrences(text)
            if (matchCount > 0) {
                return WaitForUiTextResponse(
                    protocolVersion = ProtocolVersion.CURRENT,
                    serial = serial,
                    text = text,
                    matched = true,
                    timeoutMs = timeoutMs,
                    elapsedMs = elapsed,
                    xmlLength = dump.length,
                    matchCount = matchCount,
                )
            }
            if (elapsed >= timeoutMs) {
                return WaitForUiTextResponse(
                    protocolVersion = ProtocolVersion.CURRENT,
                    serial = serial,
                    text = text,
                    matched = false,
                    timeoutMs = timeoutMs,
                    elapsedMs = elapsed,
                    xmlLength = dump.length,
                    matchCount = 0,
                )
            }
            Thread.sleep(pollIntervalMs)
        }
    }

    fun tapUiText(serial: String, text: String, index: Int): UiNodeActionResponse {
        val dump = dumpUi(serial)
        val match = UiDumpParser.findByText(dump.xml, text).getOrNull(index)
            ?: return UiNodeActionResponse(
                protocolVersion = ProtocolVersion.CURRENT,
                serial = serial,
                command = "tap_ui_text",
                selectorType = "text",
                selectorValue = text,
                matched = false,
                index = index,
                x = null,
                y = null,
                bounds = null,
                text = null,
                resourceId = null,
            )
        inputTap(serial, match.bounds.centerX, match.bounds.centerY)
        return UiNodeActionResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            command = "tap_ui_text",
            selectorType = "text",
            selectorValue = text,
            matched = true,
            index = index,
            x = match.bounds.centerX,
            y = match.bounds.centerY,
            bounds = match.bounds.toString(),
            text = match.text,
            resourceId = match.resourceId,
        )
    }

    fun tapUiResourceId(serial: String, resourceId: String, index: Int): UiNodeActionResponse {
        val dump = dumpUi(serial)
        val match = UiDumpParser.findByResourceId(dump.xml, resourceId).getOrNull(index)
            ?: return UiNodeActionResponse(
                protocolVersion = ProtocolVersion.CURRENT,
                serial = serial,
                command = "tap_ui_resource_id",
                selectorType = "resource_id",
                selectorValue = resourceId,
                matched = false,
                index = index,
                x = null,
                y = null,
                bounds = null,
                text = null,
                resourceId = null,
            )
        inputTap(serial, match.bounds.centerX, match.bounds.centerY)
        return UiNodeActionResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            command = "tap_ui_resource_id",
            selectorType = "resource_id",
            selectorValue = resourceId,
            matched = true,
            index = index,
            x = match.bounds.centerX,
            y = match.bounds.centerY,
            bounds = match.bounds.toString(),
            text = match.text,
            resourceId = match.resourceId,
        )
    }

    fun inputTap(serial: String, x: Int, y: Int): InputActionResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request(
                "input_tap",
                buildJsonObject {
                    put("x", x)
                    put("y", y)
                }
            )
            return ResultFrameParser.parseInputAction(serial, frame, "input_tap")
        }
    }

    fun inputSwipe(
        serial: String,
        x1: Int,
        y1: Int,
        x2: Int,
        y2: Int,
        durationMs: Int?,
    ): InputActionResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request(
                "input_swipe",
                buildJsonObject {
                    put("x", x1)
                    put("y", y1)
                    put("x2", x2)
                    put("y2", y2)
                    durationMs?.let { put("durationMs", it) }
                }
            )
            return ResultFrameParser.parseInputAction(serial, frame, "input_swipe")
        }
    }

    fun inputText(serial: String, text: String): InputActionResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request(
                "input_text",
                buildJsonObject {
                    put("text", text)
                }
            )
            return ResultFrameParser.parseInputAction(serial, frame, "input_text")
        }
    }

    fun inputKeyevent(serial: String, keyevent: String): InputActionResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request(
                "input_keyevent",
                buildJsonObject {
                    put("keyevent", keyevent)
                }
            )
            return ResultFrameParser.parseInputAction(serial, frame, "input_keyevent")
        }
    }

    fun smokeSettings(serial: String): SmokeTestResponse {
        val steps = mutableListOf<SmokeStepResult>()

        val launch = runCatching { launchApp(serial, "com.android.settings", null) }
        steps += launch.fold(
            onSuccess = { SmokeStepResult("launch_settings", it.accepted, "package=${it.packageName}") },
            onFailure = { SmokeStepResult("launch_settings", false, it.message ?: it::class.java.simpleName) }
        )
        if (launch.isFailure) {
            return SmokeTestResponse(
                protocolVersion = ProtocolVersion.CURRENT,
                serial = serial,
                success = false,
                scenario = "smoke_settings",
                steps = steps,
            )
        }

        val waitSettings = waitForForegroundApp(serial, "com.android.settings", 5000L)
        steps += SmokeStepResult(
            "wait_settings_foreground",
            waitSettings.matched,
            "observed=${waitSettings.observedComponentName.orEmpty()}",
        )
        if (!waitSettings.matched) {
            return SmokeTestResponse(
                protocolVersion = ProtocolVersion.CURRENT,
                serial = serial,
                success = false,
                scenario = "smoke_settings",
                steps = steps,
            )
        }

        val swipe = runCatching { inputSwipe(serial, 360, 1000, 360, 300, 250) }
        steps += swipe.fold(
            onSuccess = { SmokeStepResult("swipe_settings", it.accepted, it.details.toString()) },
            onFailure = { SmokeStepResult("swipe_settings", false, it.message ?: it::class.java.simpleName) }
        )
        if (swipe.isFailure) {
            return SmokeTestResponse(
                protocolVersion = ProtocolVersion.CURRENT,
                serial = serial,
                success = false,
                scenario = "smoke_settings",
                steps = steps,
            )
        }

        val home = runCatching { inputKeyevent(serial, "3") }
        steps += home.fold(
            onSuccess = { SmokeStepResult("return_home", it.accepted, "keyevent=3") },
            onFailure = { SmokeStepResult("return_home", false, it.message ?: it::class.java.simpleName) }
        )
        if (home.isFailure) {
            return SmokeTestResponse(
                protocolVersion = ProtocolVersion.CURRENT,
                serial = serial,
                success = false,
                scenario = "smoke_settings",
                steps = steps,
            )
        }

        val waitGone = waitForPackageGone(serial, "com.android.settings", 5000L)
        steps += SmokeStepResult(
            "wait_settings_gone",
            waitGone.matched,
            "observed=${waitGone.observedComponentName.orEmpty()}",
        )

        return SmokeTestResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            success = steps.all { it.success },
            scenario = "smoke_settings",
            steps = steps,
        )
    }

    private fun prepareScreenshotPath(serial: String): Path {
        val workingDirectory = Paths.get(System.getProperty("user.dir")).toAbsolutePath().normalize()
        val projectRoot = if (workingDirectory.fileName?.toString() == "server") {
            workingDirectory.parent ?: workingDirectory
        } else {
            workingDirectory
        }
        val directory = projectRoot.resolve(Paths.get("server", "build", "screenshots"))
        Files.createDirectories(directory)
        val timestamp = LocalDateTime.now().format(SCREENSHOT_TIMESTAMP)
        val safeSerial = serial.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return directory.resolve("${safeSerial}-$timestamp.png")
    }

    private companion object {
        val SCREENSHOT_TIMESTAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
    }
}

private fun String.countOccurrences(target: String): Int {
    if (target.isEmpty()) {
        return 0
    }

    var count = 0
    var index = 0
    while (true) {
        index = indexOf(target, index)
        if (index < 0) {
            return count
        }
        count += 1
        index += target.length
    }
}
