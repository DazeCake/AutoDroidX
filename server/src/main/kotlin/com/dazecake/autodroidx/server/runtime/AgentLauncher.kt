package com.dazecake.autodroidx.server.runtime

import com.dazecake.autodroidx.server.adb.AdbClient
import com.dazecake.autodroidx.server.protocol.CurrentActivityResponse
import com.dazecake.autodroidx.server.protocol.DeviceInfoResponse
import com.dazecake.autodroidx.server.protocol.DumpUiResponse
import com.dazecake.autodroidx.server.protocol.ForegroundAppResponse
import com.dazecake.autodroidx.server.protocol.HealthResponse
import com.dazecake.autodroidx.server.protocol.InputActionResponse
import com.dazecake.autodroidx.server.protocol.BenchmarkColorReactionResponse
import com.dazecake.autodroidx.server.protocol.BenchmarkColorReactionRoundResponse
import com.dazecake.autodroidx.server.protocol.ColorSearchResponse
import com.dazecake.autodroidx.server.protocol.PixelSampleResponse
import com.dazecake.autodroidx.server.protocol.RegionSampleResponse
import com.dazecake.autodroidx.server.protocol.ProbeAgentResponse
import com.dazecake.autodroidx.server.protocol.ProtocolVersion
import com.dazecake.autodroidx.server.protocol.ScreenshotResponse
import com.dazecake.autodroidx.server.protocol.AppControlResponse
import com.dazecake.autodroidx.server.protocol.StreamSessionResponse
import com.dazecake.autodroidx.server.protocol.StreamRecentFramesResponse
import com.dazecake.autodroidx.server.command.AccessibilityDiagnoseProviderState
import com.dazecake.autodroidx.server.command.AccessibilityDiagnoseResponse
import com.dazecake.autodroidx.server.command.AccessibilityAuthorizeResponse
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
    private val accessibilityServiceId =
        "com.dazecake.autodroidx/com.dazecake.autodroidx.runtime.accessibility.AdxAccessibilityService"
    private val wakeReceiver = "com.dazecake.autodroidx/.runtime.AgentWakeReceiver"
    private val bootstrapActivity = "com.dazecake.autodroidx/.runtime.BootstrapActivity"

    fun probe(serial: String): ProbeAgentResponse {
        adbClient.ensureAgentArtifact(serial)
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

    fun accessibilityDiagnose(serial: String): AccessibilityDiagnoseResponse {
        val health = runCatching { health(serial) }.getOrNull()
        val enabledServicesRaw = adbClient
            .shell(serial, "settings get secure enabled_accessibility_services")
            .stdout
            .joinToString("\n")
            .trim()
        val accessibilityEnabledRaw = adbClient
            .shell(serial, "settings get secure accessibility_enabled")
            .stdout
            .joinToString("\n")
            .trim()
        val dumpsys = adbClient
            .shell(serial, "dumpsys accessibility", timeoutSeconds = 30)
            .stdout
            .joinToString("\n")
        val packageDump = adbClient
            .shell(serial, "dumpsys package com.dazecake.autodroidx | grep -n -A12 -B4 AdxAccessibilityService || true", timeoutSeconds = 30)
            .stdout
            .joinToString("\n")
        val bindingSection = dumpsys.extractSection("binding services:", "bound services:{")
        val boundSection = dumpsys.extractSection("bound services:{", "\n\n")
        val packageName = accessibilityServiceId.substringBefore('/')

        return AccessibilityDiagnoseResponse(
            serial = serial,
            serviceId = accessibilityServiceId,
            installed = packageDump.contains("AdxAccessibilityService"),
            configuredEnabled = enabledServicesRaw.split(':').any {
                it.equals(accessibilityServiceId, ignoreCase = true)
            },
            dumpsysEnabled = dumpsys.contains(accessibilityServiceId),
            binding = bindingSection.contains(accessibilityServiceId, ignoreCase = true),
            bound = boundSection.contains("packageName=$packageName", ignoreCase = true) ||
                boundSection.contains(accessibilityServiceId, ignoreCase = true),
            settingsAccessibilityEnabled = accessibilityEnabledRaw == "1",
            enabledServicesRaw = enabledServicesRaw,
            runtimeProviders = health?.runtimeProviders?.map {
                AccessibilityDiagnoseProviderState(
                    name = it.name,
                    enabled = it.enabled,
                    detail = it.detail,
                )
            }.orEmpty(),
        )
    }

    fun accessibilityAuthorize(serial: String, requestedMode: String): AccessibilityAuthorizeResponse {
        val rootAvailable = isRootAvailable(serial)
        val effectiveMode = when (requestedMode) {
            "root" -> {
                require(rootAvailable) { "Requested root mode, but su is unavailable on device $serial" }
                "root"
            }
            "shell" -> "shell"
            else -> if (rootAvailable) "root" else "shell"
        }

        val configureSucceeded = when (effectiveMode) {
            "root" -> authorizeAccessibilityWithRoot(serial)
            else -> authorizeAccessibilityWithShell(serial)
        }
        val initialDiagnose = accessibilityDiagnose(serial)
        val recoveryAttempted = configureSucceeded && shouldAttemptAccessibilityRecovery(initialDiagnose)
        val recoverySucceeded = if (recoveryAttempted) {
            val resetSucceeded = when (effectiveMode) {
                "root" -> resetAccessibilityPackageWithRoot(serial)
                else -> resetAccessibilityPackageWithShell(serial)
            }
            val reconfigureSucceeded = if (resetSucceeded) {
                when (effectiveMode) {
                    "root" -> authorizeAccessibilityWithRoot(serial)
                    else -> authorizeAccessibilityWithShell(serial)
                }
            } else {
                false
            }
            resetSucceeded && reconfigureSucceeded
        } else {
            false
        }
        val diagnose = if (recoveryAttempted) accessibilityDiagnose(serial) else initialDiagnose
        return AccessibilityAuthorizeResponse(
            serial = serial,
            requestedMode = requestedMode,
            effectiveMode = effectiveMode,
            rootAvailable = rootAvailable,
            configureSucceeded = configureSucceeded,
            recoveryAttempted = recoveryAttempted,
            recoverySucceeded = recoverySucceeded,
            diagnose = diagnose,
        )
    }

    private fun isRootAvailable(serial: String): Boolean {
        val result = adbClient.shell(serial, "su -c id || true")
        return result.exitCode == 0 && result.stdout.joinToString("\n").contains("uid=0")
    }

    private fun authorizeAccessibilityWithRoot(serial: String): Boolean =
        authorizeAccessibility(serial) { command ->
            adbClient.shell(serial, "su -c ${quoteForShell(command)}")
        }

    private fun authorizeAccessibilityWithShell(serial: String): Boolean =
        authorizeAccessibility(serial) { command ->
            adbClient.shell(serial, command)
        }

    private fun resetAccessibilityPackageWithRoot(serial: String): Boolean =
        resetAccessibilityPackage(serial) { command ->
            adbClient.shell(serial, "su -c ${quoteForShell(command)}")
        }

    private fun resetAccessibilityPackageWithShell(serial: String): Boolean =
        resetAccessibilityPackage(serial) { command ->
            adbClient.shell(serial, command)
        }

    private fun authorizeAccessibility(
        serial: String,
        executor: (String) -> com.dazecake.autodroidx.server.adb.ProcessResult,
    ): Boolean {
        val rawEnabled = adbClient.shell(serial, "settings get secure enabled_accessibility_services || true")
            .stdout
            .joinToString("\n")
            .trim()
        val mergedEnabled = mergeAccessibilityService(rawEnabled, accessibilityServiceId)
        val command = buildString {
            append("settings put secure enabled_accessibility_services ")
            append(quoteForShell(mergedEnabled))
            append("; ")
            append("settings put secure accessibility_enabled 1; ")
            append("am broadcast -a com.dazecake.autodroidx.action.WAKE -n ")
            append(wakeReceiver)
            append(" >/dev/null 2>&1 || true; ")
            append("am start -n ")
            append(bootstrapActivity)
            append(" >/dev/null 2>&1 || true; ")
            append("sleep 2")
        }
        val result = executor(command)
        return result.exitCode == 0
    }

    private fun resetAccessibilityPackage(
        serial: String,
        executor: (String) -> com.dazecake.autodroidx.server.adb.ProcessResult,
    ): Boolean {
        val command = buildString {
            append("pm disable-user --user 0 com.dazecake.autodroidx")
            append(" >/dev/null 2>&1; ")
            append("sleep 1; ")
            append("pm enable com.dazecake.autodroidx")
            append(" >/dev/null 2>&1; ")
            append("sleep 2")
        }
        val result = executor(command)
        return result.exitCode == 0
    }

    private fun shouldAttemptAccessibilityRecovery(diagnose: AccessibilityDiagnoseResponse): Boolean {
        val accessibilityProvider = diagnose.runtimeProviders.firstOrNull { it.name == "accessibility" }
        val bridgeUnreachable = accessibilityProvider?.detail == "bridge_unreachable"
        val configuredButNotBound =
            diagnose.installed &&
                diagnose.configuredEnabled &&
                diagnose.settingsAccessibilityEnabled &&
                (diagnose.binding || !diagnose.bound)
        return bridgeUnreachable || configuredButNotBound
    }

    private fun mergeAccessibilityService(rawEnabled: String, serviceId: String): String {
        val services = rawEnabled
            .split(':')
            .mapNotNull { it.trim().ifBlank { null } }
            .toMutableList()
        if (services.none { it.equals(serviceId, ignoreCase = true) }) {
            services.add(0, serviceId)
        }
        return services.joinToString(":")
    }

    private fun quoteForShell(value: String): String =
        "'" + value.replace("'", "'\"'\"'") + "'"

    private fun String.extractSection(startMarker: String, endMarker: String): String {
        val start = indexOf(startMarker)
        if (start < 0) {
            return ""
        }
        val from = start + startMarker.length
        val end = indexOf(endMarker, startIndex = from).takeIf { it >= 0 } ?: length
        return substring(from, end)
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
            val remotePath = metadata.remotePath
            if (remotePath.isBlank()) {
                return metadata.copy(localPath = "")
            }
            val localPath = prepareScreenshotPath(serial)
            val pull = adbClient.pull(serial, remotePath, localPath.toString())
            require(pull.exitCode == 0) {
                "adb pull failed: ${pull.stderr.joinToString("\n")}"
            }
            runCatching { adbClient.shell(serial, "rm -f $remotePath") }
            return metadata.copy(localPath = localPath.toAbsolutePath().toString())
        }
    }

    fun samplePixel(serial: String, x: Int, y: Int): PixelSampleResponse {
        return samplePixelViaAgent(serial, x, y)
    }

    fun sampleRegion(serial: String, x: Int, y: Int, x2: Int, y2: Int): RegionSampleResponse {
        return sampleRegionViaAgent(serial, x, y, x2, y2)
    }

    fun streamStart(serial: String, intervalMs: Int?): StreamSessionResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request(
                "stream_start",
                buildJsonObject {
                    intervalMs?.let { put("intervalMs", it) }
                }
            )
            return ResultFrameParser.parseStreamSession(serial, frame, "stream_start")
        }
    }

    fun streamStatus(serial: String): StreamSessionResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request("stream_status")
            return ResultFrameParser.parseStreamSession(serial, frame, "stream_status")
        }
    }

    fun streamStop(serial: String): StreamSessionResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request("stream_stop")
            return ResultFrameParser.parseStreamSession(serial, frame, "stream_stop")
        }
    }

    fun streamRecent(serial: String, limit: Int?): StreamRecentFramesResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request(
                "stream_recent",
                buildJsonObject {
                    limit?.let { put("limit", it) }
                }
            )
            return ResultFrameParser.parseStreamRecent(serial, frame)
        }
    }

    fun benchmarkColorReaction(
        serial: String,
        rounds: Int?,
        intervalMs: Int?,
        timeoutMs: Long?,
        tolerance: Int?,
        mode: String?,
    ): BenchmarkColorReactionResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request(
                "benchmark_color_reaction",
                buildJsonObject {
                    rounds?.let { put("rounds", it) }
                    intervalMs?.let { put("streamIntervalMs", it) }
                    timeoutMs?.let { put("timeoutPerRoundMs", it) }
                    tolerance?.let { put("tolerance", it) }
                    mode?.let { put("observationMode", it) }
                }
            )
            val markdownReportPath = writeBenchmarkColorReactionReport(
                serial = serial,
                response = ResultFrameParser.parseBenchmarkColorReaction(
                    serial = serial,
                    frame = frame,
                    markdownReportPath = "",
                ),
            )
            return ResultFrameParser.parseBenchmarkColorReaction(
                serial = serial,
                frame = frame,
                markdownReportPath = markdownReportPath,
            )
        }
    }

    fun findColor(
        serial: String,
        targetHex: String,
        tolerance: Int,
        x: Int?,
        y: Int?,
        x2: Int?,
        y2: Int?,
    ): ColorSearchResponse {
        return findColorViaAgent(
            serial = serial,
            targetHex = targetHex,
            tolerance = tolerance,
            x = x,
            y = y,
            x2 = x2,
            y2 = y2,
        )
    }

    private fun samplePixelViaAgent(serial: String, x: Int, y: Int): PixelSampleResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request(
                "sample_pixel",
                buildJsonObject {
                    put("x", x)
                    put("y", y)
                }
            )
            val payload = requireOkPayload(frame, "sample_pixel")
            val localPath = payload.optionalString("remotePath")?.takeIf { it.isNotBlank() }?.let {
                pullRemoteFrameToLocal(serial, it)
            }.orEmpty()
            return PixelSampleResponse(
                protocolVersion = ProtocolVersion.CURRENT,
                serial = serial,
                x = payload.requireInt("x"),
                y = payload.requireInt("y"),
                red = payload.requireInt("red"),
                green = payload.requireInt("green"),
                blue = payload.requireInt("blue"),
                hex = payload.requireString("hex"),
                provider = payload.requireString("provider"),
                frameSourceType = payload.optionalString("frameSourceType"),
                localPath = localPath,
            )
        }
    }

    private fun sampleRegionViaAgent(serial: String, x: Int, y: Int, x2: Int, y2: Int): RegionSampleResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request(
                "sample_region",
                buildJsonObject {
                    put("x", x)
                    put("y", y)
                    put("x2", x2)
                    put("y2", y2)
                }
            )
            val payload = requireOkPayload(frame, "sample_region")
            val localPath = payload.optionalString("remotePath")?.takeIf { it.isNotBlank() }?.let {
                pullRemoteFrameToLocal(serial, it)
            }.orEmpty()
            return RegionSampleResponse(
                protocolVersion = ProtocolVersion.CURRENT,
                serial = serial,
                x = payload.requireInt("x"),
                y = payload.requireInt("y"),
                x2 = payload.requireInt("x2"),
                y2 = payload.requireInt("y2"),
                width = payload.requireInt("width"),
                height = payload.requireInt("height"),
                sampleCount = payload.requireInt("sampleCount"),
                red = payload.requireInt("red"),
                green = payload.requireInt("green"),
                blue = payload.requireInt("blue"),
                hex = payload.requireString("hex"),
                provider = payload.requireString("provider"),
                frameSourceType = payload.optionalString("frameSourceType"),
                localPath = localPath,
            )
        }
    }

    private fun findColorViaAgent(
        serial: String,
        targetHex: String,
        tolerance: Int,
        x: Int?,
        y: Int?,
        x2: Int?,
        y2: Int?,
    ): ColorSearchResponse {
        AgentSession(adbClient, serial).use { session ->
            session.start()
            val frame = session.request(
                "find_color",
                buildJsonObject {
                    put("targetHex", targetHex)
                    put("tolerance", tolerance)
                    x?.let { put("x", it) }
                    y?.let { put("y", it) }
                    x2?.let { put("x2", it) }
                    y2?.let { put("y2", it) }
                }
            )
            val payload = requireOkPayload(frame, "find_color")
            val localPath = payload.optionalString("remotePath")?.takeIf { it.isNotBlank() }?.let {
                pullRemoteFrameToLocal(serial, it)
            }.orEmpty()
            return ColorSearchResponse(
                protocolVersion = ProtocolVersion.CURRENT,
                serial = serial,
                targetHex = payload.requireString("targetHex"),
                tolerance = payload.requireInt("tolerance"),
                matched = payload.requireBoolean("matched"),
                x = payload.optionalInt("x"),
                y = payload.optionalInt("y"),
                red = payload.optionalInt("red"),
                green = payload.optionalInt("green"),
                blue = payload.optionalInt("blue"),
                hex = payload.optionalString("hex"),
                provider = payload.requireString("provider"),
                frameSourceType = payload.optionalString("frameSourceType"),
                localPath = localPath,
            )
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
        return runCatching {
            AgentSession(adbClient, serial).use { session ->
                session.start()
                val frame = session.request(
                    "tap_ui_text",
                    buildJsonObject {
                        put("text", text)
                        put("index", index)
                    }
                )
                ResultFrameParser.parseUiNodeAction(serial, frame, "tap_ui_text")
            }
        }.getOrElse {
            tapUiTextFallback(serial, text, index)
        }
    }

    fun tapUiTextFallback(serial: String, text: String, index: Int): UiNodeActionResponse {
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
        return runCatching {
            AgentSession(adbClient, serial).use { session ->
                session.start()
                val frame = session.request(
                    "tap_ui_resource_id",
                    buildJsonObject {
                        put("resourceId", resourceId)
                        put("index", index)
                    }
                )
                ResultFrameParser.parseUiNodeAction(serial, frame, "tap_ui_resource_id")
            }
        }.getOrElse {
            tapUiResourceIdFallback(serial, resourceId, index)
        }
    }

    fun tapUiResourceIdFallback(serial: String, resourceId: String, index: Int): UiNodeActionResponse {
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

    fun smokeLauncher(serial: String): SmokeTestResponse {
        val steps = mutableListOf<SmokeStepResult>()

        val home = runCatching { inputKeyevent(serial, "3") }
        steps += home.fold(
            onSuccess = { SmokeStepResult("home", it.accepted, it.details.toString()) },
            onFailure = { SmokeStepResult("home", false, it.message ?: it::class.java.simpleName) }
        )
        if (home.isFailure) {
            return SmokeTestResponse(
                protocolVersion = ProtocolVersion.CURRENT,
                serial = serial,
                success = false,
                scenario = "smoke_launcher",
                steps = steps,
            )
        }

        val launcherActivity = runCatching { currentActivity(serial) }
        val launcherPackage = launcherActivity.getOrNull()?.packageName?.takeIf { it.isNotBlank() }
        steps += launcherActivity.fold(
            onSuccess = {
                SmokeStepResult(
                    "detect_launcher",
                    !launcherPackage.isNullOrBlank(),
                    "component=${it.componentName.orEmpty()} source=${it.source}",
                )
            },
            onFailure = { SmokeStepResult("detect_launcher", false, it.message ?: it::class.java.simpleName) }
        )
        if (launcherPackage.isNullOrBlank()) {
            return SmokeTestResponse(
                protocolVersion = ProtocolVersion.CURRENT,
                serial = serial,
                success = false,
                scenario = "smoke_launcher",
                steps = steps,
            )
        }

        val swipe = runCatching { inputSwipe(serial, 620, 640, 120, 640, 220) }
        steps += swipe.fold(
            onSuccess = { SmokeStepResult("launcher_swipe", it.accepted, it.details.toString()) },
            onFailure = { SmokeStepResult("launcher_swipe", false, it.message ?: it::class.java.simpleName) }
        )
        if (swipe.isFailure) {
            return SmokeTestResponse(
                protocolVersion = ProtocolVersion.CURRENT,
                serial = serial,
                success = false,
                scenario = "smoke_launcher",
                steps = steps,
            )
        }

        val launcherAfterSwipe = runCatching { currentActivity(serial) }
        steps += launcherAfterSwipe.fold(
            onSuccess = {
                SmokeStepResult(
                    "launcher_after_swipe",
                    it.packageName == launcherPackage,
                    "component=${it.componentName.orEmpty()}",
                )
            },
            onFailure = { SmokeStepResult("launcher_after_swipe", false, it.message ?: it::class.java.simpleName) }
        )
        if (launcherAfterSwipe.isFailure || launcherAfterSwipe.getOrNull()?.packageName != launcherPackage) {
            return SmokeTestResponse(
                protocolVersion = ProtocolVersion.CURRENT,
                serial = serial,
                success = false,
                scenario = "smoke_launcher",
                steps = steps,
            )
        }

        val recentApps = runCatching { inputKeyevent(serial, "187") }
        steps += recentApps.fold(
            onSuccess = { SmokeStepResult("recent_apps", it.accepted, it.details.toString()) },
            onFailure = { SmokeStepResult("recent_apps", false, it.message ?: it::class.java.simpleName) }
        )
        if (recentApps.isFailure) {
            return SmokeTestResponse(
                protocolVersion = ProtocolVersion.CURRENT,
                serial = serial,
                success = false,
                scenario = "smoke_launcher",
                steps = steps,
            )
        }

        val homeAgain = runCatching { inputKeyevent(serial, "3") }
        steps += homeAgain.fold(
            onSuccess = { SmokeStepResult("home_again", it.accepted, it.details.toString()) },
            onFailure = { SmokeStepResult("home_again", false, it.message ?: it::class.java.simpleName) }
        )
        if (homeAgain.isFailure) {
            return SmokeTestResponse(
                protocolVersion = ProtocolVersion.CURRENT,
                serial = serial,
                success = false,
                scenario = "smoke_launcher",
                steps = steps,
            )
        }

        val launcherAfterReturn = runCatching { currentActivity(serial) }
        steps += launcherAfterReturn.fold(
            onSuccess = {
                SmokeStepResult(
                    "launcher_after_return",
                    it.packageName == launcherPackage,
                    "component=${it.componentName.orEmpty()}",
                )
            },
            onFailure = { SmokeStepResult("launcher_after_return", false, it.message ?: it::class.java.simpleName) }
        )

        return SmokeTestResponse(
            protocolVersion = ProtocolVersion.CURRENT,
            serial = serial,
            success = steps.all { it.success },
            scenario = "smoke_launcher",
            steps = steps,
        )
    }

    fun smokeTestApp(serial: String): SmokeTestResponse {
        val steps = mutableListOf<SmokeStepResult>()
        val packageName = "com.dazecake.autodroidx.testapp"
        var streamStarted = false

        fun finishSmoke(): SmokeTestResponse {
            if (streamStarted) {
                val stopStream = runCatching { streamStop(serial) }
                steps += stopStream.fold(
                    onSuccess = {
                        SmokeStepResult(
                            "stop_frame_stream",
                            !it.running,
                            "running=${it.running} bufferedFrames=${it.bufferedFrames}",
                        )
                    },
                    onFailure = {
                        SmokeStepResult("stop_frame_stream", false, it.message ?: it::class.java.simpleName)
                    }
                )
                streamStarted = false
            }
            return smokeResponse(serial, "smoke_test_app", steps)
        }

        val stop = runCatching { stopApp(serial, packageName) }
        steps += stop.fold(
            onSuccess = { SmokeStepResult("stop_test_app", it.accepted, "package=${it.packageName}") },
            onFailure = { SmokeStepResult("stop_test_app", false, it.message ?: it::class.java.simpleName) }
        )

        val waitStopped = runCatching { waitForPackageGone(serial, packageName, 5000L) }
        steps += waitStopped.fold(
            onSuccess = {
                SmokeStepResult(
                    "wait_test_app_stopped",
                    it.matched,
                    "observed=${it.observedComponentName.orEmpty()}",
                )
            },
            onFailure = { SmokeStepResult("wait_test_app_stopped", false, it.message ?: it::class.java.simpleName) }
        )
        if (waitStopped.getOrNull()?.matched != true) {
            return finishSmoke()
        }

        val launch = runCatching { launchApp(serial, packageName, null) }
        steps += launch.fold(
            onSuccess = { SmokeStepResult("launch_test_app", it.accepted, "package=${it.packageName}") },
            onFailure = { SmokeStepResult("launch_test_app", false, it.message ?: it::class.java.simpleName) }
        )
        if (launch.isFailure) {
            return finishSmoke()
        }

        val waitForeground = runCatching { waitForForegroundApp(serial, packageName, 5000L) }
        steps += waitForeground.fold(
            onSuccess = {
                SmokeStepResult(
                    "wait_test_app_foreground",
                    it.matched,
                    "observed=${it.observedComponentName.orEmpty()}",
                )
            },
            onFailure = { SmokeStepResult("wait_test_app_foreground", false, it.message ?: it::class.java.simpleName) }
        )
        if (waitForeground.getOrNull()?.matched != true) {
            return finishSmoke()
        }

        val waitReady = runCatching { waitUntilUiTextContains(serial, "ready_state=READY", 5000L) }
        steps += waitReady.fold(
            onSuccess = { SmokeStepResult("wait_ready_text", true, "text=ready_state=READY") },
            onFailure = { SmokeStepResult("wait_ready_text", false, it.message ?: it::class.java.simpleName) }
        )
        if (waitReady.isFailure) {
            return finishSmoke()
        }

        val resetState = runCatching {
            tapUiResourceId(serial, "$packageName:id/reset_button", 0)
        }
        steps += resetState.fold(
            onSuccess = { SmokeStepResult("tap_reset_button", it.matched, "resourceId=${it.resourceId.orEmpty()}") },
            onFailure = { SmokeStepResult("tap_reset_button", false, it.message ?: it::class.java.simpleName) }
        )
        if (resetState.getOrNull()?.matched != true) {
            return finishSmoke()
        }

        val waitResetTap = runCatching { waitUntilUiTextContains(serial, "tap_count=0", 5000L) }
        steps += waitResetTap.fold(
            onSuccess = { SmokeStepResult("wait_reset_tap_count", true, "text=tap_count=0") },
            onFailure = { SmokeStepResult("wait_reset_tap_count", false, it.message ?: it::class.java.simpleName) }
        )
        if (waitResetTap.isFailure) {
            return finishSmoke()
        }

        val waitResetSwipe = runCatching { waitUntilUiTextContains(serial, "swipe_count=0", 5000L) }
        steps += waitResetSwipe.fold(
            onSuccess = { SmokeStepResult("wait_reset_swipe_count", true, "text=swipe_count=0") },
            onFailure = { SmokeStepResult("wait_reset_swipe_count", false, it.message ?: it::class.java.simpleName) }
        )
        if (waitResetSwipe.isFailure) {
            return finishSmoke()
        }

        val waitResetSemantic = runCatching { waitUntilUiTextContains(serial, "semantic_state=idle", 5000L) }
        steps += waitResetSemantic.fold(
            onSuccess = { SmokeStepResult("wait_reset_semantic_state", true, "text=semantic_state=idle") },
            onFailure = { SmokeStepResult("wait_reset_semantic_state", false, it.message ?: it::class.java.simpleName) }
        )
        if (waitResetSemantic.isFailure) {
            return finishSmoke()
        }

        val semanticTap = runCatching {
            tapUiResourceId(serial, "$packageName:id/semantic_button_beta", 0)
        }
        steps += semanticTap.fold(
            onSuccess = { SmokeStepResult("tap_semantic_button_beta", it.matched, "resourceId=${it.resourceId.orEmpty()}") },
            onFailure = { SmokeStepResult("tap_semantic_button_beta", false, it.message ?: it::class.java.simpleName) }
        )
        if (semanticTap.getOrNull()?.matched != true) {
            return finishSmoke()
        }

        val waitSemantic = runCatching { waitUntilUiTextContains(serial, "semantic_state=beta_clicked", 5000L) }
        steps += waitSemantic.fold(
            onSuccess = { SmokeStepResult("wait_semantic_state", true, "text=semantic_state=beta_clicked") },
            onFailure = { SmokeStepResult("wait_semantic_state", false, it.message ?: it::class.java.simpleName) }
        )
        if (waitSemantic.isFailure) {
            return finishSmoke()
        }

        val stableDump = runCatching { dumpUi(serial) }
        steps += stableDump.fold(
            onSuccess = { SmokeStepResult("capture_test_app_dump", true, "length=${it.length}") },
            onFailure = { SmokeStepResult("capture_test_app_dump", false, it.message ?: it::class.java.simpleName) }
        )
        val stableDumpXml = stableDump.getOrNull()?.xml ?: return finishSmoke()

        val screenshot = runCatching { screenshot(serial) }
        steps += screenshot.fold(
            onSuccess = {
                SmokeStepResult(
                    "capture_test_app_screenshot",
                    true,
                    "provider=${it.provider} frameSourceType=${it.frameSourceType.orEmpty()}",
                )
            },
            onFailure = { SmokeStepResult("capture_test_app_screenshot", false, it.message ?: it::class.java.simpleName) }
        )
        if (screenshot.isFailure) {
            return finishSmoke()
        }

        val streamStart = runCatching { streamStart(serial, 80) }
        steps += streamStart.fold(
            onSuccess = {
                SmokeStepResult(
                    "start_frame_stream",
                    it.running,
                    "running=${it.running} intervalMs=${it.intervalMs} source=${it.latestFrameSourceType.orEmpty()}",
                )
            },
            onFailure = { SmokeStepResult("start_frame_stream", false, it.message ?: it::class.java.simpleName) }
        )
        if (streamStart.getOrNull()?.running != true) {
            return finishSmoke()
        }
        streamStarted = true

        val waitStreamWarmup = runCatching { waitForStreamFrames(serial, 3, 5000L) }
        steps += waitStreamWarmup.fold(
            onSuccess = {
                SmokeStepResult(
                    "wait_frame_stream_warmup",
                    it.capturedFrames >= 3,
                    "capturedFrames=${it.capturedFrames} bufferedFrames=${it.bufferedFrames}",
                )
            },
            onFailure = { SmokeStepResult("wait_frame_stream_warmup", false, it.message ?: it::class.java.simpleName) }
        )
        if (waitStreamWarmup.isFailure) {
            return finishSmoke()
        }

        val recentFrames = runCatching { streamRecent(serial, 5) }
        steps += recentFrames.fold(
            onSuccess = {
                SmokeStepResult(
                    "capture_recent_stream_frames",
                    it.availableFrames > 0 && it.frames.isNotEmpty(),
                    "availableFrames=${it.availableFrames} firstSource=${it.frames.firstOrNull()?.frameSourceType.orEmpty()}",
                )
            },
            onFailure = { SmokeStepResult("capture_recent_stream_frames", false, it.message ?: it::class.java.simpleName) }
        )
        if (recentFrames.getOrNull()?.frames.isNullOrEmpty()) {
            return finishSmoke()
        }

        val redStripCheck = runCatching { findColor(serial, "#D64B3B", 18, null, null, null, null) }
        steps += redStripCheck.fold(
            onSuccess = {
                SmokeStepResult(
                    "find_red_strip_color",
                    it.matched,
                    "matched=${it.matched} x=${it.x} y=${it.y} hex=${it.hex.orEmpty()}",
                )
            },
            onFailure = { SmokeStepResult("find_red_strip_color", false, it.message ?: it::class.java.simpleName) }
        )
        val matchedRedColor = redStripCheck.getOrNull()
        if (matchedRedColor?.matched != true || matchedRedColor.x == null || matchedRedColor.y == null) {
            return finishSmoke()
        }

        val greenStripCheck = runCatching { findColor(serial, "#3E9F63", 18, null, null, null, null) }
        steps += greenStripCheck.fold(
            onSuccess = {
                SmokeStepResult(
                    "find_green_strip_color",
                    it.matched,
                    "matched=${it.matched} x=${it.x} y=${it.y} hex=${it.hex.orEmpty()}",
                )
            },
            onFailure = { SmokeStepResult("find_green_strip_color", false, it.message ?: it::class.java.simpleName) }
        )
        if (greenStripCheck.getOrNull()?.matched != true) {
            return finishSmoke()
        }

        val blueStripCheck = runCatching { findColor(serial, "#356FD6", 18, null, null, null, null) }
        steps += blueStripCheck.fold(
            onSuccess = {
                SmokeStepResult(
                    "find_blue_strip_color",
                    it.matched,
                    "matched=${it.matched} x=${it.x} y=${it.y} hex=${it.hex.orEmpty()}",
                )
            },
            onFailure = { SmokeStepResult("find_blue_strip_color", false, it.message ?: it::class.java.simpleName) }
        )
        if (blueStripCheck.getOrNull()?.matched != true) {
            return finishSmoke()
        }

        val visionCheck = runCatching {
            sampleRegion(
                serial = serial,
                x = matchedRedColor.x + 24,
                y = matchedRedColor.y - 8,
                x2 = matchedRedColor.x + 88,
                y2 = matchedRedColor.y + 8,
            )
        }
        steps += visionCheck.fold(
            onSuccess = {
                val expectedHex = "#D64B3B"
                SmokeStepResult(
                    "sample_red_strip_region",
                    it.hex == expectedHex,
                    "hex=${it.hex} samples=${it.sampleCount} area=${it.width}x${it.height}",
                )
            },
            onFailure = { SmokeStepResult("sample_red_strip_region", false, it.message ?: it::class.java.simpleName) }
        )
        if (visionCheck.getOrNull()?.hex != "#D64B3B") {
            return finishSmoke()
        }

        val streamProbeVerification = runCatching {
            verifyStreamProbe(serial, packageName)
        }
        steps += streamProbeVerification.fold(
            onSuccess = {
                SmokeStepResult(
                    "verify_stream_probe_pixel",
                    true,
                    "seq=${it.sequence} expected=${it.expectedHex} sampled=${it.sampledHex} source=${it.frameSourceType}",
                )
            },
            onFailure = { SmokeStepResult("verify_stream_probe_pixel", false, it.message ?: it::class.java.simpleName) }
        )
        if (streamProbeVerification.isFailure) {
            return finishSmoke()
        }

        val reactionReset = runCatching {
            tapUiResourceId(serial, "$packageName:id/reset_button", 0)
        }
        steps += reactionReset.fold(
            onSuccess = { SmokeStepResult("prepare_reaction_test_reset", it.matched, "resourceId=${it.resourceId.orEmpty()}") },
            onFailure = { SmokeStepResult("prepare_reaction_test_reset", false, it.message ?: it::class.java.simpleName) }
        )
        if (reactionReset.getOrNull()?.matched != true) {
            return finishSmoke()
        }

        val reactionResetReady = runCatching {
            waitForReactionSnapshot(
                serial = serial,
                packageName = packageName,
                timeoutMs = 5_000L,
            ) { snapshot ->
                snapshot.completedRounds == 0 && !snapshot.targetVisible
            }
        }
        steps += reactionResetReady.fold(
            onSuccess = { SmokeStepResult("wait_reaction_test_reset", true, "state=${it.state} completed=${it.completedRounds}") },
            onFailure = { SmokeStepResult("wait_reaction_test_reset", false, it.message ?: it::class.java.simpleName) }
        )
        if (reactionResetReady.isFailure) {
            return finishSmoke()
        }

        val reactionSurfaceBounds = runCatching {
            findCombinedBoundsByResourceIds(
                xml = stableDumpXml,
                resourceIds = REACTION_TEST_BLOCK_IDS.map { "$packageName:id/$it" },
            )
        }
        steps += reactionSurfaceBounds.fold(
            onSuccess = { SmokeStepResult("find_reaction_test_surface", true, it.toString()) },
            onFailure = { SmokeStepResult("find_reaction_test_surface", false, it.message ?: it::class.java.simpleName) }
        )
        val reactionBounds = reactionSurfaceBounds.getOrNull() ?: return finishSmoke()

        repeat(REACTION_STRESS_TOTAL_ROUNDS) { roundIndex ->
            val expectedCompletedRounds = roundIndex + 1
            val targetVisibleSnapshot = runCatching {
                waitForReactionSnapshot(
                    serial = serial,
                    packageName = packageName,
                    timeoutMs = 8_000L,
                ) { snapshot ->
                    snapshot.completedRounds == roundIndex && snapshot.targetVisible
                }
            }
            steps += targetVisibleSnapshot.fold(
                onSuccess = {
                    SmokeStepResult(
                        "reaction_round_${expectedCompletedRounds}_target_visible",
                        true,
                        "round=${it.round} state=${it.state} targetHex=${it.targetHex}",
                    )
                },
                onFailure = {
                    SmokeStepResult(
                        "reaction_round_${expectedCompletedRounds}_target_visible",
                        false,
                        it.message ?: it::class.java.simpleName,
                    )
                }
            )
            if (targetVisibleSnapshot.isFailure) {
                return finishSmoke()
            }

            val baselineFrames = runCatching { streamStatus(serial).capturedFrames }.getOrDefault(0L)
            runCatching {
                waitForStreamFramesAtLeast(
                    serial = serial,
                    minimumCapturedFrames = baselineFrames + 1,
                    timeoutMs = 2_000L,
                )
            }

            val roundMatch = runCatching {
                waitForReactionTargetMatch(
                    serial = serial,
                    region = reactionBounds,
                    timeoutMs = 2_500L,
                )
            }
            steps += roundMatch.fold(
                onSuccess = {
                    SmokeStepResult(
                        "reaction_round_${expectedCompletedRounds}_find_target",
                        true,
                        "x=${it.x} y=${it.y} hex=${it.hex.orEmpty()} source=${it.frameSourceType.orEmpty()}",
                    )
                },
                onFailure = {
                    SmokeStepResult(
                        "reaction_round_${expectedCompletedRounds}_find_target",
                        false,
                        it.message ?: it::class.java.simpleName,
                    )
                }
            )
            val match = roundMatch.getOrNull()
            if (match?.matched != true || match.x == null || match.y == null) {
                return finishSmoke()
            }

            val reactionTap = runCatching { inputTap(serial, match.x, match.y) }
            steps += reactionTap.fold(
                onSuccess = {
                    SmokeStepResult(
                        "reaction_round_${expectedCompletedRounds}_tap_target",
                        it.accepted,
                        it.details.toString(),
                    )
                },
                onFailure = {
                    SmokeStepResult(
                        "reaction_round_${expectedCompletedRounds}_tap_target",
                        false,
                        it.message ?: it::class.java.simpleName,
                    )
                }
            )
            if (reactionTap.isFailure) {
                return finishSmoke()
            }

            val reactionResult = runCatching {
                waitForReactionCompletion(
                    serial = serial,
                    packageName = packageName,
                    expectedCompletedRounds = expectedCompletedRounds,
                    timeoutMs = 5_000L,
                )
            }
            steps += reactionResult.fold(
                onSuccess = {
                    SmokeStepResult(
                        "reaction_round_${expectedCompletedRounds}_latency",
                        it.lastLatencyMs >= 0,
                        "latencyMs=${it.lastLatencyMs} avgLatencyMs=${it.averageLatencyMs} latencies=${it.latenciesMs.joinToString(",")}",
                    )
                },
                onFailure = {
                    SmokeStepResult(
                        "reaction_round_${expectedCompletedRounds}_latency",
                        false,
                        it.message ?: it::class.java.simpleName,
                    )
                }
            )
            if (reactionResult.isFailure) {
                return finishSmoke()
            }
        }

        val reactionSummary = runCatching {
            readReactionTestSnapshot(serial, packageName)
        }
        steps += reactionSummary.fold(
            onSuccess = {
                SmokeStepResult(
                    "reaction_test_summary",
                    it.completedRounds == REACTION_STRESS_TOTAL_ROUNDS && it.state == "finished",
                    "completed=${it.completedRounds} avgLatencyMs=${it.averageLatencyMs} latencies=${it.latenciesMs.joinToString(",")}",
                )
            },
            onFailure = { SmokeStepResult("reaction_test_summary", false, it.message ?: it::class.java.simpleName) }
        )
        if (reactionSummary.getOrNull()?.completedRounds != REACTION_STRESS_TOTAL_ROUNDS) {
            return finishSmoke()
        }

        val focusInput = runCatching {
            tapUiResourceId(serial, "$packageName:id/input_target", 0)
        }
        steps += focusInput.fold(
            onSuccess = { SmokeStepResult("focus_input_target", it.matched, "resourceId=${it.resourceId.orEmpty()}") },
            onFailure = { SmokeStepResult("focus_input_target", false, it.message ?: it::class.java.simpleName) }
        )
        if (focusInput.getOrNull()?.matched != true) {
            return finishSmoke()
        }

        val inputTextAction = runCatching { inputText(serial, "adx_input_ok") }
        steps += inputTextAction.fold(
            onSuccess = { SmokeStepResult("input_text", it.accepted, it.details.toString()) },
            onFailure = { SmokeStepResult("input_text", false, it.message ?: it::class.java.simpleName) }
        )
        if (inputTextAction.isFailure) {
            return finishSmoke()
        }

        val waitInputText = runCatching { waitUntilUiTextContains(serial, "input_text=adx_input_ok", 5000L) }
        steps += waitInputText.fold(
            onSuccess = { SmokeStepResult("wait_input_text", true, "text=input_text=adx_input_ok") },
            onFailure = { SmokeStepResult("wait_input_text", false, it.message ?: it::class.java.simpleName) }
        )
        if (waitInputText.isFailure) {
            return finishSmoke()
        }

        val tapSurface = runCatching { findNodeBoundsByResourceId(stableDumpXml, "$packageName:id/interaction_surface") }
        steps += tapSurface.fold(
            onSuccess = { SmokeStepResult("find_interaction_surface", true, it.toString()) },
            onFailure = { SmokeStepResult("find_interaction_surface", false, it.message ?: it::class.java.simpleName) }
        )
        val tapBounds = tapSurface.getOrNull() ?: return finishSmoke()

        val tap = runCatching { inputTap(serial, tapBounds.centerX, tapBounds.centerY) }
        steps += tap.fold(
            onSuccess = { SmokeStepResult("input_tap_surface", it.accepted, it.details.toString()) },
            onFailure = { SmokeStepResult("input_tap_surface", false, it.message ?: it::class.java.simpleName) }
        )
        if (tap.isFailure) {
            return finishSmoke()
        }

        val waitTapCount = runCatching { waitUntilUiTextContains(serial, "tap_count=1", 5000L) }
        steps += waitTapCount.fold(
            onSuccess = { SmokeStepResult("wait_tap_count", true, "text=tap_count=1") },
            onFailure = { SmokeStepResult("wait_tap_count", false, it.message ?: it::class.java.simpleName) }
        )
        if (waitTapCount.isFailure) {
            return finishSmoke()
        }

        val swipe = runCatching {
            inputSwipe(
                serial = serial,
                x1 = tapBounds.right - 24,
                y1 = tapBounds.centerY,
                x2 = tapBounds.left + 24,
                y2 = tapBounds.centerY,
                durationMs = 220,
            )
        }
        steps += swipe.fold(
            onSuccess = { SmokeStepResult("input_swipe_surface", it.accepted, it.details.toString()) },
            onFailure = { SmokeStepResult("input_swipe_surface", false, it.message ?: it::class.java.simpleName) }
        )
        if (swipe.isFailure) {
            return finishSmoke()
        }

        val waitSwipeCount = runCatching { waitUntilUiTextContains(serial, "swipe_count=1", 5000L) }
        steps += waitSwipeCount.fold(
            onSuccess = { SmokeStepResult("wait_swipe_count", true, "text=swipe_count=1") },
            onFailure = { SmokeStepResult("wait_swipe_count", false, it.message ?: it::class.java.simpleName) }
        )

        return finishSmoke()
    }

    private fun smokeResponse(
        serial: String,
        scenario: String,
        steps: List<SmokeStepResult>,
    ): SmokeTestResponse = SmokeTestResponse(
        protocolVersion = ProtocolVersion.CURRENT,
        serial = serial,
        success = steps.all { it.success },
        scenario = scenario,
        steps = steps,
    )

    private fun waitForStreamFrames(serial: String, minimumCapturedFrames: Long, timeoutMs: Long): StreamSessionResponse {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() <= deadline) {
            val status = runCatching { streamStatus(serial) }.getOrNull()
            if (status != null && status.running && status.capturedFrames >= minimumCapturedFrames) {
                return status
            }
            Thread.sleep(120)
        }
        error("Timed out waiting for stream frames: minimumCapturedFrames=$minimumCapturedFrames")
    }

    private fun verifyStreamProbe(serial: String, packageName: String): StreamProbeVerification {
        val attemptSummaries = mutableListOf<String>()
        repeat(8) {
            val before = readFrameProbeSnapshot(serial, packageName)
            val pixel = samplePixel(serial, before.bounds.centerX, before.bounds.centerY)
            val recent = streamRecent(serial, 4)
            val after = readFrameProbeSnapshot(serial, packageName)

            val expectedHex = before.hex.uppercase()
            val sampledHex = pixel.hex.uppercase()
            val stableSnapshot = before.sequence == after.sequence && before.hex.equals(after.hex, ignoreCase = true)
            val recentSourceTypes = recent.frames.map { it.frameSourceType }.toSet()
            val streamBackedAnalysis = pixel.frameSourceType?.let(recentSourceTypes::contains) == true
            val recentFramesReady = recent.availableFrames > 0 && recent.frames.isNotEmpty()

            attemptSummaries += buildString {
                append("before=")
                append(before.sequence)
                append(":")
                append(before.hex)
                append(" sampled=")
                append(sampledHex)
                append("@")
                append(pixel.frameSourceType.orEmpty())
                append(" after=")
                append(after.sequence)
                append(":")
                append(after.hex)
                append(" recent=")
                append(recentSourceTypes.joinToString(","))
            }

            if (stableSnapshot && sampledHex == expectedHex && streamBackedAnalysis && recentFramesReady) {
                return StreamProbeVerification(
                    sequence = before.sequence,
                    expectedHex = expectedHex,
                    sampledHex = sampledHex,
                    frameSourceType = pixel.frameSourceType.orEmpty(),
                )
            }
            Thread.sleep(120)
        }
        error("Failed to verify stream probe against latest streamed frame: ${attemptSummaries.joinToString(" | ")}")
    }

    private fun waitForReactionTargetMatch(
        serial: String,
        region: UiNodeBounds,
        timeoutMs: Long,
    ): ColorSearchResponse {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() <= deadline) {
            val result = runCatching {
                findColor(
                    serial = serial,
                    targetHex = REACTION_TEST_TARGET_HEX,
                    tolerance = 12,
                    x = region.left,
                    y = region.top,
                    x2 = region.right,
                    y2 = region.bottom,
                )
            }.getOrNull()
            if (result?.matched == true && result.x != null && result.y != null) {
                return result
            }
            Thread.sleep(35)
        }
        error("Timed out waiting for reaction test target color in region=$region")
    }

    private fun waitForStreamFramesAtLeast(
        serial: String,
        minimumCapturedFrames: Long,
        timeoutMs: Long,
    ): StreamSessionResponse {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() <= deadline) {
            val status = runCatching { streamStatus(serial) }.getOrNull()
            if (status != null && status.capturedFrames >= minimumCapturedFrames) {
                return status
            }
            Thread.sleep(40)
        }
        error("Timed out waiting for stream frames to reach $minimumCapturedFrames")
    }

    private fun waitForReactionCompletion(
        serial: String,
        packageName: String,
        expectedCompletedRounds: Int,
        timeoutMs: Long,
    ): ReactionTestSnapshot {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() <= deadline) {
            val snapshot = runCatching { readReactionTestSnapshot(serial, packageName) }.getOrNull()
            if (snapshot != null && snapshot.completedRounds >= expectedCompletedRounds && snapshot.lastLatencyMs >= 0) {
                return snapshot
            }
            Thread.sleep(80)
        }
        error("Timed out waiting for reaction test completion: expectedCompletedRounds=$expectedCompletedRounds")
    }

    private fun waitForReactionSnapshot(
        serial: String,
        packageName: String,
        timeoutMs: Long,
        predicate: (ReactionTestSnapshot) -> Boolean,
    ): ReactionTestSnapshot {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() <= deadline) {
            val snapshot = runCatching { readReactionTestSnapshot(serial, packageName) }.getOrNull()
            if (snapshot != null && predicate(snapshot)) {
                return snapshot
            }
            Thread.sleep(80)
        }
        error("Timed out waiting for reaction test snapshot")
    }

    private fun findNodeBoundsByResourceId(xml: String, resourceId: String): UiNodeBounds {
        return UiDumpParser.findByResourceId(xml, resourceId).firstOrNull()?.bounds
            ?: error("Resource id not found in dump_ui: $resourceId")
    }

    private fun findCombinedBoundsByResourceIds(xml: String, resourceIds: List<String>): UiNodeBounds {
        val bounds = resourceIds.map { resourceId -> findNodeBoundsByResourceId(xml, resourceId) }
        return UiNodeBounds(
            left = bounds.minOf { it.left },
            top = bounds.minOf { it.top },
            right = bounds.maxOf { it.right },
            bottom = bounds.maxOf { it.bottom },
        )
    }

    private fun readFrameProbeSnapshot(serial: String, packageName: String): FrameProbeSnapshot {
        val dump = dumpUi(serial)
        val statusNode = UiDumpParser.findByResourceId(dump.xml, "$packageName:id/frame_probe_status")
            .firstOrNull()
            ?: error("frame_probe_status not found in dump_ui")
        val text = statusNode.text ?: error("frame_probe_status text missing")
        val match = FRAME_PROBE_PATTERN.find(text)
            ?: error("Invalid frame probe status text: $text")
        return FrameProbeSnapshot(
            sequence = match.groupValues[1].toLong(),
            hex = match.groupValues[2].uppercase(),
            bounds = findNodeBoundsByResourceId(dump.xml, "$packageName:id/frame_probe_surface"),
        )
    }

    private fun readReactionTestSnapshot(serial: String, packageName: String): ReactionTestSnapshot {
        val dump = dumpUi(serial)
        val statusNode = UiDumpParser.findByResourceId(dump.xml, "$packageName:id/reaction_test_status")
            .firstOrNull()
            ?: error("reaction_test_status not found in dump_ui")
        val text = statusNode.text ?: error("reaction_test_status text missing")
        val match = REACTION_TEST_PATTERN.find(text)
            ?: error("Invalid reaction test status text: $text")
        val latenciesRaw = match.groupValues[10]
        return ReactionTestSnapshot(
            round = match.groupValues[1].toInt(),
            completedRounds = match.groupValues[2].toInt(),
            state = match.groupValues[3],
            targetVisible = match.groupValues[4].toBooleanStrict(),
            targetHex = match.groupValues[5].uppercase(),
            targetVisibleAtMs = match.groupValues[6].toLong(),
            targetClickedAtMs = match.groupValues[7].toLong(),
            lastLatencyMs = match.groupValues[8].toLong(),
            averageLatencyMs = match.groupValues[9].toLong(),
            latenciesMs = if (latenciesRaw == "none") emptyList() else latenciesRaw.split(',').map(String::toLong),
        )
    }

    private fun waitUntilUiTextVisible(serial: String, text: String, timeoutMs: Long) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() <= deadline) {
            val dump = runCatching { dumpUi(serial) }.getOrNull()
            if (dump != null && UiDumpParser.findByText(dump.xml, text).isNotEmpty()) {
                return
            }
            Thread.sleep(250)
        }
        error("Timed out waiting for ui text: $text")
    }

    private fun waitUntilUiTextContains(serial: String, fragment: String, timeoutMs: Long) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() <= deadline) {
            val dump = runCatching { dumpUi(serial) }.getOrNull()
            if (dump != null && UiDumpParser.findContainingText(dump.xml, fragment).isNotEmpty()) {
                return
            }
            Thread.sleep(250)
        }
        error("Timed out waiting for ui text fragment: $fragment")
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

    private fun pullRemoteFrameToLocal(serial: String, remotePath: String): String {
        val localPath = prepareScreenshotPath(serial)
        val pull = adbClient.pull(serial, remotePath, localPath.toString())
        require(pull.exitCode == 0) {
            "adb pull failed: ${pull.stderr.joinToString("\n")}"
        }
        runCatching { adbClient.shell(serial, "rm -f $remotePath") }
        return localPath.toAbsolutePath().toString()
    }

    private fun writeBenchmarkColorReactionReport(
        serial: String,
        response: BenchmarkColorReactionResponse,
    ): String {
        val workingDirectory = Paths.get(System.getProperty("user.dir")).toAbsolutePath().normalize()
        val projectRoot = if (workingDirectory.fileName?.toString() == "server") {
            workingDirectory.parent ?: workingDirectory
        } else {
            workingDirectory
        }
        val directory = projectRoot.resolve(Paths.get("server", "build", "reports", "benchmarks"))
        Files.createDirectories(directory)
        val timestamp = LocalDateTime.now().format(SCREENSHOT_TIMESTAMP)
        val safeSerial = serial.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val path = directory.resolve("${safeSerial}-benchmark-color-reaction-$timestamp.md")
        Files.writeString(path, buildBenchmarkColorReactionMarkdown(response))
        return path.toAbsolutePath().toString()
    }

    private fun buildBenchmarkColorReactionMarkdown(
        response: BenchmarkColorReactionResponse,
    ): String = buildString {
        fun Long?.formatMs(): String = if (this == null || this < 0L) "不可用" else "${this}ms"
        val waitDelayAnalysis = when {
            response.averageFrameAcquireWaitMs < 0L ->
                "当前没有可用的帧等待统计。"
            response.averageBridgeFrameIntervalMs != null &&
                response.averageBridgeFrameIntervalMs > 0L &&
                response.averageFrameAcquireWaitMs <= response.averageBridgeFrameIntervalMs * 2L ->
                "当前平均帧等待为 `${response.averageFrameAcquireWaitMs}ms`，bridge 平均帧间隔为 `${response.averageBridgeFrameIntervalMs}ms`。等待量级接近 1 个 bridge 帧周期，说明找色阶段主要受下一帧到达节奏影响。"
            response.averageBridgeFrameIntervalMs != null && response.averageBridgeFrameIntervalMs > 0L ->
                "当前平均帧等待为 `${response.averageFrameAcquireWaitMs}ms`，明显高于 bridge 平均帧间隔 `${response.averageBridgeFrameIntervalMs}ms`。这通常说明除了桥接帧节奏外，还叠加了 ROI 会话预热、显示链路滞后，或统计口径包含了匹配帧返回前的额外等待。"
            else ->
                "当前平均帧等待为 `${response.averageFrameAcquireWaitMs}ms`，但缺少 bridge 帧间隔统计，暂时只能确认瓶颈主要不在像素分析阶段。"
        }
        appendLine("# 找色点击基准测试报告")
        appendLine()
        appendLine("## 测试配置")
        appendLine()
        appendLine("- 设备：`${response.serial}`")
        appendLine("- 应用：`${response.packageName}`")
        appendLine("- 结果：`${if (response.success) "成功" else "失败"}`")
        appendLine("- 完成轮次：`${response.completedRounds}/${response.rounds}`")
        appendLine("- 帧流间隔：`${response.streamIntervalMs}ms`")
        appendLine("- 目标颜色：`${response.targetHex}`")
        appendLine("- 容差：`${response.tolerance}`")
        appendLine("- 总耗时：`${response.totalDurationMs}ms`")
        appendLine("- 帧源：`${response.frameSourceType.orEmpty()}`")
        appendLine("- 点击 Provider：`${response.clickProvider.orEmpty()}`")
        appendLine()
        appendLine("## 核心结论")
        appendLine()
        appendLine("- agent 平均观察耗时：`${response.averageAgentObservationLatencyMs}ms`")
        appendLine("- agent 平均动作耗时：`${response.averageAgentActionLatencyMs}ms`")
        appendLine("- 平均应用侧总延迟：`${response.averageEndToEndLatencyMs}ms`")
        appendLine("- 最小应用侧总延迟：`${response.minEndToEndLatencyMs}ms`")
        appendLine("- 最大应用侧总延迟：`${response.maxEndToEndLatencyMs}ms`")
        appendLine()
        appendLine("## 时延拆解")
        appendLine()
        appendLine("- 平均找色延迟：`${response.averageFindColorLatencyMs}ms`")
        appendLine("- 平均帧等待延迟：`${response.averageFrameAcquireWaitMs}ms`")
        appendLine("- 平均帧分析延迟：`${response.averageFrameAnalysisMs}ms`")
        appendLine("- 平均点击派发延迟：`${response.averageClickDispatchLatencyMs}ms`")
        appendLine("- 平均点击完成延迟：`${response.averageClickCompletionLatencyMs}ms`")
        appendLine("- 页面平均 UI fps：`${if (response.averageUiRenderFps >= 0) response.averageUiRenderFps else "不可用"}`")
        appendLine("- 页面最高 UI fps：`${if (response.maxUiRenderFps >= 0) response.maxUiRenderFps else "不可用"}`")
        appendLine("- 目标出现时平均 UI fps：`${if (response.averageVisibleUiFps >= 0) response.averageVisibleUiFps else "不可用"}`")
        appendLine("- 点击完成时平均 UI fps：`${if (response.averageClickedUiFps >= 0) response.averageClickedUiFps else "不可用"}`")
        appendLine("- ROI 平均帧间隔：`${response.averageRoiFrameIntervalMs.formatMs()}`")
        appendLine("- ROI 最近帧间隔：`${response.lastRoiFrameIntervalMs.formatMs()}`")
        appendLine("- bridge 平均帧间隔：`${response.averageBridgeFrameIntervalMs.formatMs()}`")
        appendLine("- 流模式平均帧间隔：`${response.averageStreamFrameIntervalMs.formatMs()}`")
        appendLine("- 流模式平均抓帧耗时：`${response.averageStreamCaptureDurationMs.formatMs()}`")
        appendLine("- 流模式最大抓帧耗时：`${response.maxStreamCaptureDurationMs.formatMs()}`")
        appendLine()
        appendLine("## 原因分析")
        appendLine()
        appendLine("- $waitDelayAnalysis")
        appendLine("- 当前平均帧分析延迟仅为 `${response.averageFrameAnalysisMs}ms`，说明像素采样和颜色比较开销很小。")
        appendLine("- 当前平均点击派发延迟为 `${response.averageClickDispatchLatencyMs}ms`，点击链路仍然是总延迟的重要组成部分。")
        appendLine("- 页面平均 UI fps 为 `${if (response.averageUiRenderFps >= 0) response.averageUiRenderFps else "不可用"}`，ROI 平均帧间隔为 `${response.averageRoiFrameIntervalMs.formatMs()}`。如果 UI fps 明显高于 ROI 抓帧频率，但观察延迟仍高，说明瓶颈更偏向 ROI 抓帧链而不是设备渲染链。")
        appendLine()
        appendLine("## 口径说明")
        appendLine()
        appendLine("- `agent 平均观察耗时`：从应用侧目标颜色出现，到 runner 检测到目标颜色的耗时。")
        appendLine("- `agent 平均动作耗时`：从应用侧目标颜色出现，到 runner 发出点击命令的耗时。")
        appendLine("- `平均应用侧总延迟`：从应用侧目标颜色出现，到应用侧确认点击完成的耗时。")
        appendLine("- `平均找色延迟`：runner 在目标出现后，完成目标识别所用的耗时。")
        appendLine("- `平均帧等待延迟`：找色延迟中用于等待下一帧可用的时间，不含像素分析。")
        appendLine("- `平均帧分析延迟`：找色延迟中用于像素采样与颜色比对的时间。")
        appendLine("- `平均点击派发延迟`：runner 检测到目标后，到点击命令发出的耗时。")
        appendLine("- `平均点击完成延迟`：点击命令发出后，到应用侧确认命中完成的耗时。")
        appendLine("- `页面平均 UI fps`：benchmark 页面基于 Choreographer 采样得到的平均渲染帧率。")
        appendLine("- `目标出现时平均 UI fps`：每轮目标颜色刚出现时记录的页面 fps 平均值。")
        appendLine("- `点击完成时平均 UI fps`：每轮点击完成时记录的页面 fps 平均值。")
        appendLine("- `ROI 平均帧间隔`：ROI 镜像会话连续两帧到达之间的平均时间。")
        appendLine("- `ROI 最近帧间隔`：最后一轮命中时 ROI 镜像会话最近一帧间隔。")
        appendLine("- `bridge 平均帧间隔`：bridge 连续两帧到达之间的平均时间，用于判断帧源节奏。")
        appendLine()
        appendLine("## 分轮结果")
        appendLine()
        appendLine("| 轮次 | Agent 观察 (ms) | Agent 动作 (ms) | 应用侧总延迟 (ms) | 找色延迟 (ms) | 帧等待 (ms) | 帧分析 (ms) | ROI 最近帧间隔 (ms) | ROI 平均帧间隔 (ms) | 点击派发延迟 (ms) | 点击完成延迟 (ms) | 出现时 UI fps | 完成时 UI fps | 命中点 | 帧源 | 点击 Provider |")
        appendLine("| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | --- | --- | --- |")
        response.roundsResult.forEach { round ->
            appendLine(
                "| ${round.roundIndex} | ${round.agentObservationLatencyMs} | ${round.agentActionLatencyMs} | ${round.endToEndLatencyMs} | ${round.findColorLatencyMs} | ${round.frameAcquireWaitMs} | ${round.frameAnalysisMs} | ${round.roiLastFrameIntervalMs} | ${round.roiAverageFrameIntervalMs} | ${round.clickDispatchLatencyMs} | ${round.clickCompletionLatencyMs} | ${round.targetVisibleUiFps} | ${round.clickCompletedUiFps} | (${round.matchedX}, ${round.matchedY}) ${round.matchedHex} | ${round.frameSourceType} | ${round.clickProvider} |"
            )
            appendLine()
            appendLine("应用侧周期：")
            appendLine("```text")
            appendLine(round.buildApplicationTimelineAscii())
            appendLine("```")
            appendLine("Agent 侧流程：")
            appendLine("```text")
            appendLine(round.buildAgentTimelineAscii())
            appendLine("```")
        }
    }

    private companion object {
        val SCREENSHOT_TIMESTAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
        val FRAME_PROBE_PATTERN: Regex =
            Regex("""frame_probe_seq=(\d+)\s+frame_probe_hex=(#[0-9A-Fa-f]{6})""")
        val REACTION_TEST_PATTERN: Regex = Regex(
            """reaction_test_round=(\d+)\s+reaction_test_completed=(\d+)\s+reaction_test_state=([a-z_]+)\s+reaction_test_target_visible=(true|false)\s+reaction_test_target_hex=(#[0-9A-Fa-f]{6})\s+reaction_test_target_visible_at_ms=(-?\d+)\s+reaction_test_target_clicked_at_ms=(-?\d+)\s+reaction_test_last_latency_ms=(-?\d+)\s+reaction_test_avg_latency_ms=(-?\d+)\s+reaction_test_latencies_ms=([0-9,]+|none)"""
        )
        const val REACTION_STRESS_TOTAL_ROUNDS: Int = 5
        const val REACTION_TEST_TARGET_HEX: String = "#FF4DDB"
        val REACTION_TEST_BLOCK_IDS: List<String> = listOf(
            "reaction_block_1",
            "reaction_block_2",
            "reaction_block_3",
            "reaction_block_4",
            "reaction_block_5",
            "reaction_block_6",
        )
    }
}

