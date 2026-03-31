package com.dazecake.autodroidx.runtime.root

import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.atomic.AtomicReference

/**
 * 常驻 root 输入桥。
 *
 * 由 `su -c app_process` 单独拉起后常驻运行，通过标准输入接收命令，
 * 避免每次点击都重新启动一次 `app_process`。
 */
object RootInputBridge {
    private val lastTapMetrics = AtomicReference<TapMetrics?>(null)

    @JvmStatic
    fun main(args: Array<String>) {
        val injector = ReflectionInputInjector()
        val uinputTapper = NativeUinputTapper()
        BufferedReader(InputStreamReader(System.`in`)).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                val command = line.trim()
                if (command.isEmpty()) {
                    continue
                }

                val response = runCatching {
                    handleCommand(injector, uinputTapper, command)
                }.getOrElse { error ->
                    CommandResponse(
                        shouldReply = true,
                        message = "error:${error::class.java.simpleName}:${error.message.orEmpty()}",
                    )
                }

                if (response.shouldReply) {
                    println(response.message)
                    System.out.flush()
                }
                if (command == "exit") {
                    break
                }
            }
        }
    }

    private fun handleCommand(
        injector: ReflectionInputInjector,
        uinputTapper: NativeUinputTapper,
        command: String,
    ): CommandResponse {
        val parts = command.split(' ').filter { it.isNotBlank() }
        require(parts.isNotEmpty()) { "missing command" }
        return when (parts[0]) {
            "ping" -> CommandResponse.replyOk()
            "uinput_prepare" -> {
                require(parts.size >= 3) { "uinput_prepare requires width height" }
                check(
                    uinputTapper.prepare(
                        width = parts[1].toInt(),
                        height = parts[2].toInt(),
                    )
                ) { "uinput prepare failed" }
                CommandResponse.replyOk()
            }
            "uinput_tap_async" -> {
                require(parts.size >= 5) { "uinput_tap_async requires x y width height" }
                val startedAtMs = android.os.SystemClock.elapsedRealtime()
                check(
                    uinputTapper.tap(
                        x = parts[1].toInt(),
                        y = parts[2].toInt(),
                        width = parts[3].toInt(),
                        height = parts[4].toInt(),
                    )
                ) { "uinput tap failed" }
                lastTapMetrics.set(
                    TapMetrics(
                        providerName = "root_uinput_direct_async",
                        durationMs = (android.os.SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L),
                    )
                )
                CommandResponse.noReply()
            }
            "uinput_tap_burst_async" -> {
                require(parts.size >= 7) { "uinput_tap_burst_async requires x y width height count intervalMs" }
                val x = parts[1].toInt()
                val y = parts[2].toInt()
                val width = parts[3].toInt()
                val height = parts[4].toInt()
                val count = parts[5].toInt()
                val intervalMs = parts[6].toLong()
                Thread {
                    runCatching {
                        check(
                            uinputTapper.tapBurst(
                                x = x,
                                y = y,
                                width = width,
                                height = height,
                                count = count,
                                intervalMs = intervalMs,
                            )
                        ) { "uinput tap burst failed" }
                    }
                }.start()
                CommandResponse.noReply()
            }
            "uinput_tap" -> {
                require(parts.size >= 5) { "uinput_tap requires x y width height" }
                val startedAtMs = android.os.SystemClock.elapsedRealtime()
                check(
                    uinputTapper.tap(
                        x = parts[1].toInt(),
                        y = parts[2].toInt(),
                        width = parts[3].toInt(),
                        height = parts[4].toInt(),
                    )
                ) { "uinput tap failed" }
                lastTapMetrics.set(
                    TapMetrics(
                        providerName = "root_uinput_direct",
                        durationMs = (android.os.SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L),
                    )
                )
                CommandResponse.replyOk()
            }
            "tap_async" -> {
                require(parts.size >= 3) { "tap_async requires x y" }
                val startedAtMs = android.os.SystemClock.elapsedRealtime()
                injector.tapAsync(parts[1].toInt(), parts[2].toInt())
                lastTapMetrics.set(
                    TapMetrics(
                        providerName = "root_bridge_async",
                        durationMs = (android.os.SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L),
                    )
                )
                CommandResponse.noReply()
            }
            "tap" -> {
                require(parts.size >= 3) { "tap requires x y" }
                val startedAtMs = android.os.SystemClock.elapsedRealtime()
                injector.tap(parts[1].toInt(), parts[2].toInt())
                lastTapMetrics.set(
                    TapMetrics(
                        providerName = "root_bridge",
                        durationMs = (android.os.SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L),
                    )
                )
                CommandResponse.replyOk()
            }
            "last_tap_metrics" -> {
                val metrics = lastTapMetrics.get()
                if (metrics == null) {
                    CommandResponse(shouldReply = true, message = "none")
                } else {
                    CommandResponse(
                        shouldReply = true,
                        message = "${metrics.providerName}|${metrics.durationMs}",
                    )
                }
            }
            "swipe" -> {
                require(parts.size >= 5) { "swipe requires x1 y1 x2 y2 [durationMs]" }
                injector.swipe(
                    x1 = parts[1].toInt(),
                    y1 = parts[2].toInt(),
                    x2 = parts[3].toInt(),
                    y2 = parts[4].toInt(),
                    durationMs = parts.getOrNull(5)?.toIntOrNull() ?: 250,
                )
                CommandResponse.replyOk()
            }
            "keyevent" -> {
                require(parts.size >= 2) { "keyevent requires code" }
                injector.keyevent(parts[1])
                CommandResponse.replyOk()
            }
            "exit" -> CommandResponse.replyOk()
            else -> error("unsupported bridge command: ${parts[0]}")
        }
    }

    private data class CommandResponse(
        val shouldReply: Boolean,
        val message: String,
    ) {
        companion object {
            fun replyOk(): CommandResponse = CommandResponse(shouldReply = true, message = "ok")
            fun noReply(): CommandResponse = CommandResponse(shouldReply = false, message = "")
        }
    }

    private data class TapMetrics(
        val providerName: String,
        val durationMs: Long,
    )
}
