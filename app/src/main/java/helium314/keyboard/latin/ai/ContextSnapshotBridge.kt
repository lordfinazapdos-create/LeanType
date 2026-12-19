/*
 * Copyright (C) 2026 LeanType Contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package helium314.keyboard.latin.ai

/**
 * Flavor-agnostic bridge for on-demand screen context capture.
 * Populated only in the standard flavor when ContextReaderAccessibilityService is connected.
 * Offline flavor leaves [provider] null and declares zero accessibility permissions.
 */
object ContextSnapshotBridge {
    interface Provider {
        fun capture(maxMessages: Int = PrivacyFilter.DEFAULT_MAX_MESSAGES, maxChars: Int = PrivacyFilter.DEFAULT_MAX_CHARS): PrivacyContext?
        fun isServiceConnected(): Boolean
    }

    @Volatile
    var provider: Provider? = null

    fun isConnected(): Boolean = provider?.isServiceConnected() == true
}
