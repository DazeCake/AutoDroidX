package com.dazecake.autodroidx.runtime

import android.os.Process
import android.os.SystemClock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class AgentDiagnostics(
    private val metadata: RuntimeMetadata,
    private val port: Int,
) {
    private val startedAtEpochMs = System.currentTimeMillis()
    private val startedAtElapsedMs = SystemClock.elapsedRealtime()

    fun healthPayload(): JsonObject = buildJsonObject {
        put("pid", Process.myPid())
        put("port", port)
        put("startedAtEpochMs", startedAtEpochMs)
        put("uptimeMs", SystemClock.elapsedRealtime() - startedAtElapsedMs)
        put("applicationId", metadata.applicationId)
        put("versionName", metadata.versionName)
        put("versionCode", metadata.versionCode)
        put("sdkInt", metadata.sdkInt)
        put("primaryAbi", metadata.primaryAbi)
        put("capabilities", JsonArray(metadata.capabilities.map(::JsonPrimitive)))
    }

    fun currentActivityPayload(): JsonObject = buildJsonObject {
        val focused = detectFocusedComponent()
        put("packageName", focused.packageName ?: "")
        put("activityName", focused.activityName ?: "")
        put("componentName", focused.componentName ?: "")
        put("source", focused.source)
        put("rawLine", focused.rawLine ?: "")
    }

    fun dumpUiPayload(): JsonObject {
        val dumpPath = "/data/local/tmp/adx-ui.xml"
        runShell("uiautomator dump $dumpPath >/dev/null")
        val xml = runShell("cat $dumpPath").joinToString("\n")
        return buildJsonObject {
            put("xml", xml)
            put("length", xml.length)
        }
    }

    fun screenshotPayload(): JsonObject {
        val screenshotPath = "/data/local/tmp/adx-screenshot.png"
        runShell("screencap -p $screenshotPath")
        val bytes = runShell("wc -c < $screenshotPath")
            .firstOrNull()
            ?.trim()
            ?.toIntOrNull()
            ?: error("Unable to determine screenshot size.")
        return buildJsonObject {
            put("remotePath", screenshotPath)
            put("format", "png")
            put("bytes", bytes)
        }
    }

    fun inputTapPayload(payload: JsonObject): JsonObject {
        val x = payload.requireInt("x")
        val y = payload.requireInt("y")
        runShell("input tap $x $y")
        return actionPayload(mapOf("x" to x.toString(), "y" to y.toString()))
    }

    fun inputSwipePayload(payload: JsonObject): JsonObject {
        val x1 = payload.requireInt("x")
        val y1 = payload.requireInt("y")
        val x2 = payload.requireInt("x2")
        val y2 = payload.requireInt("y2")
        val durationMs = payload.optionalInt("durationMs")
        val command = buildString {
            append("input swipe $x1 $y1 $x2 $y2")
            durationMs?.let {
                append(' ')
                append(it)
            }
        }
        runShell(command)
        return actionPayload(
            buildMap {
                put("x", x1.toString())
                put("y", y1.toString())
                put("x2", x2.toString())
                put("y2", y2.toString())
                durationMs?.let { put("durationMs", it.toString()) }
            }
        )
    }

    fun inputTextPayload(payload: JsonObject): JsonObject {
        val text = payload.requireString("text")
        runShell("input text ${shellQuote(encodeInputText(text))}")
        return actionPayload(mapOf("text" to text))
    }

    fun inputKeyeventPayload(payload: JsonObject): JsonObject {
        val keyevent = payload.requireString("keyevent")
        runShell("input keyevent ${shellQuote(keyevent)}")
        return actionPayload(mapOf("keyevent" to keyevent))
    }

    fun launchAppPayload(payload: JsonObject): JsonObject {
        val packageName = payload.requireString("packageName")
        val activityName = payload.optionalString("activityName")
        val component = if (activityName != null) {
            if (activityName.startsWith('.')) "$packageName$activityName" else activityName
        } else {
            null
        }

        if (component != null) {
            runShell("am start -n ${shellQuote("$packageName/$component")}")
        } else {
            runShell("monkey -p ${shellQuote(packageName)} -c android.intent.category.LAUNCHER 1")
        }
        return buildJsonObject {
            put("accepted", true)
            put("packageName", packageName)
            put("activityName", component ?: "")
        }
    }

    fun stopAppPayload(payload: JsonObject): JsonObject {
        val packageName = payload.requireString("packageName")
        runShell("am force-stop ${shellQuote(packageName)}")
        return buildJsonObject {
            put("accepted", true)
            put("packageName", packageName)
        }
    }

    fun foregroundAppPayload(): JsonObject {
        val focused = detectFocusedComponent()
        return buildJsonObject {
            put("packageName", focused.packageName ?: "")
            put("activityName", focused.activityName ?: "")
            put("componentName", focused.componentName ?: "")
            put("source", focused.source)
        }
    }

    private fun detectFocusedComponent(): FocusedComponent {
        val commands = listOf(
            "dumpsys window windows | grep -E 'mCurrentFocus|mFocusedApp'",
            "dumpsys activity activities | grep mResumedActivity",
        )

        for (command in commands) {
            val output = runShell(command)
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

    private fun runShell(command: String): List<String> {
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

    private fun actionPayload(fields: Map<String, String>): JsonObject = buildJsonObject {
        put("accepted", true)
        for ((key, value) in fields) {
            put(key, value)
        }
    }

    private fun encodeInputText(text: String): String = buildString {
        for (ch in text) {
            when (ch) {
                ' ' -> append("%s")
                else -> append(ch)
            }
        }
    }

    private fun shellQuote(value: String): String =
        "'" + value.replace("'", "'\"'\"'") + "'"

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
            source = when {
                line.contains("mCurrentFocus") || line.contains("mFocusedApp") -> "window"
                else -> "activity"
            },
            rawLine = line.trim(),
        )
    }

    private data class FocusedComponent(
        val packageName: String?,
        val activityName: String?,
        val componentName: String?,
        val source: String,
        val rawLine: String?,
    )

    private companion object {
        val COMPONENT_REGEX = Regex("[A-Za-z0-9._\\$]+/[A-Za-z0-9._\\$]+")
    }
}

private fun JsonObject.requireString(key: String): String =
    this[key]?.jsonPrimitive?.contentOrNull ?: error("Missing string field: $key")

private fun JsonObject.requireInt(key: String): Int =
    this[key]?.jsonPrimitive?.intOrNull ?: error("Missing int field: $key")

private fun JsonObject.optionalString(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull?.ifBlank { null }

private fun JsonObject.optionalInt(key: String): Int? =
    this[key]?.jsonPrimitive?.intOrNull
