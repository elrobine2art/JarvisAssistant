package com.jarvis.assistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.ArrayDeque
import kotlin.coroutines.resume

/**
 * The "hands" of Jarvis.
 *
 * This service is granted permission (by the user, via Settings > Accessibility) to:
 *  - read the content of the currently active window (so we can find a button/label by text)
 *  - synthesize gestures (taps/swipes) anywhere on screen, including outside our own app
 *
 * It is a singleton-ish service: Android only ever instantiates one instance while the
 * service is enabled, so we stash a static reference in [instance] that the rest of the
 * app (the command executor, mainly) uses to reach it without a bound-service dance.
 */
class JarvisAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "JarvisA11yService"

        /** Null when the user has not (yet) enabled the service in system settings. */
        var instance: JarvisAccessibilityService? = null
            private set

        fun isRunning(): Boolean = instance != null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.i(TAG, "Jarvis accessibility service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // We don't need to react to every event right now — clickElementWithText() pulls
        // the window hierarchy on demand — but this is the hook where future "watch what
        // the screen is doing" / proactive-suggestion logic would live.
        when (event?.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                // no-op for now
            }
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "Jarvis accessibility service interrupted")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    // ---------------------------------------------------------------------
    // Element lookup / click
    // ---------------------------------------------------------------------

    /**
     * Searches the currently active window for a node whose visible text or content
     * description contains [text] (case-insensitive), then walks up the node tree until
     * it finds a clickable ancestor (many "buttons" are actually a plain TextView inside a
     * clickable container) and performs [AccessibilityNodeInfo.ACTION_CLICK] on it.
     *
     * Returns true if a matching, clickable node was found and clicked.
     */
    fun clickElementWithText(text: String): Boolean {
        val root = rootInActiveWindow ?: run {
            Log.w(TAG, "clickElementWithText: no active window root available")
            return false
        }

        val target = findNodeByText(root, text)
        if (target == null) {
            Log.w(TAG, "clickElementWithText: no node matched \"$text\"")
            root.recycle()
            return false
        }

        val clickable = findClickableSelfOrAncestor(target)
        val didClick = clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false

        if (!didClick) {
            // Fall back to tapping the center of the node's bounds via a gesture — some
            // custom views expose text but don't honor ACTION_CLICK.
            val bounds = android.graphics.Rect()
            target.getBoundsInScreen(bounds)
            if (!bounds.isEmpty) {
                tapCoordinates(bounds.exactCenterX(), bounds.exactCenterY())
                return true
            }
        }

        Log.i(TAG, "clickElementWithText(\"$text\") -> $didClick")
        return didClick
    }

    private fun findNodeByText(root: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        val needle = text.trim().lowercase()

        // Breadth-first search over the whole tree, matching on text OR content description.
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        while (queue.isNotEmpty()) {
            val node = queue.poll() ?: continue

            val nodeText = node.text?.toString()?.lowercase()
            val nodeDesc = node.contentDescription?.toString()?.lowercase()
            if ((nodeText != null && nodeText.contains(needle)) ||
                (nodeDesc != null && nodeDesc.contains(needle))
            ) {
                return node
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private fun findClickableSelfOrAncestor(start: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = start
        var depth = 0
        while (current != null && depth < 10) {
            if (current.isClickable) return current
            current = current.parent
            depth++
        }
        return null
    }

    // ---------------------------------------------------------------------
    // Raw coordinate tap
    // ---------------------------------------------------------------------

    /**
     * Synthesizes a physical tap at ([x], [y]) in screen coordinates using
     * [GestureDescription] + [dispatchGesture]. Works system-wide, not just inside our app.
     */
    fun tapCoordinates(x: Float, y: Float, durationMs: Long = 60L) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        val dispatched = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    Log.i(TAG, "tapCoordinates($x, $y) completed")
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    Log.w(TAG, "tapCoordinates($x, $y) cancelled")
                }
            },
            null
        )
        if (!dispatched) {
            Log.w(TAG, "tapCoordinates($x, $y): dispatchGesture returned false")
        }
    }

    /** Suspend wrapper around [tapCoordinates] for call sites that want to await completion. */
    suspend fun tapCoordinatesAwait(x: Float, y: Float, durationMs: Long = 60L): Boolean =
        suspendCancellableCoroutine { cont ->
            val path = Path().apply { moveTo(x, y) }
            val stroke = GestureDescription.StrokeDescription(path, 0, durationMs)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()

            val dispatched = dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null
            )
            if (!dispatched && cont.isActive) cont.resume(false)
        }
}
