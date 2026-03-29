package com.dazecake.autodroidx.runtime.shell

class ShellAppRuntime(
    private val shell: ShellCommandExecutor,
) {
    fun launchApp(packageName: String, activityName: String?) {
        val component = if (activityName != null) {
            if (activityName.startsWith('.')) "$packageName$activityName" else activityName
        } else {
            null
        }

        if (component != null) {
            shell.run("am start -n ${shell.quote("$packageName/$component")}")
        } else {
            shell.run("monkey -p ${shell.quote(packageName)} -c android.intent.category.LAUNCHER 1")
        }
    }

    fun stopApp(packageName: String) {
        shell.run("am force-stop ${shell.quote(packageName)}")
    }
}
