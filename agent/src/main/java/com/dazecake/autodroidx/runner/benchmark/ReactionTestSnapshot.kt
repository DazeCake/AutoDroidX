package com.dazecake.autodroidx.runner.benchmark

internal data class ReactionTestSnapshot(
    val round: Int,
    val completedRounds: Int,
    val cycleId: Int,
    val state: String,
    val armedAtMs: Long,
    val targetVisible: Boolean,
    val targetVisibleCycleId: Int,
    val targetHex: String,
    val targetVisibleAtMs: Long,
    val targetClickedAtMs: Long,
    val lastCompletedCycleId: Int,
    val lastCompletedArmedAtMs: Long,
    val lastCompletedVisibleAtMs: Long,
    val lastCompletedClickedAtMs: Long,
    val lastLatencyMs: Long,
)
