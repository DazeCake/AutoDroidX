package com.dazecake.autodroidx.api.system.response

import com.dazecake.autodroidx.api.common.ApiPayload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * benchmark 反应测试状态快照。
 */
@Serializable
data class BenchmarkColorReactionSnapshotResponse(
    @SerialName("runToken")
    val runToken: Long,
    @SerialName("rounds")
    val rounds: Int,
    @SerialName("completedRounds")
    val completedRounds: Int,
    @SerialName("cycleId")
    val cycleId: Int,
    @SerialName("state")
    val state: String,
    @SerialName("activityReady")
    val activityReady: Boolean,
    @SerialName("blockCenterX")
    val blockCenterX: Int,
    @SerialName("blockCenterY")
    val blockCenterY: Int,
    @SerialName("armedAtMs")
    val armedAtMs: Long,
    @SerialName("targetVisible")
    val targetVisible: Boolean,
    @SerialName("targetVisibleCycleId")
    val targetVisibleCycleId: Int,
    @SerialName("targetHex")
    val targetHex: String,
    @SerialName("targetVisibleAtMs")
    val targetVisibleAtMs: Long,
    @SerialName("targetClickedAtMs")
    val targetClickedAtMs: Long,
    @SerialName("currentUiFps")
    val currentUiFps: Int,
    @SerialName("averageUiFps")
    val averageUiFps: Int,
    @SerialName("maxUiFps")
    val maxUiFps: Int,
    @SerialName("frameSampleCount")
    val frameSampleCount: Long,
    @SerialName("targetVisibleUiFps")
    val targetVisibleUiFps: Int,
    @SerialName("lastCompletedCycleId")
    val lastCompletedCycleId: Int,
    @SerialName("lastCompletedArmedAtMs")
    val lastCompletedArmedAtMs: Long,
    @SerialName("lastCompletedVisibleAtMs")
    val lastCompletedVisibleAtMs: Long,
    @SerialName("lastCompletedClickedAtMs")
    val lastCompletedClickedAtMs: Long,
    @SerialName("lastCompletedVisibleUiFps")
    val lastCompletedVisibleUiFps: Int,
    @SerialName("lastCompletedClickedUiFps")
    val lastCompletedClickedUiFps: Int,
    @SerialName("lastLatencyMs")
    val lastLatencyMs: Long,
    @SerialName("activityDownCount")
    val activityDownCount: Int = 0,
    @SerialName("activityUpCount")
    val activityUpCount: Int = 0,
    @SerialName("blockDownCount")
    val blockDownCount: Int = 0,
    @SerialName("blockUpCount")
    val blockUpCount: Int = 0,
    @SerialName("blockClickCount")
    val blockClickCount: Int = 0,
    @SerialName("acceptedClickCount")
    val acceptedClickCount: Int = 0,
    @SerialName("rejectedClickCount")
    val rejectedClickCount: Int = 0,
    @SerialName("lastTapAccepted")
    val lastTapAccepted: Boolean = false,
    @SerialName("lastTapReason")
    val lastTapReason: String = "none",
) : ApiPayload
