package com.dazecake.autodroidx.runtime.benchmark

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
internal data class InternalBenchmarkRunConfig(
    val runToken: Long,
    val rounds: Int,
    val targetHex: String,
)

@Serializable
internal data class InternalBenchmarkReactionSnapshot(
    val runToken: Long,
    val rounds: Int,
    val completedRounds: Int,
    val cycleId: Int,
    val state: String,
    val activityReady: Boolean,
    val blockCenterX: Int,
    val blockCenterY: Int,
    val armedAtMs: Long,
    val targetVisible: Boolean,
    val targetVisibleCycleId: Int,
    val targetHex: String,
    val targetVisibleAtMs: Long,
    val targetClickedAtMs: Long,
    val currentUiFps: Int,
    val averageUiFps: Int,
    val maxUiFps: Int,
    val frameSampleCount: Long,
    val targetVisibleUiFps: Int,
    val lastCompletedCycleId: Int,
    val lastCompletedArmedAtMs: Long,
    val lastCompletedVisibleAtMs: Long,
    val lastCompletedClickedAtMs: Long,
    val lastCompletedVisibleUiFps: Int,
    val lastCompletedClickedUiFps: Int,
    val lastLatencyMs: Long,
    val activityDownCount: Int = 0,
    val activityUpCount: Int = 0,
    val blockDownCount: Int = 0,
    val blockUpCount: Int = 0,
    val blockClickCount: Int = 0,
    val acceptedClickCount: Int = 0,
    val rejectedClickCount: Int = 0,
    val lastTapAccepted: Boolean = false,
    val lastTapReason: String = "none",
)

internal object InternalBenchmarkReactionStore {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun prepareRun(applicationId: String, rounds: Int, targetHex: String): Long {
        val runToken = System.currentTimeMillis()
        writeJson(
            file = configFile(applicationId),
            value = InternalBenchmarkRunConfig(
                runToken = runToken,
                rounds = rounds,
                targetHex = targetHex,
            )
        )
        snapshotFile(applicationId).delete()
        return runToken
    }

    fun currentConfig(applicationId: String): InternalBenchmarkRunConfig? =
        readJson(configFile(applicationId))

    fun updateSnapshot(context: Context, snapshot: InternalBenchmarkReactionSnapshot) {
        writeJson(
            file = snapshotFile(context),
            value = snapshot,
        )
    }

    fun snapshot(applicationId: String, runToken: Long): InternalBenchmarkReactionSnapshot? =
        readJson<InternalBenchmarkReactionSnapshot>(snapshotFile(applicationId))
            ?.takeIf { it.runToken == runToken }

    private inline fun <reified T> readJson(file: File): T? =
        runCatching {
            if (!file.exists()) {
                null
            } else {
                json.decodeFromString<T>(file.readText())
            }
        }.getOrNull()

    private inline fun <reified T> writeJson(file: File, value: T) {
        file.parentFile?.mkdirs()
        val tempFile = File(file.parentFile, "${file.name}.tmp")
        tempFile.writeText(json.encodeToString(value))
        if (!tempFile.renameTo(file)) {
            tempFile.copyTo(target = file, overwrite = true)
            tempFile.delete()
        }
    }

    private fun configFile(applicationId: String): File =
        File(sharedFilesDir(applicationId), "benchmark/internal_reaction_config.json")

    private fun snapshotFile(applicationId: String): File =
        File(sharedFilesDir(applicationId), "benchmark/internal_reaction_snapshot.json")

    private fun snapshotFile(context: Context): File {
        val externalDir = requireNotNull(context.getExternalFilesDir(null)) {
            "External files dir is unavailable for ${context.packageName}"
        }
        return File(externalDir, "benchmark/internal_reaction_snapshot.json")
    }

    private fun sharedFilesDir(applicationId: String): File =
        File("/sdcard/Android/data/$applicationId/files")
}
