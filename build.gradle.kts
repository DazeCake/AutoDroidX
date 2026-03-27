import org.gradle.api.GradleException
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.Properties

// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.jetbrainsKotlinAndroid) apply false
    alias(libs.plugins.jetbrainsKotlinJvm) apply false
    alias(libs.plugins.androidLibrary) apply false
}

fun Project.loadAutoDroidXProperties(): Properties {
    val properties = Properties()
    val file = rootProject.file("autodroidx.properties")
    if (file.exists()) {
        file.inputStream().use(properties::load)
    }
    return properties
}

fun Project.resolveAdbExecutable(): String {
    val localProperties = loadAutoDroidXProperties()
    return providers.gradleProperty("autodroidx.adb").orNull
        ?: localProperties.getProperty("autodroidx.adb")
        ?: System.getenv("ADB")
        ?: if (System.getProperty("os.name").startsWith("Windows")) "adb.exe" else "adb"
}

fun parseConnectedSerials(output: String): List<String> = output
    .lineSequence()
    .drop(1)
    .map { it.trim() }
    .filter { it.isNotEmpty() }
    .mapNotNull { line ->
        val columns = line.split(Regex("\\s+"))
        if (columns.size >= 2 && columns[1] == "device") columns[0] else null
    }
    .toList()

fun Project.resolveJavaExecutable(): String {
    val localProperties = loadAutoDroidXProperties()
    return providers.gradleProperty("autodroidx.java").orNull
        ?: localProperties.getProperty("autodroidx.java")
        ?: System.getenv("JAVA_CMD")
        ?: if (System.getProperty("os.name").startsWith("Windows")) "java.exe" else "java"
}

val deviceSmokeTest = tasks.register("device_smoke_test") {
    group = "verification"
    description = "Builds the project, pushes the agent, runs end-to-end CLI smoke checks on a connected Android device, and writes a report."

    dependsOn(":agent:assembleDebug")
    dependsOn(":server:installDist")
    dependsOn(":server:test")

    doLast {
        val localProperties = project.loadAutoDroidXProperties()
        val adbExecutable = project.resolveAdbExecutable()
        val requestedSerial = providers.gradleProperty("autodroidx.serial").orNull
            ?: localProperties.getProperty("autodroidx.serial")
            ?: System.getenv("AUTODROIDX_SERIAL")

        val reportDirectory = layout.buildDirectory.dir("reports/device_smoke_test").get().asFile
        Files.createDirectories(reportDirectory.toPath())
        val reportFile = reportDirectory.resolve("report.txt")

        fun runProcess(
            name: String,
            command: List<String>,
            environment: Map<String, String> = emptyMap(),
        ): String {
            val process = try {
                ProcessBuilder(command)
                    .directory(project.projectDir)
                    .apply {
                        val processEnvironment = environment()
                        environment.forEach { (key, value) -> processEnvironment[key] = value }
                    }
                    .start()
            } catch (error: IOException) {
                throw GradleException(
                    buildString {
                        append("$name failed to start command '${command.first()}'. ")
                        append("Configure autodroidx.properties in the project root, ")
                        append("or pass -Pautodroidx.adb=/path/to/adb / -Pautodroidx.java=/path/to/java, ")
                        append("or export ADB / JAVA_CMD. ")
                        append("Original error: ${error.message}")
                    },
                    error,
                )
            }
            val stdoutText = process.inputStream.readBytes().toString(Charsets.UTF_8)
            val stderrText = process.errorStream.readBytes().toString(Charsets.UTF_8)
            val exitCode = process.waitFor()
            val combined = buildString {
                appendLine("=== $name ===")
                appendLine("command: ${command.joinToString(" ")}")
                appendLine("exitCode: $exitCode")
                if (stdoutText.isNotBlank()) {
                    appendLine("stdout:")
                    appendLine(stdoutText.trimEnd())
                }
                if (stderrText.isNotBlank()) {
                    appendLine("stderr:")
                    appendLine(stderrText.trimEnd())
                }
                appendLine()
            }
            reportFile.appendText(combined)
            if (exitCode != 0) {
                throw GradleException("$name failed. See ${reportFile.absolutePath}")
            }
            return stdoutText
        }

        reportFile.writeText(
            buildString {
                appendLine("AutoDroidX device smoke test")
                appendLine("projectDir: ${project.projectDir.absolutePath}")
                appendLine("requestedSerial: ${requestedSerial ?: "<auto>"}")
                appendLine()
            }
        )

        val adbDevicesOutput = runProcess(
            name = "adb_devices",
            command = listOf(adbExecutable, "devices"),
        )
        val resolvedSerial = requestedSerial ?: run {
            val connected = parseConnectedSerials(adbDevicesOutput)
            require(connected.isNotEmpty()) { "No online adb devices found." }
            require(connected.size == 1) {
                "Multiple online adb devices found (${connected.joinToString(", ")}). Use -Pautodroidx.serial=<serial>."
            }
            connected.first()
        }
        reportFile.appendText("resolvedSerial: $resolvedSerial\n\n")

        val agentApk = layout.projectDirectory.file("agent/build/outputs/apk/debug/agent-debug.apk").asFile
        require(agentApk.exists()) {
            "Missing agent APK at ${agentApk.absolutePath}. Run :agent:assembleDebug first."
        }

        runProcess(
            name = "push_agent",
            command = listOf(
                adbExecutable,
                "-s",
                resolvedSerial,
                "push",
                agentApk.absolutePath,
                "/data/local/tmp/autodroidx-agent.jar",
            ),
        )

        val javaExecutable = project.resolveJavaExecutable()
        val serverLibDirectory = layout.projectDirectory.dir("server/build/install/server/lib").asFile
        require(serverLibDirectory.exists()) {
            "Missing server installDist output at ${serverLibDirectory.absolutePath}. Run :server:installDist first."
        }
        val classpath = serverLibDirectory.listFiles()
            ?.filter { it.isFile && it.extension == "jar" }
            ?.sortedBy { it.name }
            ?.joinToString(File.pathSeparator) { it.absolutePath }
            ?: ""
        require(classpath.isNotBlank()) { "No server jars found in ${serverLibDirectory.absolutePath}" }

        fun runServerCommand(name: String, vararg args: String) {
            runProcess(
                name = name,
                command = buildList {
                    add(javaExecutable)
                    add("-cp")
                    add(classpath)
                    add("com.dazecake.autodroidx.server.MainKt")
                    addAll(args)
                    add("--serial")
                    add(resolvedSerial)
                },
            )
        }

        runServerCommand("server_health", "health")
        runServerCommand("server_device_info", "device_info")
        runServerCommand("server_launch_settings", "launch_app", "--package", "com.android.settings")
        runServerCommand("server_wait_settings_foreground", "wait_for_foreground_app", "--package", "com.android.settings", "--timeout-ms", "5000")
        runServerCommand("server_wait_ui_text_google", "wait_for_ui_text", "--text", "Google", "--timeout-ms", "5000")
        runServerCommand("server_screenshot", "screenshot")
        runServerCommand("server_smoke_settings", "smoke_settings")
        runServerCommand("server_home", "home")

        reportFile.appendText("result: SUCCESS\n")
        println("Device smoke test report: ${reportFile.absolutePath}")
    }
}

tasks.register("test") {
    group = "verification"
    description = "Runs the standard local verification flow without requiring a connected Android device."
    dependsOn(":agent:test")
    dependsOn(":server:test")
}

tasks.register("full_test") {
    group = "verification"
    description = "Runs local verification and the connected-device smoke test."
    dependsOn("test")
    dependsOn(deviceSmokeTest)
}