private fun BenchmarkColorReactionRoundResponse.buildApplicationTimelineAscii(width: Int = 48): String =
    buildTimelineAscii(
        totalMs = endToEndLatencyMs.coerceAtLeast(1L),
        segments = listOf(
            TimelineSegment('F', findColorLatencyMs, "找色"),
            TimelineSegment('D', clickDispatchLatencyMs, "派发"),
            TimelineSegment('C', clickCompletionLatencyMs, "完成"),
        ),
        width = width,
    )

private fun BenchmarkColorReactionRoundResponse.buildAgentTimelineAscii(width: Int = 48): String {
    val waitMs = frameAcquireWaitMs.coerceAtLeast(0L)
    val analyzeMs = frameAnalysisMs.coerceAtLeast(0L)
    val observeOtherMs = (findColorLatencyMs - waitMs - analyzeMs).coerceAtLeast(0L)
    return buildTimelineAscii(
        totalMs = agentActionLatencyMs.coerceAtLeast(1L),
        segments = listOf(
            TimelineSegment('W', waitMs, "等帧"),
            TimelineSegment('A', analyzeMs, "分析"),
            TimelineSegment('O', observeOtherMs, "观察其他"),
            TimelineSegment('D', clickDispatchLatencyMs, "派发"),
        ),
        width = width,
    )
}

