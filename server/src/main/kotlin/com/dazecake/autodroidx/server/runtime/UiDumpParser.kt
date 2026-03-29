package com.dazecake.autodroidx.server.runtime

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

data class UiNodeBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val centerX: Int = (left + right) / 2
    val centerY: Int = (top + bottom) / 2

    override fun toString(): String = "[$left,$top][$right,$bottom]"
}

data class UiNodeSnapshot(
    val text: String?,
    val resourceId: String?,
    val contentDesc: String?,
    val bounds: UiNodeBounds,
)

object UiDumpParser {
    fun findByText(xml: String, text: String): List<UiNodeSnapshot> =
        parse(xml).filter { it.text == text }

    fun findContainingText(xml: String, fragment: String): List<UiNodeSnapshot> =
        parse(xml).filter { it.text?.contains(fragment) == true }

    fun findByResourceId(xml: String, resourceId: String): List<UiNodeSnapshot> =
        parse(xml).filter { it.resourceId == resourceId }

    private fun parse(xml: String): List<UiNodeSnapshot> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isIgnoringComments = true
            isCoalescing = true
        }
        val builder = factory.newDocumentBuilder()
        val document = ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)).use(builder::parse)
        val nodes = document.getElementsByTagName("node")
        val result = ArrayList<UiNodeSnapshot>(nodes.length)
        for (index in 0 until nodes.length) {
            val element = nodes.item(index) as? Element ?: continue
            val bounds = element.getAttribute("bounds").takeIf { it.isNotBlank() }?.let(::parseBounds) ?: continue
            result += UiNodeSnapshot(
                text = element.optionalAttribute("text"),
                resourceId = element.optionalAttribute("resource-id"),
                contentDesc = element.optionalAttribute("content-desc"),
                bounds = bounds,
            )
        }
        return result
    }

    private fun parseBounds(raw: String): UiNodeBounds {
        val match = BOUNDS_PATTERN.matchEntire(raw)
            ?: error("Invalid bounds format: $raw")
        return UiNodeBounds(
            left = match.groupValues[1].toInt(),
            top = match.groupValues[2].toInt(),
            right = match.groupValues[3].toInt(),
            bottom = match.groupValues[4].toInt(),
        )
    }

    private fun Element.optionalAttribute(name: String): String? =
        getAttribute(name).ifBlank { null }

    private val BOUNDS_PATTERN = Regex("""\[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]""")
}
