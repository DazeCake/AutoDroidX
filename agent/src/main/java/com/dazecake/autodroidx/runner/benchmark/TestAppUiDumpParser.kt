package com.dazecake.autodroidx.runner.benchmark

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

internal object TestAppUiDumpParser {
    fun containsText(xml: String, fragment: String): Boolean =
        parse(xml).any { it.text?.contains(fragment) == true }

    fun findBoundsByResourceId(xml: String, resourceId: String): TestAppUiNodeBounds =
        parse(xml).firstOrNull { it.resourceId == resourceId }?.bounds
            ?: error("Resource id not found in dump_ui: $resourceId")

    fun findCombinedBoundsByResourceIds(xml: String, resourceIds: List<String>): TestAppUiNodeBounds {
        val bounds = resourceIds.map { findBoundsByResourceId(xml, it) }
        return TestAppUiNodeBounds(
            left = bounds.minOf { it.left },
            top = bounds.minOf { it.top },
            right = bounds.maxOf { it.right },
            bottom = bounds.maxOf { it.bottom },
        )
    }

    fun findBoundsListByResourceIds(xml: String, resourceIds: List<String>): List<TestAppUiNodeBounds> =
        resourceIds.map { findBoundsByResourceId(xml, it) }

    fun readReactionSnapshot(xml: String, resourceId: String): ReactionTestSnapshot {
        val text = parse(xml).firstOrNull { it.resourceId == resourceId }?.text
            ?: error("Reaction status node not found in dump_ui: $resourceId")
        return readReactionSnapshotText(text)
    }

    fun readReactionSnapshotText(text: String): ReactionTestSnapshot {
        val match = REACTION_STATUS_PATTERN.find(text)
            ?: error("Invalid reaction status text: $text")
        return ReactionTestSnapshot(
            round = match.groupValues[1].toInt(),
            completedRounds = match.groupValues[2].toInt(),
            cycleId = match.groupValues[3].toInt(),
            state = match.groupValues[4],
            armedAtMs = match.groupValues[5].toLong(),
            targetVisible = match.groupValues[6].toBooleanStrict(),
            targetVisibleCycleId = match.groupValues[7].toInt(),
            targetHex = match.groupValues[8].uppercase(),
            targetVisibleAtMs = match.groupValues[9].toLong(),
            targetClickedAtMs = match.groupValues[10].toLong(),
            lastCompletedCycleId = match.groupValues[11].toInt(),
            lastCompletedArmedAtMs = match.groupValues[12].toLong(),
            lastCompletedVisibleAtMs = match.groupValues[13].toLong(),
            lastCompletedClickedAtMs = match.groupValues[14].toLong(),
            lastLatencyMs = match.groupValues[15].toLong(),
        )
    }

    private fun parse(xml: String): List<UiNode> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isIgnoringComments = true
            isCoalescing = true
        }
        val builder = factory.newDocumentBuilder()
        val document = ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)).use(builder::parse)
        val nodes = document.getElementsByTagName("node")
        val result = ArrayList<UiNode>(nodes.length)
        for (index in 0 until nodes.length) {
            val element = nodes.item(index) as? Element ?: continue
            val bounds = element.getAttribute("bounds").takeIf { it.isNotBlank() }?.let(::parseBounds) ?: continue
            result += UiNode(
                text = element.getAttribute("text").ifBlank { null },
                resourceId = element.getAttribute("resource-id").ifBlank { null },
                bounds = bounds,
            )
        }
        return result
    }

    private fun parseBounds(raw: String): TestAppUiNodeBounds {
        val match = BOUNDS_PATTERN.matchEntire(raw) ?: error("Invalid bounds format: $raw")
        return TestAppUiNodeBounds(
            left = match.groupValues[1].toInt(),
            top = match.groupValues[2].toInt(),
            right = match.groupValues[3].toInt(),
            bottom = match.groupValues[4].toInt(),
        )
    }

    private data class UiNode(
        val text: String?,
        val resourceId: String?,
        val bounds: TestAppUiNodeBounds,
    )

    private val BOUNDS_PATTERN = Regex("""\[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]""")
    private val REACTION_STATUS_PATTERN = Regex(
        """reaction_test_round=(\d+)\s+reaction_test_completed=(\d+)\s+reaction_test_cycle_id=(-?\d+)\s+reaction_test_state=([a-z_]+)\s+reaction_test_armed_at_ms=(-?\d+)\s+reaction_test_target_visible=(true|false)\s+reaction_test_target_visible_cycle_id=(-?\d+)\s+reaction_test_target_hex=(#[0-9A-Fa-f]{6})\s+reaction_test_target_visible_at_ms=(-?\d+)\s+reaction_test_target_clicked_at_ms=(-?\d+)\s+reaction_test_last_completed_cycle_id=(-?\d+)\s+reaction_test_last_completed_armed_at_ms=(-?\d+)\s+reaction_test_last_completed_visible_at_ms=(-?\d+)\s+reaction_test_last_completed_clicked_at_ms=(-?\d+)\s+reaction_test_last_latency_ms=(-?\d+)"""
    )
}
