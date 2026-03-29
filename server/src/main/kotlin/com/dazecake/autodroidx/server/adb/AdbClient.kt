package com.dazecake.autodroidx.server.adb

import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class AdbClient(
    private val adbExecutable: String = AdbLocator.resolve(),
) {
    fun ensureAgentArtifact(serial: String): Boolean {
        val localArtifact = resolveLocalAgentArtifact() ?: return false
        if (!localArtifact.exists()) {
            return false
        }

        val localDigest = localArtifact.inputStream().use(::computeMd5)
        val remoteDigest = readRemoteAgentArtifactMd5(serial)
        if (remoteDigest.equals(localDigest, ignoreCase = true)) {
            return false
        }

        val pushResult = push(
            serial = serial,
            localPath = localArtifact.absolutePath,
            remotePath = REMOTE_AGENT_ARTIFACT_PATH,
            timeoutSeconds = 60,
        )
        require(pushResult.exitCode == 0) {
            "adb push agent artifact failed: ${pushResult.stderr.joinToString("\n")}"
        }
        return true
    }

    fun readAgentServerLog(serial: String): String =
        shell(serial, "cat /data/local/tmp/adx-agent-server.log 2>/dev/null || true")
            .stdout
            .joinToString("\n")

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

    fun push(serial: String, localPath: String, remotePath: String, timeoutSeconds: Long = 30): ProcessResult =
        execute(listOf("-s", serial, "push", localPath, remotePath), timeoutSeconds)

    fun startServe(serial: String, remotePort: Int): ProcessResult =
        run {
            ensureAgentArtifact(serial)
            shell(
                serial = serial,
                command = buildString {
                    append("LOCK_DIR=/data/local/tmp/adx-agent-start.lock; ")
                    append("until mkdir ${'$'}LOCK_DIR 2>/dev/null; do sleep 0.1; done; ")
                    append("trap 'rmdir ${'$'}LOCK_DIR' EXIT; ")
                    append("if toybox nc 127.0.0.1 $remotePort -w 1 </dev/null >/dev/null 2>&1; then exit 0; fi; ")
                    append("rm -rf /data/local/tmp/oat /data/dalvik-cache/*autodroidx-agent* 2>/dev/null || true; ")
                    append("CLASSPATH=$REMOTE_AGENT_ARTIFACT_PATH app_process / com.dazecake.autodroidx.Main serve --port=$remotePort >/data/local/tmp/adx-agent-server.log 2>&1 & ")
                    append("for _ in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20; do ")
                    append("if toybox nc 127.0.0.1 $remotePort -w 1 </dev/null >/dev/null 2>&1; then exit 0; fi; ")
                    append("sleep 0.25; ")
                    append("done; ")
                    append("exit 1")
                },
                timeoutSeconds = 10,
            )
        }

    fun stopServe(serial: String, remotePort: Int): ProcessResult =
        shell(
            serial = serial,
            command = buildString {
                append("PID=$(toybox netstat -tlpn 2>/dev/null | grep ':$remotePort ' | awk '{print \$7}' | cut -d/ -f1 | head -n1); ")
                append("if [ -n \"${'$'}PID\" ]; then kill -9 ${'$'}PID >/dev/null 2>&1 || true; fi; ")
                append("rm -rf /data/local/tmp/oat /data/dalvik-cache/*autodroidx-agent* 2>/dev/null || true")
            },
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

    private fun readRemoteAgentArtifactMd5(serial: String): String {
        val process = ProcessBuilder(
            adbExecutable,
            "-s",
            serial,
            "exec-out",
            "cat",
            REMOTE_AGENT_ARTIFACT_PATH,
        )
            .redirectErrorStream(false)
            .start()

        val digest = runCatching {
            process.inputStream.use(::computeMd5)
        }.getOrElse {
            process.destroyForcibly()
            return ""
        }
        val stderr = process.errorStream.readLines()
        val finished = process.waitFor(30, TimeUnit.SECONDS)
        if (!finished || process.exitValue() != 0) {
            process.destroyForcibly()
            return ""
        }
        if (stderr.any { it.contains("No such file", ignoreCase = true) }) {
            return ""
        }
        return digest
    }

    private fun resolveLocalAgentArtifact(): File? {
        val workingDirectory = File(System.getProperty("user.dir"))
        generateSequence(workingDirectory) { current -> current.parentFile }
            .take(6)
            .forEach { base ->
                val candidate = File(base, LOCAL_AGENT_ARTIFACT_RELATIVE_PATH)
                if (candidate.exists()) {
                    return candidate
                }
            }
        return null
    }

    private fun computeMd5(input: java.io.InputStream): String {
        val digest = MessageDigest.getInstance("MD5")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val bytesRead = input.read(buffer)
            if (bytesRead < 0) {
                break
            }
            digest.update(buffer, 0, bytesRead)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val REMOTE_AGENT_ARTIFACT_PATH: String = "/data/local/tmp/autodroidx-agent.jar"
        const val LOCAL_AGENT_ARTIFACT_RELATIVE_PATH: String = "agent/build/outputs/apk/debug/agent-debug.apk"
    }
}
