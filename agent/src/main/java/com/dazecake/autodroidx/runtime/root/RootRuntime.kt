package com.dazecake.autodroidx.runtime.root

import com.dazecake.autodroidx.runtime.shell.ScreenshotMetadata
import com.dazecake.autodroidx.runtime.shell.ShellCommandExecutor
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter

data class RootRuntimeState(
    val enabled: Boolean,
    val providerName: String,
    val detail: String? = null,
)

data class RootOperationResult(
    val providerName: String,
    val detail: String? = null,
)

interface RootRuntime {
    fun state(): RootRuntimeState
    fun screenshot(): ScreenshotMetadata?
    fun inputTap(x: Int, y: Int): RootOperationResult?
    fun inputSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int?): RootOperationResult?
    fun inputText(text: String): RootOperationResult?
    fun inputKeyevent(keyevent: String): RootOperationResult?
    fun prewarm(): RootRuntimeState = state()
}

class DefaultRootRuntime(
    private val shell: ShellCommandExecutor,
    private val agentJarPath: String = "/data/local/tmp/autodroidx-agent.jar",
    private val reflectionEntryClass: String = "com.dazecake.autodroidx.runtime.root.RootInputCli",
    private val bridgeEntryClass: String = "com.dazecake.autodroidx.runtime.root.RootInputBridge",
) : RootRuntime {
    @Volatile
    private var cachedState: CachedRootState? = null

    @Volatile
    private var bridgeSession: RootBridgeSession? = null

    override fun state(): RootRuntimeState {
        val available = isRootAvailable()
        return RootRuntimeState(
            enabled = available,
            providerName = "root",
            detail = if (available) "root_available" else "root_unavailable",
        )
    }

    override fun prewarm(): RootRuntimeState {
        val state = state()
        if (state.enabled) {
            runCatching { runBridgeCommand("ping") }
        }
        return state
    }

    override fun screenshot(): ScreenshotMetadata? {
        if (!isRootAvailable()) {
            return null
        }

        val screenshotPath = "/data/local/tmp/adx-screenshot-root.png"
        runAsRoot("screencap -p $screenshotPath")
        val bytes = runAsRoot("wc -c < $screenshotPath")
            .firstOrNull()
            ?.trim()
            ?.toIntOrNull()
            ?: return null
        return ScreenshotMetadata(
            remotePath = screenshotPath,
            format = "png",
            bytes = bytes,
        )
    }

    override fun inputTap(x: Int, y: Int): RootOperationResult? {
        if (!isRootAvailable()) {
            return null
        }

        return runCatching {
            runBridgeCommand("tap $x $y")
            RootOperationResult(providerName = "root_bridge")
        }.getOrElse {
            runCatching {
                runReflectionCommand("tap", x.toString(), y.toString())
                RootOperationResult(
                    providerName = "root_reflection",
                    detail = "bridge_fallback:${it.message.orEmpty()}",
                )
            }.getOrElse { reflectionError ->
                runRootInput("input tap $x $y")
                RootOperationResult(
                    providerName = "root_shell",
                    detail = reflectionError.message ?: it.message,
                )
            }
        }
    }

    override fun inputSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int?): RootOperationResult? {
        if (!isRootAvailable()) {
            return null
        }

        val args = buildList {
            add("swipe")
            add(x1.toString())
            add(y1.toString())
            add(x2.toString())
            add(y2.toString())
            durationMs?.let { add(it.toString()) }
        }

        return runCatching {
            runBridgeCommand(args.joinToString(" "))
            RootOperationResult(providerName = "root_bridge")
        }.getOrElse {
            runCatching {
                runReflectionCommand(*args.toTypedArray())
                RootOperationResult(
                    providerName = "root_reflection",
                    detail = "bridge_fallback:${it.message.orEmpty()}",
                )
            }.getOrElse { reflectionError ->
                val shellCommand = buildString {
                    append("input swipe $x1 $y1 $x2 $y2")
                    durationMs?.let { append(" $it") }
                }
                runRootInput(shellCommand)
                RootOperationResult(
                    providerName = "root_shell",
                    detail = reflectionError.message ?: it.message,
                )
            }
        }
    }

    override fun inputText(text: String): RootOperationResult? {
        if (!isRootAvailable()) {
            return null
        }

        runRootInput("input text ${shell.quote(encodeInputText(text))}")
        return RootOperationResult(providerName = "root_shell")
    }

    override fun inputKeyevent(keyevent: String): RootOperationResult? {
        if (!isRootAvailable()) {
            return null
        }

        return runCatching {
            runBridgeCommand("keyevent $keyevent")
            RootOperationResult(providerName = "root_bridge")
        }.getOrElse {
            runCatching {
                runReflectionCommand("keyevent", keyevent)
                RootOperationResult(
                    providerName = "root_reflection",
                    detail = "bridge_fallback:${it.message.orEmpty()}",
                )
            }.getOrElse { reflectionError ->
                runRootInput("input keyevent ${shell.quote(keyevent)}")
                RootOperationResult(
                    providerName = "root_shell",
                    detail = reflectionError.message ?: it.message,
                )
            }
        }
    }

    private fun isRootAvailable(): Boolean =
        cachedState
            ?.takeIf { !it.isExpired() }
            ?.available
            ?: runCatching {
                runAsRoot("id")
                    .joinToString("\n")
                    .contains("uid=0")
            }.getOrDefault(false).also { available ->
                cachedState = CachedRootState(
                    available = available,
                    detail = if (available) "root_available" else "root_unavailable",
                    checkedAtMs = android.os.SystemClock.elapsedRealtime(),
                )
            }

    private fun runRootInput(command: String): List<String> = runAsRoot(command)

    private fun runAsRoot(command: String): List<String> =
        shell.run("su -c ${shell.quote(command)}")

    private fun runReflectionCommand(vararg args: String): List<String> {
        val command = buildString {
            append("CLASSPATH=$agentJarPath app_process / ")
            append(reflectionEntryClass)
            args.forEach { argument ->
                append(' ')
                append(shell.quote(argument))
            }
        }
        return runAsRoot(command)
    }

    @Synchronized
    private fun runBridgeCommand(command: String) {
        val session = bridgeSession?.takeIf { it.isAlive() } ?: startBridgeSession().also {
            bridgeSession = it
        }
        val response = session.send(command)
        check(response == "ok") { "Root bridge command failed: $response" }
    }

    private fun startBridgeSession(): RootBridgeSession {
        val process = ProcessBuilder(
            "/system/bin/sh",
            "-c",
            "su -c ${shell.quote("CLASSPATH=$agentJarPath app_process / $bridgeEntryClass")}",
        )
            .redirectErrorStream(true)
            .start()
        val session = RootBridgeSession(
            process = process,
            writer = BufferedWriter(OutputStreamWriter(process.outputStream)),
            reader = BufferedReader(InputStreamReader(process.inputStream)),
        )
        val pingResponse = session.send("ping")
        check(pingResponse == "ok") { "Root bridge ping failed: $pingResponse" }
        return session
    }

    private data class CachedRootState(
        val available: Boolean,
        val detail: String,
        val checkedAtMs: Long,
    ) {
        fun isExpired(nowMs: Long = android.os.SystemClock.elapsedRealtime()): Boolean =
            nowMs - checkedAtMs > ROOT_STATE_CACHE_TTL_MS
    }

    private class RootBridgeSession(
        private val process: Process,
        private val writer: BufferedWriter,
        private val reader: BufferedReader,
    ) {
        fun isAlive(): Boolean = process.isAlive

        fun send(command: String): String {
            writer.write(command)
            writer.newLine()
            writer.flush()
            return reader.readLine() ?: error("Root bridge closed unexpectedly")
        }
    }

    private companion object {
        const val ROOT_STATE_CACHE_TTL_MS: Long = 5_000
    }
}

class UnavailableRootRuntime : RootRuntime {
    override fun state(): RootRuntimeState = RootRuntimeState(
        enabled = false,
        providerName = "root",
        detail = "not_implemented",
    )

    override fun screenshot(): ScreenshotMetadata? = null

    override fun inputTap(x: Int, y: Int): RootOperationResult? = null

    override fun inputSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int?): RootOperationResult? = null

    override fun inputText(text: String): RootOperationResult? = null

    override fun inputKeyevent(keyevent: String): RootOperationResult? = null
}

private fun encodeInputText(text: String): String = buildString {
    text.forEach { char ->
        when (char) {
            ' ' -> append("%s")
            '&' -> append("\\&")
            '<' -> append("\\<")
            '>' -> append("\\>")
            '\'' -> append("\\'")
            '"' -> append("\\\"")
            else -> append(char)
        }
    }
}
