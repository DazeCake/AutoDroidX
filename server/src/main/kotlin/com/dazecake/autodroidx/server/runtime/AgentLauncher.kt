package com.dazecake.autodroidx.server.runtime

import com.dazecake.autodroidx.server.adb.AdbClient
import com.dazecake.autodroidx.server.protocol.CurrentActivityResponse
import com.dazecake.autodroidx.server.protocol.DeviceInfoResponse
import com.dazecake.autodroidx.server.protocol.DumpUiResponse
import com.dazecake.autodroidx.server.protocol.HealthResponse
import com.dazecake.autodroidx.server.protocol.InputActionResponse
import com.dazecake.autodroidx.server.protocol.ProbeAgentResponse
import com.dazecake.autodroidx.server.protocol.ProtocolVersion
import com.dazecake.autodroidx.server.protocol.ScreenshotResponse
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class AgentLauncher(
    private val adbClient: AdbClient,
) {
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
