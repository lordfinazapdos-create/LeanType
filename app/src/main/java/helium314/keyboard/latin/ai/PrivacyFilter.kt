/*
 * Copyright (C) 2026 LeanType Contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package helium314.keyboard.latin.ai

data class CapturedNode(
    val text: String,
    val topPx: Int,
    val isPassword: Boolean = false,
    val isEditable: Boolean = false
)

data class PrivacyContext(
    val packageName: String?,
    val hasPasswordField: Boolean,
    val nodes: List<CapturedNode>,
    val isIncognito: Boolean = false
)

data class PrivacyFilterResult(
    val allowed: Boolean,
    val reason: String,
    val messages: List<String>
)

/**
 * Pure, deterministic privacy firewall for on-demand screen context capture.
 *
 * Explicit invariants:
 * - INV-PRIV-1: Incognito mode -> always denied, empty messages, 0 LLM calls.
 * - INV-PRIV-2: Any password field (hasPasswordField or any node.isPassword) -> always denied, empty messages.
 * - INV-PRIV-3: Sensitive package (banks, password vaults, 2FA authenticators, system settings) -> always denied.
 * - INV-PRIV-4: Allowed captures return at most [maxMessages] messages sorted by Y position and total chars <= [maxChars].
 * - INV-PRIV-5: Stateless, zero disk writes, zero logging of captured text.
 */
object PrivacyFilter {
    const val DEFAULT_MAX_MESSAGES = 8
    const val DEFAULT_MAX_CHARS = 1500

    private val TIME_ONLY_REGEX = Regex("^\\d{1,2}:\\d{2}(\\s?[APap][Mm])?$")

    val BLOCKED_PACKAGES: Set<String> = setOf(
        // System settings & security
        "com.android.settings",
        "com.android.systemui",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.google.android.gms.auth",
        // Password managers & vaults
        "com.onepassword.android",
        "com.agilebits.onepassword",
        "com.x8bit.bitwarden",
        "proton.android.pass",
        "keepass2android.keepass2android",
        "com.kunzisoft.keepass.free",
        "com.kunzisoft.keepass.libre",
        "com.dashlane",
        "com.lastpass.lpandroid",
        "com.nordpass.android.app.password.manager",
        "org.keepassxc.keepassxc",
        // 2FA authenticators
        "com.google.android.apps.authenticator2",
        "com.authy.authy",
        "com.beemdevelopment.aegis",
        "com.azure.authenticator",
        // Banking, payments & crypto wallets (Portugal + global)
        "com.revolut.revolut",
        "pt.millenniumbcp.mbcp",
        "pt.cgd.caixadirecta",
        "pt.santander.app",
        "pt.activobank.mobile",
        "pt.sibs.android.mbway",
        "pt.bancobpi.bpiapp",
        "pt.novobanco.nbapp",
        "pt.creditoagricola.moey",
        "pt.creditoagricola.caonline",
        "com.paypal.android.p2pmobile",
        "com.transferwise.android",
        "de.number26.android",
        "co.uk.getmondo",
        "com.coinbase.android",
        "com.binance.dev",
        "io.metamask",
        "com.wallet.crypto.trustapp"
    )

    private val BLOCKED_PACKAGE_KEYWORDS: List<String> = listOf(
        ".bank",
        "banking",
        "mbway",
        "caixadirecta",
        "millennium",
        "santander",
        "activobank",
        "novobanco",
        "password",
        "keepass",
        "bitwarden",
        "1password",
        "onepassword",
        "vault",
        "authenticator",
        "keyguard",
        "wallet",
        "crypto",
        "paypal",
        "revolut"
    )

    fun isPackageBlocked(packageName: String?): Boolean {
        val pkg = packageName?.trim()?.lowercase() ?: return false
        if (pkg.isEmpty()) return false
        if (pkg in BLOCKED_PACKAGES) return true
        return BLOCKED_PACKAGE_KEYWORDS.any { pkg.contains(it) }
    }

    fun filter(
        context: PrivacyContext,
        maxMessages: Int = DEFAULT_MAX_MESSAGES,
        maxChars: Int = DEFAULT_MAX_CHARS
    ): PrivacyFilterResult {
        require(maxMessages > 0) { "maxMessages must be positive" }
        require(maxChars > 0) { "maxChars must be positive" }

        if (context.isIncognito) {
            return PrivacyFilterResult(false, "incognito", emptyList())
        }
        if (context.hasPasswordField || context.nodes.any { it.isPassword }) {
            return PrivacyFilterResult(false, "password_field", emptyList())
        }
        if (isPackageBlocked(context.packageName)) {
            return PrivacyFilterResult(false, "blocked_package", emptyList())
        }

        val cleaned = context.nodes
            .asSequence()
            .filter { !it.isEditable && !it.isPassword }
            .sortedBy { it.topPx }
            .map { it.text.replace(Regex("\\s+"), " ").trim() }
            .filter { it.length >= 2 && !TIME_ONLY_REGEX.matches(it) }
            .toList()

        // Deduplicate consecutive identical strings
        val deduped = ArrayList<String>(cleaned.size)
        for (msg in cleaned) {
            if (deduped.isEmpty() || deduped.last() != msg) {
                deduped.add(msg)
            }
        }

        // Keep most recent messages (bottom of screen) within both message & total char caps
        val recentSlice = if (deduped.size > maxMessages) {
            deduped.subList(deduped.size - maxMessages, deduped.size)
        } else {
            deduped
        }

        val bounded = ArrayDeque<String>()
        var totalChars = 0
        for (i in recentSlice.indices.reversed()) {
            val candidate = recentSlice[i]
            val remaining = maxChars - totalChars
            if (remaining <= 0) break
            val fitted = if (candidate.length <= remaining) candidate else candidate.takeLast(remaining)
            if (fitted.isNotBlank()) {
                bounded.addFirst(fitted)
                totalChars += fitted.length
            }
        }

        return PrivacyFilterResult(true, "ok", bounded.toList())
    }
}
