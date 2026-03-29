package com.dazecake.autodroidx.runtime.shell

class ShellInputRuntime(
    private val shell: ShellCommandExecutor,
) {
    fun tap(x: Int, y: Int) {
        shell.run("input tap $x $y")
    }

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int?) {
        val command = buildString {
            append("input swipe $x1 $y1 $x2 $y2")
            durationMs?.let {
                append(' ')
                append(it)
            }
        }
        shell.run(command)
    }

    fun text(text: String) {
        shell.run("input text ${shell.quote(encodeInputText(text))}")
    }

    fun keyevent(keyevent: String) {
        shell.run("input keyevent ${shell.quote(keyevent)}")
    }

    private fun encodeInputText(text: String): String = buildString {
        for (ch in text) {
            when (ch) {
                ' ' -> append("%s")
                else -> append(ch)
            }
        }
    }
}
