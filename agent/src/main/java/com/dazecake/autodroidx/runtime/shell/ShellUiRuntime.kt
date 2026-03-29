package com.dazecake.autodroidx.runtime.shell

data class ScreenshotMetadata(
    val remotePath: String,
    val format: String,
    val bytes: Int,
)

open class ShellUiRuntime(
    private val shell: ShellCommandExecutor,
) {
    fun dumpUiXml(): String {
        val dumpPath = "/data/local/tmp/adx-ui.xml"
        shell.run("uiautomator dump $dumpPath >/dev/null")
        return shell.run("cat $dumpPath").joinToString("\n")
    }

    open fun screenshot(): ScreenshotMetadata {
        val screenshotPath = "/data/local/tmp/adx-screenshot.png"
        shell.run("screencap -p $screenshotPath")
        val bytes = shell.run("wc -c < $screenshotPath")
            .firstOrNull()
            ?.trim()
            ?.toIntOrNull()
            ?: error("Unable to determine screenshot size.")
        return ScreenshotMetadata(
            remotePath = screenshotPath,
            format = "png",
            bytes = bytes,
        )
    }
}
