package com.dazecake.autodroidx.runtime.root

import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * 常驻 root 输入桥。
 *
 * 由 `su -c app_process` 单独拉起后常驻运行，通过标准输入接收命令，
 * 避免每次点击都重新启动一次 `app_process`。
 */
object RootInputBridge {
    @JvmStatic
    fun main(args: Array<String>) {
        val injector = ReflectionInputInjector()
        BufferedReader(InputStreamReader(System.`in`)).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                val command = line.trim()
                if (command.isEmpty()) {
                    continue
                }

                val response = runCatching {
                    handleCommand(injector, command)
                    "ok"
                }.getOrElse { error ->
                    "error:${error::class.java.simpleName}:${error.message.orEmpty()}"
                }

                println(response)
                System.out.flush()
                if (command == "exit") {
                    break
                }
            }
        }
    }

    private fun handleCommand(injector: ReflectionInputInjector, command: String) {
        val parts = command.split(' ').filter { it.isNotBlank() }
        require(parts.isNotEmpty()) { "missing command" }
        when (parts[0]) {
            "ping" -> Unit
            "tap" -> {
                require(parts.size >= 3) { "tap requires x y" }
                injector.tap(parts[1].toInt(), parts[2].toInt())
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
            }
            "keyevent" -> {
                require(parts.size >= 2) { "keyevent requires code" }
                injector.keyevent(parts[1])
            }
            "exit" -> Unit
            else -> error("unsupported bridge command: ${parts[0]}")
        }
    }
}
