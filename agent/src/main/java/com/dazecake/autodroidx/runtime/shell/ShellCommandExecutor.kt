package com.dazecake.autodroidx.runtime.shell

open class ShellCommandExecutor {
    open fun run(command: String): List<String> {
        val process = ProcessBuilder("/system/bin/sh", "-c", command)
            .redirectErrorStream(true)
            .start()
        val lines = process.inputStream.bufferedReader().use { it.readLines() }
        val exitCode = process.waitFor()
        check(exitCode == 0) {
            "Shell command failed ($exitCode): $command\n${lines.joinToString("\n")}"
        }
        return lines
    }

    fun quote(value: String): String =
        "'" + value.replace("'", "'\"'\"'") + "'"
}