private data class TimelineSegment(
    val fill: Char,
    val durationMs: Long,
    val label: String,
)

private fun buildTimelineAscii(
    totalMs: Long,
    segments: List<TimelineSegment>,
    width: Int,
): String {
    if (segments.isEmpty()) {
        return "[${"-".repeat(width)}] total=${totalMs}ms"
    }
    val normalizedSegments = segments.map { it.copy(durationMs = it.durationMs.coerceAtLeast(0L)) }
    val safeTotal = totalMs.coerceAtLeast(1L)
    val segmentWidths = normalizedSegments.map { segment ->
        if (segment.durationMs <= 0L) 0 else ((segment.durationMs.toDouble() / safeTotal.toDouble()) * width).toInt().coerceAtLeast(1)
    }.toMutableList()
    var used = segmentWidths.sum()
    while (used > width) {
        val index = segmentWidths.indices.filter { segmentWidths[it] > 0 }.maxByOrNull { segmentWidths[it] } ?: break
        segmentWidths[index] -= 1
        used -= 1
    }
    while (used < width) {
        val index = normalizedSegments.indices.maxByOrNull { normalizedSegments[it].durationMs } ?: break
        segmentWidths[index] += 1
        used += 1
    }
    val bar = buildString {
        normalizedSegments.indices.forEach { index ->
            append(normalizedSegments[index].fill.toString().repeat(segmentWidths[index]))
        }
    }.padEnd(width, '-')
    val details = normalizedSegments.joinToString(" ") { "${it.fill}=${it.label}${it.durationMs}ms" }
    return "[$bar] total=${totalMs}ms $details"
}

