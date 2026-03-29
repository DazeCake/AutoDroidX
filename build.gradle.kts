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
    alias(libs.plugins.jetbrainsKotlinSerialization) apply false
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
    dependsOn(":test_app:assembleDebug")

    doLast {
        val localProperties = project.loadAutoDroidXProperties()
        val adbExecutable = project.resolveAdbExecutable()
        val requestedSerial = providers.gradleProperty("autodroidx.serial").orNull
            ?: localProperties.getProperty("autodroidx.serial")
            ?: System.getenv("AUTODROIDX_SERIAL")

        val reportDirectory = layout.buildDirectory.dir("reports/device_smoke_test").get().asFile
        Files.createDirectories(reportDirectory.toPath())
        val reportFile = reportDirectory.resolve("report.txt")

        fun logStep(message: String) {
            println("🧪 [真机冒烟测试] $message")
        }

        fun logOk(message: String) {
            println("✅ [真机冒烟测试] $message")
        }

        fun logWarn(message: String) {
            println("⚠️ [真机冒烟测试] $message")
        }

        fun runProcess(
            name: String,
            command: List<String>,
            displayName: String = name,
            environment: Map<String, String> = emptyMap(),
        ): String {
            logStep("执行 $displayName")
            val process = try {
                ProcessBuilder(command)
                    .directory(project.projectDir)
                    .apply {
                        val processEnvironment = environment()
                        processEnvironment.putIfAbsent("LANG", "en_US.UTF-8")
                        processEnvironment.putIfAbsent("LC_ALL", "en_US.UTF-8")
                        environment.forEach { (key, value) -> processEnvironment[key] = value }
                    }
                    .start()
            } catch (error: IOException) {
                throw GradleException(
                    buildString {
                        append("$displayName 启动失败，无法执行命令 '${command.first()}'. ")
                        append("请在项目根目录配置 autodroidx.properties，")
                        append("或传入 -Pautodroidx.adb=/path/to/adb / -Pautodroidx.java=/path/to/java，")
                        append("或导出环境变量 ADB / JAVA_CMD。")
                        append("原始错误: ${error.message}")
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
                logWarn("$displayName 失败，详见 ${reportFile.absolutePath}")
                throw GradleException("$displayName 失败，详见 ${reportFile.absolutePath}")
            }
            logOk("$displayName 完成")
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
        logStep("准备真机冒烟测试环境")

        val adbDevicesOutput = runProcess(
            name = "adb_devices",
            command = listOf(adbExecutable, "devices"),
            displayName = "检查在线设备",
        )
        val resolvedSerial = requestedSerial ?: run {
            val connected = parseConnectedSerials(adbDevicesOutput)
            require(connected.isNotEmpty()) { "未发现在线 adb 设备。" }
            require(connected.size == 1) {
                "检测到多个在线 adb 设备（${connected.joinToString(", ")}），请使用 -Pautodroidx.serial=<serial> 指定目标设备。"
            }
            connected.first()
        }
        reportFile.appendText("resolvedSerial: $resolvedSerial\n\n")
        logOk("当前设备: $resolvedSerial")

        val agentApk = layout.projectDirectory.file("agent/build/outputs/apk/debug/agent-debug.apk").asFile
        require(agentApk.exists()) {
            "未找到 agent APK: ${agentApk.absolutePath}，请先执行 :agent:assembleDebug。"
        }
        val testAppApk = layout.projectDirectory.file("test_app/build/outputs/apk/debug/test_app-debug.apk").asFile
        require(testAppApk.exists()) {
            "未找到测试应用 APK: ${testAppApk.absolutePath}，请先执行 :test_app:assembleDebug。"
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
            displayName = "推送 agent 产物",
        )

        runProcess(
            name = "install_test_app",
            command = listOf(
                adbExecutable,
                "-s",
                resolvedSerial,
                "install",
                "-r",
                testAppApk.absolutePath,
            ),
            displayName = "安装测试应用",
        )

        val javaExecutable = project.resolveJavaExecutable()
        val serverLibDirectory = layout.projectDirectory.dir("server/build/install/server/lib").asFile
        require(serverLibDirectory.exists()) {
            "未找到 server installDist 输出: ${serverLibDirectory.absolutePath}，请先执行 :server:installDist。"
        }
        val classpath = serverLibDirectory.listFiles()
            ?.filter { it.isFile && it.extension == "jar" }
            ?.sortedBy { it.name }
            ?.joinToString(File.pathSeparator) { it.absolutePath }
            ?: ""
        require(classpath.isNotBlank()) { "在 ${serverLibDirectory.absolutePath} 下未找到 server jar。" }

        fun runServerCommand(name: String, displayName: String, vararg args: String) {
            runProcess(
                name = name,
                displayName = displayName,
                command = buildList {
                    add(javaExecutable)
                    add("-Dfile.encoding=UTF-8")
                    add("-Dstdout.encoding=UTF-8")
                    add("-Dstderr.encoding=UTF-8")
                    add("-cp")
                    add(classpath)
                    add("com.dazecake.autodroidx.server.MainKt")
                    addAll(args)
                    add("--serial")
                    add(resolvedSerial)
                },
            )
        }

        logStep("执行 server 侧冒烟检查")
        runServerCommand("server_health", "健康检查", "health")
        runServerCommand("server_device_info", "设备信息检查", "device_info")
        runServerCommand("server_home", "返回桌面检查", "home")
        runServerCommand("server_screenshot", "截图检查", "screenshot")
        runServerCommand("server_smoke_test_app", "测试应用冒烟场景", "smoke_test_app")
        runServerCommand("server_smoke_launcher", "桌面冒烟场景", "smoke_launcher")

        reportFile.appendText("result: SUCCESS\n")
        logOk("所有冒烟检查均已通过")
        println("📄 真机冒烟测试报告: ${reportFile.absolutePath}")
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
