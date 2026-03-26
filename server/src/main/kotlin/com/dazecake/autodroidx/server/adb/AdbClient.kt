package com.dazecake.autodroidx.server.adb

import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

class AdbClient(
    private val adbExecutable: String = AdbLocator.resolve(),
) {
    fun listDevices(): List<AdbDevice> {
        val result = execute(listOf("devices", "-l"))
        require(result.exitCode == 0) {
            "adb devices failed: ${result.stderr.joinToString("\n")}"
        }

        return result.stdout
            .drop(1)
            .filter { it.isNotBlank() }
            .map { line ->
                val parts = line.trim().split(Regex("\\s+"))
                val serial = parts.first()
                val state = parts.getOrElse(1) { "unknown" }
                val details = parts.drop(2)
                    .mapNotNull { token ->
                        val separatorIndex = token.indexOf(':')
                        if (separatorIndex <= 0) {
                            null
                        } else {
                            token.substring(0, separatorIndex) to token.substring(separatorIndex + 1)
                        }
                    }.toMap()
                AdbDevice(serial, state, details)
            }
    }

    fun shell(serial: String, command: String, timeoutSeconds: Long = 30): ProcessResult =
        execute(listOf("-s", serial, "shell", command), timeoutSeconds)

    fun forward(serial: String, localPort: Int, remotePort: Int): ProcessResult =
        execute(listOf("-s", serial, "forward", "tcp:$localPort", "tcp:$remotePort"))

    fun removeForward(serial: String, localPort: Int): ProcessResult =
        execute(listOf("-s", serial, "forward", "--remove", "tcp:$localPort"))

    fun pull(serial: String, remotePath: String, localPath: String, timeoutSeconds: Long = 30): ProcessResult =
        execute(listOf("-s", serial, "pull", remotePath, localPath), timeoutSeconds)

    fun startServe(serial: String, remotePort: Int): ProcessResult =
        shell(
            serial = serial,
            command = "rm -rf /data/local/tmp/oat /data/dalvik-cache/*autodroidx-agent* 2>/dev/null || true; CLASSPATH=/data/local/tmp/autodroidx-agent.jar app_process / com.dazecake.autodroidx.Main serve --port=$remotePort >/data/local/tmp/adx-agent-server.log 2>&1 &",
            timeoutSeconds = 10,
        )

    private fun execute(arguments: List<String>, timeoutSeconds: Long = 15): ProcessResult {
        val process = ProcessBuilder(listOf(adbExecutable) + arguments)
            .redirectErrorStream(false)
            .start()

        val stdout = process.inputStream.readLines()
        val stderr = process.errorStream.readLines()

        val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        check(finished) {
            process.destroyForcibly()
            "adb command timed out: ${arguments.joinToString(" ")}"
        }

        return ProcessResult(
            exitCode = process.exitValue(),
            stdout = stdout,
            stderr = stderr,
        )
    }

    private fun java.io.InputStream.readLines(): List<String> {
        BufferedReader(InputStreamReader(this)).use { reader ->
            return reader.readLines()
        }
    }
}