private data class FrameProbeSnapshot(
    val sequence: Long,
    val hex: String,
    val bounds: UiNodeBounds,
)

private data class StreamProbeVerification(
    val sequence: Long,
    val expectedHex: String,
    val sampledHex: String,
    val frameSourceType: String,
)

private data class ReactionTestSnapshot(
    val round: Int,
    val completedRounds: Int,
    val state: String,
    val targetVisible: Boolean,
    val targetHex: String,
    val targetVisibleAtMs: Long,
    val targetClickedAtMs: Long,
    val lastLatencyMs: Long,
    val averageLatencyMs: Long,
    val latenciesMs: List<Long>,
)

private fun requireOkPayload(frame: JsonObject, command: String): JsonObject {
    val status = frame["status"]?.jsonPrimitive?.contentOrNull
    check(status == "ok") { "Agent returned non-ok status for $command: $frame" }
    return frame["payload"]?.jsonObject
        ?: error("Missing payload in $command response: $frame")
}

private fun JsonObject.requireString(key: String): String =
    this[key]?.jsonPrimitive?.contentOrNull ?: error("Missing string field: $key")

private fun JsonObject.requireInt(key: String): Int =
    this[key]?.jsonPrimitive?.intOrNull ?: error("Missing int field: $key")

private fun JsonObject.requireBoolean(key: String): Boolean =
    this[key]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
        ?: error("Missing boolean field: $key")

private fun JsonObject.optionalString(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull?.ifBlank { null }

private fun JsonObject.optionalInt(key: String): Int? =
    this[key]?.jsonPrimitive?.intOrNull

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
