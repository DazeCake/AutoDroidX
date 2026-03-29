package com.dazecake.autodroidx.runtime.shell

data class FocusedComponent(
    val packageName: String?,
    val activityName: String?,
    val componentName: String?,
    val source: String,
    val rawLine: String?,
)

open class ShellFocusedComponentRuntime(
    private val shell: ShellCommandExecutor,
) {
    open fun detectFocusedComponent(): FocusedComponent {
        val commands = listOf(
            "dumpsys window windows | grep -E 'mCurrentFocus|mFocusedApp'",
            "dumpsys activity activities | grep mResumedActivity",
        )

        for (command in commands) {
            val output = shell.run(command)
            val focused = output.firstNotNullOfOrNull(::parseComponentLine)
            if (focused != null) {
                return focused
            }
        }

        return FocusedComponent(
            packageName = null,
            activityName = null,
            componentName = null,
            source = "unavailable",
            rawLine = null,
        )
    }

    private fun parseComponentLine(line: String): FocusedComponent? {
        val componentMatch = COMPONENT_REGEX.find(line) ?: return null
        val componentName = componentMatch.value
        val slashIndex = componentName.indexOf('/')
        if (slashIndex <= 0 || slashIndex == componentName.lastIndex) {
            return null
        }

        val packageName = componentName.substring(0, slashIndex)
        val rawActivityName = componentName.substring(slashIndex + 1)
        val activityName = if (rawActivityName.startsWith('.')) {
            packageName + rawActivityName
        } else {
            rawActivityName
        }

        return FocusedComponent(
            packageName = packageName,
            activityName = activityName,
            componentName = "$packageName/$activityName",
            source = if (line.contains("mCurrentFocus") || line.contains("mFocusedApp")) {
                "window"
            } else {
                "activity"
            },
            rawLine = line.trim(),
        )
    }

    private companion object {
        val COMPONENT_REGEX = Regex("[A-Za-z0-9._\\$]+/[A-Za-z0-9._\\$]+")
    }
}
