package com.dazecake.autodroidx.runtime.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Rect
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.dazecake.autodroidx.utils.Log
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class AdxAccessibilityService : AccessibilityService() {
    private val snapshot = AtomicReference(AccessibilitySnapshot.empty())
    private val bridgeServer = AccessibilityBridgeServer { requestFrame ->
        handleBridgeRequest(requestFrame)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i("AdxAccessibilityService connected")
        bridgeServer.restart()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val packageName = event?.packageName?.toString()?.ifBlank { null }
        val activityName = event?.className?.toString()?.ifBlank { null }
        val componentName = when {
            packageName != null && activityName != null -> "$packageName/$activityName"
            else -> null
        }

        snapshot.set(
            AccessibilitySnapshot(
                packageName = packageName,
                activityName = activityName,
                componentName = componentName,
                source = "accessibility",
                rawLine = event?.toString()?.take(512),
            )
        )
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        bridgeServer.stop()
        super.onDestroy()
    }

    private fun handleBridgeRequest(requestFrame: String): String {
        val request = AccessibilityBridgeProtocol.parseRequest(requestFrame)
        return when (request?.command) {
            "ping" -> AccessibilityBridgeProtocol.ok(
                "ping",
                buildJsonObject { put("message", "pong") },
            )
            "state" -> AccessibilityBridgeProtocol.ok(
                "state",
                buildJsonObject {
                    put("enabled", true)
                    put("provider", "accessibility")
                },
            )
            "current_activity" -> AccessibilityBridgeProtocol.ok(
                "current_activity",
                snapshot.get().toPayload(),
            )
            "dump_ui" -> AccessibilityBridgeProtocol.ok(
                "dump_ui",
                buildJsonObject {
                    val xml = currentWindowXml()
                    put("xml", xml)
                    put("length", xml.length)
                },
            )
            "input_tap" -> AccessibilityBridgeProtocol.ok(
                "input_tap",
                inputTapPayload(
                    x = request.payload["x"]?.jsonPrimitive?.intOrNull ?: 0,
                    y = request.payload["y"]?.jsonPrimitive?.intOrNull ?: 0,
                ),
            )
            "tap_ui_text" -> AccessibilityBridgeProtocol.ok(
                "tap_ui_text",
                tapUiTextPayload(
                    text = request.payload["text"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    index = request.payload["index"]?.jsonPrimitive?.intOrNull ?: 0,
                ),
            )
            "tap_ui_resource_id" -> AccessibilityBridgeProtocol.ok(
                "tap_ui_resource_id",
                tapUiResourceIdPayload(
                    resourceId = request.payload["resourceId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    index = request.payload["index"]?.jsonPrimitive?.intOrNull ?: 0,
                ),
            )
            null -> AccessibilityBridgeProtocol.error(null, "invalid-request")
            else -> AccessibilityBridgeProtocol.error(request.command, "unknown-command")
        }
    }

    private fun currentWindowXml(): String {
        val root = rootInActiveWindow ?: error("No active accessibility window root")
        return buildString {
            append("<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>")
            append("<hierarchy rotation=\"0\">")
            appendNode(root)
            append("</hierarchy>")
        }
    }

    private fun StringBuilder.appendNode(node: AccessibilityNodeInfo) {
        val bounds = Rect().also(node::getBoundsInScreen)
        append("<node")
        appendAttribute("text", node.text?.toString())
        appendAttribute("resource-id", node.viewIdResourceName)
        appendAttribute("content-desc", node.contentDescription?.toString())
        appendAttribute("class", node.className?.toString())
        appendAttribute("package", node.packageName?.toString())
        appendAttribute("clickable", node.isClickable.toString())
        appendAttribute("enabled", node.isEnabled.toString())
        appendAttribute("focusable", node.isFocusable.toString())
        appendAttribute("focused", node.isFocused.toString())
        appendAttribute("scrollable", node.isScrollable.toString())
        appendAttribute("long-clickable", node.isLongClickable.toString())
        appendAttribute("selected", node.isSelected.toString())
        appendAttribute("bounds", "[${bounds.left},${bounds.top}][${bounds.right},${bounds.bottom}]")
        if (node.childCount == 0) {
            append(" />")
            return
        }

        append(">")
        for (childIndex in 0 until node.childCount) {
            node.getChild(childIndex)?.let { child ->
                appendNode(child)
            }
        }
        append("</node>")
    }

    private fun StringBuilder.appendAttribute(name: String, value: String?) {
        append(' ')
        append(name)
        append("=\"")
        append((value ?: "").replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;"))
        append('"')
    }

    private fun tapUiTextPayload(text: String, index: Int) =
        tapMatchingNodePayload(selectorType = "text", selectorValue = text, index = index) { node ->
            node.text?.toString() == text
        }

    private fun inputTapPayload(x: Int, y: Int) = buildJsonObject {
        put("accepted", dispatchTapGesture(x, y))
        put("provider", "accessibility_gesture")
        put("x", x)
        put("y", y)
    }

    private fun tapUiResourceIdPayload(resourceId: String, index: Int) =
        tapMatchingNodePayload(selectorType = "resource_id", selectorValue = resourceId, index = index) { node ->
            node.viewIdResourceName == resourceId
        }

    private fun tapMatchingNodePayload(
        selectorType: String,
        selectorValue: String,
        index: Int,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ) = buildJsonObject {
        val root = rootInActiveWindow
        if (root == null) {
            put("matched", false)
            put("selectorType", selectorType)
            put("selectorValue", selectorValue)
            put("index", index)
            return@buildJsonObject
        }

        val match = findMatchingNode(root, predicate).getOrNull(index)
        if (match == null) {
            put("matched", false)
            put("selectorType", selectorType)
            put("selectorValue", selectorValue)
            put("index", index)
            return@buildJsonObject
        }

        val bounds = Rect().also(match::getBoundsInScreen)
        val clicked = clickNode(match)
        put("matched", clicked)
        put("selectorType", selectorType)
        put("selectorValue", selectorValue)
        put("index", index)
        put("x", (bounds.left + bounds.right) / 2)
        put("y", (bounds.top + bounds.bottom) / 2)
        put("bounds", "[${bounds.left},${bounds.top}][${bounds.right},${bounds.bottom}]")
        put("text", match.text?.toString() ?: "")
        put("resourceId", match.viewIdResourceName ?: "")
        put("provider", "accessibility")
    }

    private fun findMatchingNode(
        root: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): List<AccessibilityNodeInfo> {
        val result = mutableListOf<AccessibilityNodeInfo>()
        traverse(root) { node ->
            if (predicate(node)) {
                result += node
            }
        }
        return result
    }

    private fun traverse(node: AccessibilityNodeInfo, visitor: (AccessibilityNodeInfo) -> Unit) {
        visitor(node)
        for (childIndex in 0 until node.childCount) {
            node.getChild(childIndex)?.let { child ->
                traverse(child, visitor)
            }
        }
    }

    private fun clickNode(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable && current.isEnabled) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            current = current.parent
        }
        return false
    }

    private fun dispatchTapGesture(x: Int, y: Int): Boolean {
        val path = Path().apply {
            moveTo(x.toFloat(), y.toFloat())
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 1L))
            .build()
        val accepted = AtomicBoolean(false)
        val latch = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post {
            accepted.set(
                dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            Log.w("accessibility input_tap cancelled x=$x y=$y")
                        }
                    },
                    null,
                )
            )
            latch.countDown()
        }
        latch.await(250, TimeUnit.MILLISECONDS)
        return accepted.get()
    }
}

private data class AccessibilitySnapshot(
    val packageName: String?,
    val activityName: String?,
    val componentName: String?,
    val source: String,
    val rawLine: String?,
) {
    fun toPayload() = buildJsonObject {
        put("packageName", packageName ?: "")
        put("activityName", activityName ?: "")
        put("componentName", componentName ?: "")
        put("source", source)
        put("rawLine", rawLine ?: "")
    }

    companion object {
        fun empty(): AccessibilitySnapshot = AccessibilitySnapshot(
            packageName = null,
            activityName = null,
            componentName = null,
            source = "accessibility",
            rawLine = null,
        )
    }
}
