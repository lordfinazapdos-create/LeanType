/*
 * Copyright (C) 2026 LeanType Contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package helium314.keyboard.latin.ai

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
import android.text.InputType
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * 100% On-Demand AccessibilityService for reading visible chat messages ONLY when the user
 * explicitly taps "Suggest" or "Echo" on the keyboard toolbar.
 *
 * Security & Privacy guarantees:
 * - Zero background listening: [onAccessibilityEvent] is an intentional no-op and the XML config
 *   subscribes to no event types.
 * - Zero disk persistence and zero logging of captured text.
 * - Immediately flags password fields and lets [PrivacyFilter] block sensitive windows.
 */
class ContextReaderAccessibilityService : AccessibilityService(), ContextSnapshotBridge.Provider {

    @Volatile
    private var connected: Boolean = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        connected = true
        ContextSnapshotBridge.provider = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally empty: zero background screen reading. Capture happens strictly on-demand.
    }

    override fun onInterrupt() {
        // Nothing running in background to interrupt.
    }

    override fun onUnbind(intent: Intent?): Boolean {
        connected = false
        if (ContextSnapshotBridge.provider === this) {
            ContextSnapshotBridge.provider = null
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        connected = false
        if (ContextSnapshotBridge.provider === this) {
            ContextSnapshotBridge.provider = null
        }
        super.onDestroy()
    }

    override fun isServiceConnected(): Boolean = connected

    override fun capture(maxMessages: Int, maxChars: Int): PrivacyContext? {
        if (!connected) return null
        val root = try {
            rootInActiveWindow
        } catch (_: Throwable) {
            null
        } ?: return null

        return try {
            val pkg = root.packageName?.toString()
            if (PrivacyFilter.isPackageBlocked(pkg)) {
                return PrivacyContext(
                    packageName = pkg,
                    hasPasswordField = false,
                    nodes = emptyList()
                )
            }

            val collected = ArrayList<CapturedNode>(32)
            var foundPassword = false
            var visited = 0
            val rect = Rect()

            fun walk(node: AccessibilityNodeInfo?, depth: Int) {
                if (node == null || foundPassword || depth > MAX_TREE_DEPTH || visited >= MAX_NODE_BUDGET) return
                visited++

                if (isPasswordNode(node)) {
                    foundPassword = true
                    return
                }

                if (node.isVisibleToUser) {
                    val text = node.text?.toString()?.trim()
                    if (!text.isNullOrEmpty() && !node.isEditable) {
                        node.getBoundsInScreen(rect)
                        if (rect.width() > 0 && rect.height() > 0) {
                            collected.add(
                                CapturedNode(
                                    text = text,
                                    topPx = rect.top,
                                    isPassword = false,
                                    isEditable = false
                                )
                            )
                        }
                    }
                }

                val childCount = node.childCount
                for (i in 0 until childCount) {
                    if (foundPassword || visited >= MAX_NODE_BUDGET) break
                    val child = try {
                        node.getChild(i)
                    } catch (_: Throwable) {
                        null
                    }
                    if (child != null) {
                        try {
                            walk(child, depth + 1)
                        } finally {
                            @Suppress("DEPRECATION")
                            try { child.recycle() } catch (_: Throwable) {}
                        }
                    }
                }
            }

            walk(root, 0)
            PrivacyContext(
                packageName = pkg,
                hasPasswordField = foundPassword,
                nodes = if (foundPassword) emptyList() else collected
            )
        } finally {
            @Suppress("DEPRECATION")
            try { root.recycle() } catch (_: Throwable) {}
        }
    }

    private fun isPasswordNode(node: AccessibilityNodeInfo): Boolean {
        if (node.isPassword) return true
        val inputType = node.inputType
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val cls = inputType and InputType.TYPE_MASK_CLASS
        if (cls == InputType.TYPE_CLASS_TEXT && (
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            )) {
            return true
        }
        if (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) {
            return true
        }
        return false
    }

    companion object {
        private const val MAX_TREE_DEPTH = 24
        private const val MAX_NODE_BUDGET = 400
    }
}
