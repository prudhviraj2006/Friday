package com.friday.assistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.friday.assistant.actions.ActionOutcome

/**
 * Executes UI navigation actions (tap, scroll, type, back, home) in other apps
 * strictly on explicit user command. Never bypasses the lock screen or touches password fields.
 */
class FridayAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally passive: Friday never acts autonomously on window events.
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    private fun ensureUnlocked(): ActionOutcome? {
        val km = getSystemService(KeyguardManager::class.java)
        return if (km?.isKeyguardLocked == true) {
            ActionOutcome(
                success = false,
                spokenReply = "Your phone is locked. Please unlock it first—Friday never bypasses your lock screen."
            )
        } else {
            null
        }
    }

    fun goBack(): ActionOutcome {
        ensureUnlocked()?.let { return it }
        val ok = performGlobalAction(GLOBAL_ACTION_BACK)
        return ActionOutcome(ok, if (ok) "Going back." else "Could not perform back action.")
    }

    fun goHome(): ActionOutcome {
        ensureUnlocked()?.let { return it }
        val ok = performGlobalAction(GLOBAL_ACTION_HOME)
        return ActionOutcome(ok, if (ok) "Going home." else "Could not go to home screen.")
    }

    fun scroll(down: Boolean): ActionOutcome {
        ensureUnlocked()?.let { return it }
        val root = rootInActiveWindow
        if (root != null) {
            val scrollable = findFirstNode(root) { it.isScrollable }
            if (scrollable != null) {
                val action = if (down) {
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                } else {
                    AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                }
                if (scrollable.performAction(action)) {
                    return ActionOutcome(true, if (down) "Scrolled down." else "Scrolled up.")
                }
            }
        }

        // Gesture fallback for Compose / custom views that do not expose standard scroll actions
        val metrics = resources.displayMetrics
        val x = metrics.widthPixels * 0.5f
        val startY = metrics.heightPixels * (if (down) 0.72f else 0.30f)
        val endY = metrics.heightPixels * (if (down) 0.28f else 0.72f)
        val ok = performSwipe(x, startY, x, endY, durationMs = 280L)
        return ActionOutcome(
            ok,
            if (ok) (if (down) "Scrolled down." else "Scrolled up.") else "Nothing scrollable on screen."
        )
    }

    fun tapByText(label: String): ActionOutcome {
        ensureUnlocked()?.let { return it }
        val query = label.trim().lowercase()
        if (query.isEmpty()) {
            return ActionOutcome(false, "Tell me what button or text to tap.")
        }

        val root = rootInActiveWindow
            ?: return ActionOutcome(false, "Cannot inspect the current screen right now.")

        val target = findBestTextMatch(root, query)
            ?: return ActionOutcome(false, "I couldn't find \"$label\" on the screen.")

        // Walk up to the nearest clickable ancestor if needed
        var clickable: AccessibilityNodeInfo? = target
        while (clickable != null && !clickable.isClickable) {
            clickable = clickable.parent
        }

        if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return ActionOutcome(true, "Tapped $label.")
        }

        val bounds = Rect()
        target.getBoundsInScreen(bounds)
        if (!bounds.isEmpty && performTap(bounds.exactCenterX(), bounds.exactCenterY())) {
            return ActionOutcome(true, "Tapped $label.")
        }

        return ActionOutcome(false, "Found \"$label\", but couldn't tap it.")
    }

    fun typeText(text: String): ActionOutcome {
        ensureUnlocked()?.let { return it }
        if (text.isBlank()) {
            return ActionOutcome(false, "Tell me what you want me to type.")
        }

        val root = rootInActiveWindow
            ?: return ActionOutcome(false, "Cannot inspect the current screen right now.")

        val inputNode = findFirstNode(root) { it.isEditable && it.isFocused }
            ?: findFirstNode(root) { it.isEditable }
            ?: return ActionOutcome(false, "No editable text field is active on screen.")

        if (inputNode.isPassword) {
            return ActionOutcome(false, "For your security, Friday won't type into password or PIN fields.")
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return ActionOutcome(
            ok,
            if (ok) "Typed \"$text\"." else "Could not type into the active text box."
        )
    }

    private fun findBestTextMatch(root: AccessibilityNodeInfo, query: String): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var containsMatch: AccessibilityNodeInfo? = null

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            if (text == query || desc == query) {
                return node
            }
            if (containsMatch == null && (text.contains(query) || desc.contains(query))) {
                containsMatch = node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return containsMatch
    }

    private fun findFirstNode(
        root: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (predicate(node)) return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private fun performTap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private fun performSwipe(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long
    ): Boolean {
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    companion object {
        @Volatile
        var instance: FridayAccessibilityService? = null
            private set

        fun isServiceEnabled(context: Context): Boolean {
            if (instance != null) return true
            val expected = ComponentName(context, FridayAccessibilityService::class.java).flattenToString()
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
        }
    }
}
