package com.dazecake.autodroidx.runtime.root

import com.dazecake.autodroidx.runtime.shell.ScreenshotMetadata
import com.dazecake.autodroidx.runtime.shell.ShellCommandExecutor
import com.dazecake.autodroidx.runtime.RoutingPolicy
import android.os.SystemClock
import com.dazecake.autodroidx.utils.Log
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

data class RootTapMetrics(
    val providerName: String,
    val durationMs: Long,
)

interface RootRuntime {
    fun state(): RootRuntimeState
    fun screenshot(): ScreenshotMetadata?
    fun inputTap(x: Int, y: Int): RootOperationResult?
    fun inputTap(x: Int, y: Int, providerHint: String?): RootOperationResult? = inputTap(x, y)
    fun inputSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int?): RootOperationResult?
    fun inputText(text: String): RootOperationResult?
    fun inputKeyevent(keyevent: String): RootOperationResult?
    fun prewarm(): RootRuntimeState = state()
    fun lastTapMetrics(): RootTapMetrics? = null
}

class DefaultRootRuntime(
    private val shell: ShellCommandExecutor,
    private val agentJarPath: String = "/data/local/tmp/autodroidx-agent.jar",
    private val reflectionEntryClass: String = "com.dazecake.autodroidx.runtime.root.RootInputCli",
    private val bridgeEntryClass: String = "com.dazecake.autodroidx.runtime.root.RootInputBridge",
    private val evdevTapper: NativeEvdevTapper = NativeEvdevTapper(),
) : RootRuntime {
    @Volatile
    private var cachedState: CachedRootState? = null

    @Volatile
    private var bridgeSession: RootBridgeSession? = null

    @Volatile
    private var cachedDisplaySize: CachedDisplaySize? = null

    @Volatile
    private var preparedUinputState: PreparedUinputState? = null

    @Volatile
    private var lastTapMetricsSnapshot: RootTapMetrics? = null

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
            runCatching { ensureUinputPrepared(currentDisplaySize()) }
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
        return inputTap(x, y, providerHint = null)
    }

    override fun inputTap(x: Int, y: Int, providerHint: String?): RootOperationResult? {
        if (!isRootAvailable()) {
            return null
        }

        providerHint?.let { hintedProvider ->
            return performTapWithProvider(x, y, hintedProvider)
        }

        val attemptedErrors = linkedMapOf<String, String>()
        for (provider in RoutingPolicy.RootTapProviderOrder.PERFORMANCE_DESCENDING) {
            val result = runCatching {
                performTapWithProvider(x, y, provider)
            }
            if (result.isSuccess) {
                return result.getOrThrow()
            }
            attemptedErrors[provider] = result.exceptionOrNull()?.message.orEmpty()
        }
        error(
            buildString {
                append("all root tap providers failed")
                if (attemptedErrors.isNotEmpty()) {
                    append(": ")
                    append(attemptedErrors.entries.joinToString("; ") { "${it.key}=${it.value}" })
                }
            }
        )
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

    override fun lastTapMetrics(): RootTapMetrics? {
        val bridgeMetrics = runCatching {
            val session = bridgeSession?.takeIf { it.isAlive() } ?: return@runCatching null
            parseTapMetrics(session.send("last_tap_metrics"))
        }.getOrNull()
        return bridgeMetrics ?: lastTapMetricsSnapshot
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

    private fun currentDisplaySize(): DisplaySize =
        cachedDisplaySize
            ?.takeIf { !it.isExpired() }
            ?.size
            ?: readDisplaySize().also { size ->
                cachedDisplaySize = CachedDisplaySize(
                    size = size,
                    checkedAtMs = android.os.SystemClock.elapsedRealtime(),
                )
            }

    private fun readDisplaySize(): DisplaySize {
        val output = shell.run("wm size")
        val line = output.firstOrNull { it.contains("Override size:") }
            ?: output.firstOrNull { it.contains("Physical size:") }
            ?: error("wm size returned no display size: ${output.joinToString(" | ")}")
        val rawSize = line.substringAfter(':').trim()
        val parts = rawSize.split('x')
        require(parts.size == 2) { "Invalid wm size output: $line" }
        val width = parts[0].trim().toInt()
        val height = parts[1].trim().toInt()
        return DisplaySize(width = width, height = height)
    }

    @Synchronized
    private fun runBridgeCommand(command: String) {
        val session = bridgeSession?.takeIf { it.isAlive() } ?: startBridgeSession().also {
            bridgeSession = it
            preparedUinputState = null
        }
        val response = session.send(command)
        check(response == "ok") { "Root bridge command failed: $response" }
    }

    @Synchronized
    private fun runBridgeCommandNoWait(command: String) {
        val session = bridgeSession?.takeIf { it.isAlive() } ?: startBridgeSession().also {
            bridgeSession = it
            preparedUinputState = null
        }
        session.sendNoWait(command)
    }

    @Synchronized
    private fun ensureUinputPrepared(size: DisplaySize) {
        val session = bridgeSession?.takeIf { it.isAlive() } ?: startBridgeSession().also {
            bridgeSession = it
            preparedUinputState = null
        }
        val currentPrepared = preparedUinputState
        if (currentPrepared?.matches(session = session, size = size) == true) {
            return
        }
        val response = session.send("uinput_prepare ${size.width} ${size.height}")
        check(response == "ok") { "Root bridge uinput prepare failed: $response" }
        // Give InputReader time to finish device reset / viewport mapping before the first tap.
        SystemClock.sleep(UINPUT_PREPARE_SETTLE_MS)
        preparedUinputState = PreparedUinputState(
            session = session,
            width = size.width,
            height = size.height,
        )
    }

    private fun startBridgeSession(): RootBridgeSession {
        val startedAtMs = SystemClock.elapsedRealtime()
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
        Log.i("root_bridge session_started startupMs=${SystemClock.elapsedRealtime() - startedAtMs}")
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

    private data class DisplaySize(
        val width: Int,
        val height: Int,
    )

    private data class CachedDisplaySize(
        val size: DisplaySize,
        val checkedAtMs: Long,
    ) {
        fun isExpired(nowMs: Long = android.os.SystemClock.elapsedRealtime()): Boolean =
            nowMs - checkedAtMs > DISPLAY_SIZE_CACHE_TTL_MS
    }

    private data class PreparedUinputState(
        val session: RootBridgeSession,
        val width: Int,
        val height: Int,
    ) {
        fun matches(session: RootBridgeSession, size: DisplaySize): Boolean =
            this.session === session && width == size.width && height == size.height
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

        fun sendNoWait(command: String) {
            writer.write(command)
            writer.newLine()
            writer.flush()
        }
    }

    private companion object {
        const val ROOT_STATE_CACHE_TTL_MS: Long = 60_000
        const val DISPLAY_SIZE_CACHE_TTL_MS: Long = 60_000
        const val UINPUT_PREPARE_SETTLE_MS: Long = 80
        const val ROOT_TAP_PROVIDER_EVDEV_DIRECT: String = "root_evdev_direct"
        const val ROOT_TAP_PROVIDER_UINPUT_DIRECT: String = "root_uinput_direct"
        const val ROOT_TAP_PROVIDER_UINPUT_DIRECT_ASYNC: String = "root_uinput_direct_async"
    }

    private fun performTapWithProvider(x: Int, y: Int, provider: String): RootOperationResult =
        when (provider) {
            ROOT_TAP_PROVIDER_EVDEV_DIRECT -> {
                val size = currentDisplaySize()
                val startedAtMs = SystemClock.elapsedRealtime()
                val detail = evdevTapper.tap(
                    x = x,
                    y = y,
                    displayWidth = size.width,
                    displayHeight = size.height,
                ) ?: error(
                    "evdev direct tap failed device=${evdevTapper.describeTouchDevice() ?: "unavailable"}"
                )
                recordTapMetrics(ROOT_TAP_PROVIDER_EVDEV_DIRECT, startedAtMs)
                RootOperationResult(
                    providerName = ROOT_TAP_PROVIDER_EVDEV_DIRECT,
                    detail = detail,
                )
            }
            ROOT_TAP_PROVIDER_UINPUT_DIRECT -> {
                val size = currentDisplaySize()
                ensureUinputPrepared(size)
                val startedAtMs = SystemClock.elapsedRealtime()
                runBridgeCommand("uinput_tap $x $y ${size.width} ${size.height}")
                recordTapMetrics(ROOT_TAP_PROVIDER_UINPUT_DIRECT, startedAtMs)
                RootOperationResult(
                    providerName = ROOT_TAP_PROVIDER_UINPUT_DIRECT,
                    detail = "display=${size.width}x${size.height}",
                )
            }
            ROOT_TAP_PROVIDER_UINPUT_DIRECT_ASYNC -> {
                val size = currentDisplaySize()
                ensureUinputPrepared(size)
                runBridgeCommandNoWait("uinput_tap_async $x $y ${size.width} ${size.height}")
                RootOperationResult(
                    providerName = ROOT_TAP_PROVIDER_UINPUT_DIRECT_ASYNC,
                    detail = "display=${size.width}x${size.height}",
                )
            }
            "root_bridge_async" -> {
                runBridgeCommandNoWait("tap_async $x $y")
                RootOperationResult(providerName = "root_bridge_async")
            }
            "root_reflection_async" -> {
                runReflectionCommand("tap_async", x.toString(), y.toString())
                RootOperationResult(providerName = "root_reflection_async")
            }
            "root_shell" -> {
                runRootInput("input tap $x $y")
                RootOperationResult(providerName = "root_shell")
            }
            else -> error("Unsupported root tap provider: $provider")
        }

    private fun recordTapMetrics(providerName: String, startedAtMs: Long) {
        lastTapMetricsSnapshot = RootTapMetrics(
            providerName = providerName,
            durationMs = (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L),
        )
    }

    private fun parseTapMetrics(raw: String): RootTapMetrics? {
        if (raw.isBlank() || raw == "none") {
            return null
        }
        val provider = raw.substringBefore('|').ifBlank { return null }
        val durationMs = raw.substringAfter('|', missingDelimiterValue = "").toLongOrNull() ?: return null
        return RootTapMetrics(providerName = provider, durationMs = durationMs)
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

    override fun lastTapMetrics(): RootTapMetrics? = null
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
