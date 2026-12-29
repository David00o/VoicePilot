package com.voicepilot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityNodeInfo

class PilotAccessibilityService : AccessibilityService() {

    companion object {
        var instance: PilotAccessibilityService? = null
    }

    private val clickableEditableScrollableNodes = mutableListOf<AccessibilityNodeInfo>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        refreshNodes()
    }

    override fun onAccessibilityEvent(event: android.view.accessibility.AccessibilityEvent?) {
        refreshNodes()
    }

    override fun onInterrupt() {
        clickableEditableScrollableNodes.clear()
    }

    /** Rebuild the in-memory list of clickable / editable / scrollable nodes from the active window. */
    fun refreshNodes() {
        clickableEditableScrollableNodes.clear()
        val root = rootInActiveWindow
        if (root != null) {
            collectNodes(root)
        }
    }

    private fun collectNodes(node: AccessibilityNodeInfo) {
        val isClickable = node.isClickable
        // isEditable() is API 28+, so detect editable fields via class or ACTION_SET_TEXT for minSdk 26 safety.
        val isEditable = (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P && node.isEditable) || node.actionList.contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT)
        val isScrollable = node.isScrollable

        if (isClickable || isEditable || isScrollable) {
            clickableEditableScrollableNodes.add(node)
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null) {
                collectNodes(child)
            }
        }
    }

    /**
     * Returns a compact numbered string:
     * [0] textOrDescription (cx,cy)
     * [1] ...
     */
    fun getNodeListString(): String {
        return clickableEditableScrollableNodes.mapIndexed { index, node ->
            val label = node.text?.takeIf { it.isNotEmpty() }
                ?: node.contentDescription
                ?: ""
            val bounds = android.graphics.Rect()
            node.getBoundsInScreen(bounds)
            val cx = (bounds.left + bounds.right) / 2
            val cy = (bounds.top + bounds.bottom) / 2
            "[$index] $label ($cx,$cy)"
        }.joinToString("\n")
    }

    /** Tap the center of the node at the given index in the current node list. */
    fun tapNode(index: Int) {
        if (index in clickableEditableScrollableNodes.indices) {
            val node = clickableEditableScrollableNodes[index]
            val bounds = android.graphics.Rect()
            node.getBoundsInScreen(bounds)
            val cx = (bounds.left + bounds.right) / 2
            val cy = (bounds.top + bounds.bottom) / 2
            performTap(cx, cy)
        }
    }

    /** Tap an absolute screen coordinate. */
    fun tapCoordinates(x: Int, y: Int) {
        performTap(x, y)
    }

    private fun performTap(x: Int, y: Int) {
        val path = Path().apply {
            moveTo(x.toFloat(), y.toFloat())
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, 100)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    /** Focus the node at [index] and set its text to [text]. */
    fun typeText(index: Int, text: String) {
        if (index in clickableEditableScrollableNodes.indices) {
            val node = clickableEditableScrollableNodes[index]
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    node.setText(text)
                }
            } catch (e: Exception) {
                // setText may be blocked on some platforms/actions; ignore silently for minimal build.
            }
        }
    }

    /** Swipe across the screen in the given direction ("up", "down", "left", "right"). */
    fun swipeScreen(direction: String) {
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels
        val height = metrics.heightPixels

        val path = Path().apply {
            when (direction.lowercase()) {
                "up" -> {
                    moveTo(width / 2f, height * 0.8f)
                    lineTo(width / 2f, height * 0.2f)
                }
                "down" -> {
                    moveTo(width / 2f, height * 0.2f)
                    lineTo(width / 2f, height * 0.8f)
                }
                "left" -> {
                    moveTo(width * 0.8f, height / 2f)
                    lineTo(width * 0.2f, height / 2f)
                }
                else -> { // "right" or anything else
                    moveTo(width * 0.2f, height / 2f)
                    lineTo(width * 0.8f, height / 2f)
                }
            }
        }

        val stroke = GestureDescription.StrokeDescription(path, 0, 500)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    /** Press the system back button. */
    fun pressBack() {
        performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    }
}