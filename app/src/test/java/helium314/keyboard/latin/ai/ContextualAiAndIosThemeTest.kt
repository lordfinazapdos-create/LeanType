/*
 * Copyright (C) 2026 LeanType Contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package helium314.keyboard.latin.ai

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.App
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.getCodeForToolbarKey
import helium314.keyboard.latin.utils.getCodeForToolbarKeyLongClick
import helium314.keyboard.latin.utils.getPinnedToolbarKeys
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SettingsContainer
import helium314.keyboard.settings.SettingsDestination
import helium314.keyboard.settings.SettingsWithoutKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ContextualAiAndIosThemeTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext<App>()

    // ======================== 1. iOS Theme & Key Geometry Invariants ========================

    @Test
    fun iosThemesAreDefaultWith6dpSoftCornersAndBorders() {
        assertEquals(KeyboardTheme.THEME_IOS_LIGHT, Defaults.PREF_THEME_COLORS)
        assertEquals(KeyboardTheme.THEME_IOS_DARK, Defaults.PREF_THEME_COLORS_NIGHT)
        assertEquals(KeyboardTheme.STYLE_ROUNDED, Defaults.PREF_THEME_STYLE)
        assertTrue(Defaults.PREF_THEME_KEY_BORDERS)
        assertEquals(6f, Defaults.PREF_KEY_BORDER_RADIUS, 0.001f)
        assertEquals(6f, Defaults.PREF_KEY_BORDER_RADIUS_FUNCTIONAL, 0.001f)
        assertEquals(6f, Defaults.PREF_KEY_BORDER_RADIUS_ACTION, 0.001f)
    }

    @Test
    fun iosLightAndDarkPalettesMatchAppleSpec() {
        val prefs = context.prefs()
        val light = KeyboardTheme.getThemeColors(
            KeyboardTheme.THEME_IOS_LIGHT, KeyboardTheme.STYLE_ROUNDED, context, prefs, isNight = false, loadBackgroundImage = false
        )
        assertEquals(Color.parseColor("#D1D4D9"), light.get(ColorType.MAIN_BACKGROUND))
        assertEquals(Color.parseColor("#FFFFFF"), light.get(ColorType.KEY_BACKGROUND))
        assertEquals(Color.parseColor("#ACB3BF"), light.get(ColorType.FUNCTIONAL_KEY_BACKGROUND))
        assertEquals(Color.parseColor("#000000"), light.get(ColorType.KEY_TEXT))

        val dark = KeyboardTheme.getThemeColors(
            KeyboardTheme.THEME_IOS_DARK, KeyboardTheme.STYLE_ROUNDED, context, prefs, isNight = true, loadBackgroundImage = false
        )
        assertEquals(Color.parseColor("#1C1C1E"), dark.get(ColorType.MAIN_BACKGROUND))
        assertEquals(Color.parseColor("#4C4C4E"), dark.get(ColorType.KEY_BACKGROUND))
        assertEquals(Color.parseColor("#2C2C2E"), dark.get(ColorType.FUNCTIONAL_KEY_BACKGROUND))
        assertEquals(Color.parseColor("#FFFFFF"), dark.get(ColorType.KEY_TEXT))

        val dayOptions = KeyboardTheme.getAvailableDefaultColors(prefs, isNight = false)
        assertEquals(KeyboardTheme.THEME_IOS_LIGHT, dayOptions.first())
        assertTrue(KeyboardTheme.THEME_IOS_DARK in dayOptions)

        val nightOptions = KeyboardTheme.getAvailableDefaultColors(prefs, isNight = true)
        assertEquals(KeyboardTheme.THEME_IOS_DARK, nightOptions.first())
    }

    // ======================== 2. Echo & Contextual Toolbar / Settings Wiring ========================

    @Test
    fun echoAndSuggestToolbarKeysAreMappedAndPinnedInStandardFlavor() {
        val prefs = context.prefs()
        assertEquals(KeyCode.SUGGEST_REPLY, getCodeForToolbarKey(ToolbarKey.SUGGEST_REPLY))
        assertEquals(KeyCode.ECHO, getCodeForToolbarKey(ToolbarKey.ECHO))
        assertEquals(KeyCode.ECHO_OPEN_CHAT, getCodeForToolbarKeyLongClick(ToolbarKey.ECHO))

        if (BuildConfig.FLAVOR != "offline") {
            val pinned = getPinnedToolbarKeys(prefs)
            assertTrue("ECHO must be pinned by default", ToolbarKey.ECHO in pinned)
            assertTrue("SUGGEST_REPLY must be pinned by default", ToolbarKey.SUGGEST_REPLY in pinned)
        }
    }

    @Test
    fun contextualAndEchoSettingsMapToAiIntegrationScreen() {
        val container = SettingsContainer(context)
        val expectedKeys = listOf(
            SettingsWithoutKey.AI_REWRITE_TONE,
            SettingsWithoutKey.CONTEXT_READER_ACCESSIBILITY,
            SettingsWithoutKey.ECHO_OPENBOT_URL,
            SettingsWithoutKey.ECHO_OPENBOT_TOKEN,
            SettingsWithoutKey.ECHO_CHAT_LINK
        )
        for (key in expectedKeys) {
            assertNotNull("Setting missing from container: $key", container[key])
            assertEquals("Wrong screen for $key", SettingsDestination.AIIntegration, container.screenOf(key))
        }
    }

    // ======================== 3. PrivacyFilter Invariants (INV-PRIV-1..5) ========================

    @Test
    fun privacyFilterBlocksIncognitoMode() {
        val ctx = PrivacyContext(
            packageName = "com.whatsapp",
            hasPasswordField = false,
            nodes = listOf(CapturedNode("Olá, tudo bem?", topPx = 100)),
            isIncognito = true
        )
        val result = PrivacyFilter.filter(ctx)
        assertFalse(result.allowed)
        assertEquals("incognito", result.reason)
        assertTrue(result.messages.isEmpty())
    }

    @Test
    fun privacyFilterBlocksPasswordFields() {
        val ctx = PrivacyContext(
            packageName = "com.whatsapp",
            hasPasswordField = true,
            nodes = listOf(CapturedNode("Some visible text", topPx = 100))
        )
        val result = PrivacyFilter.filter(ctx)
        assertFalse(result.allowed)
        assertEquals("password_field", result.reason)
        assertTrue(result.messages.isEmpty())
    }

    @Test
    fun privacyFilterBlocksSensitiveBankingVault2FaAndSettingsPackages() {
        val blockedPackages = listOf(
            "com.android.settings",
            "pt.millenniumbcp.mbcp",
            "pt.cgd.caixadirecta",
            "pt.sibs.android.mbway",
            "com.revolut.revolut",
            "com.x8bit.bitwarden",
            "com.onepassword.android",
            "com.google.android.apps.authenticator2",
            "com.example.mybanking.app"
        )
        for (pkg in blockedPackages) {
            val result = PrivacyFilter.filter(
                PrivacyContext(
                    packageName = pkg,
                    hasPasswordField = false,
                    nodes = listOf(CapturedNode("Balance 1200 EUR", topPx = 120))
                )
            )
            assertFalse("Expected $pkg to be blocked", result.allowed)
            assertEquals("blocked_package", result.reason)
            assertTrue("Expected empty messages for $pkg", result.messages.isEmpty())
        }
    }

    @Test
    fun privacyFilterSortsDeduplicatesAndCapsAllowedChatContext() {
        val nodes = listOf(
            CapturedNode("Msg 10", topPx = 1000),
            CapturedNode("14:32", topPx = 150),
            CapturedNode("Msg 1", topPx = 100),
            CapturedNode("Msg 2", topPx = 200),
            CapturedNode("Msg 2", topPx = 210),
            CapturedNode("Draft typing...", topPx = 1100, isEditable = true),
            CapturedNode("Msg 3", topPx = 300),
            CapturedNode("Msg 4", topPx = 400),
            CapturedNode("Msg 5", topPx = 500),
            CapturedNode("Msg 6", topPx = 600),
            CapturedNode("Msg 7", topPx = 700),
            CapturedNode("Msg 8", topPx = 800),
            CapturedNode("Msg 9", topPx = 900)
        )
        val result = PrivacyFilter.filter(
            PrivacyContext(packageName = "com.whatsapp", hasPasswordField = false, nodes = nodes),
            maxMessages = 8,
            maxChars = 1500
        )
        assertTrue(result.allowed)
        assertEquals(8, result.messages.size)
        assertEquals("Msg 3", result.messages.first())
        assertEquals("Msg 10", result.messages.last())
        assertFalse(result.messages.any { it == "14:32" || it.contains("Draft") })
        assertTrue(result.messages.sumOf { it.length } <= 1500)
    }

    // ======================== 4. Multilingual Rewrite & Echo Prompt/Parser ========================

    @Test
    fun rewritePromptPreservesLanguageAndAppliesAllTones() {
        for (tone in RewriteTone.entries) {
            val prompt = ContextualPromptBuilder.buildRewritePrompt("Ola, confirmo amanha as 10h.", tone)
            assertTrue(prompt.contains("NEVER translate or switch languages"))
            assertTrue(prompt.contains("PT-PT stays PT-PT"))
            assertTrue(prompt.contains("Ola, confirmo amanha as 10h."))
        }
        assertTrue(ContextualPromptBuilder.buildRewritePrompt("hi", RewriteTone.DIRECT).contains("direct, objective"))
        assertTrue(ContextualPromptBuilder.buildRewritePrompt("hi", RewriteTone.PROFESSIONAL).contains("professional tone"))
        assertTrue(ContextualPromptBuilder.buildRewritePrompt("hi", RewriteTone.SHORT).contains("short and punchy"))
    }

    @Test
    fun echoPromptTargetsEchoAgentAndPtPtVoiceStyle() {
        assertEquals("agent-1c4c8426-5f4a-4e46-a0cf-6e854dacd9b2", ContextualPromptBuilder.ECHO_AGENT_ID)
        val prompt = ContextualPromptBuilder.buildContextualSuggestionPrompt(
            SuggestionRequest(
                appPackage = "com.whatsapp",
                visibleMessages = listOf("Consegues enviar a proposta hoje?"),
                draftText = "",
                tone = RewriteTone.DIRECT,
                echoMode = true
            )
        )
        assertTrue(prompt.contains("ECHO MODE"))
        assertTrue(prompt.contains("European Portuguese (PT-PT)"))
        assertTrue(prompt.contains("avoid gerunds"))
        assertTrue(prompt.contains("Consegues enviar a proposta hoje?"))
    }

    @Test
    fun parseSuggestionResponseHandlesJsonFencesDedupeCapAndInvalidInput() {
        val fenced = """
            ```json
            {"detectedLanguage":"pt-PT","suggestions":["Sim, envio ainda hoje.","Envio já a seguir, obrigado!","Sim, envio ainda hoje.","Só consigo amanhã de manhã.","Extra 4th chip ignored"]}
            ```
        """.trimIndent()
        val parsed = ContextualPromptBuilder.parseSuggestionResponse(fenced)
        assertNotNull(parsed)
        assertEquals("pt-PT", parsed!!.detectedLanguage)
        assertEquals(3, parsed.suggestions.size)
        assertEquals("Sim, envio ainda hoje.", parsed.suggestions[0])
        assertEquals("Envio já a seguir, obrigado!", parsed.suggestions[1])
        assertEquals("Só consigo amanhã de manhã.", parsed.suggestions[2])

        assertNull(ContextualPromptBuilder.parseSuggestionResponse(""))
        assertNull(ContextualPromptBuilder.parseSuggestionResponse("not json at all"))
        assertNull(ContextualPromptBuilder.parseSuggestionResponse("""{"detectedLanguage":"en","suggestions":[]}"""))
    }

    // ======================== 5. Planted-Bug Verification (Invariants Must Fail on Bugs) ========================

    @Test
    fun plantedBug_invalidSuggestionResponseViolatesInvariants() {
        val plantedViolations = listOf<() -> SuggestionResponse>(
            { SuggestionResponse("pt-PT", emptyList()) },
            { SuggestionResponse("pt-PT", listOf("1", "2", "3", "4")) },
            { SuggestionResponse("   ", listOf("Ok")) },
            { SuggestionResponse("en", listOf("Ok", "   ")) }
        )
        for ((index, planted) in plantedViolations.withIndex()) {
            var caught = false
            try {
                planted()
            } catch (_: IllegalArgumentException) {
                caught = true
            }
            assertTrue("Planted bug #$index was NOT caught by SuggestionResponse invariant!", caught)
        }
    }

    @Test
    fun plantedBug_injectedPasswordNodeInsideAllowedChatIsBlocked() {
        val poisonedContext = PrivacyContext(
            packageName = "com.whatsapp",
            hasPasswordField = false,
            nodes = listOf(
                CapturedNode("Bom dia!", topPx = 100, isPassword = false),
                CapturedNode("s3cr3t-pin", topPx = 200, isPassword = true)
            )
        )
        val result = PrivacyFilter.filter(poisonedContext)
        assertFalse("Planted password node MUST fail privacy gate", result.allowed)
        assertEquals("password_field", result.reason)
        assertTrue("Planted password node MUST leak zero messages", result.messages.isEmpty())
    }

    @Test
    fun plantedBug_blockedBankPackageWithBenignTextIsBlocked() {
        val poisonedContext = PrivacyContext(
            packageName = "pt.millenniumbcp.mbcp",
            hasPasswordField = false,
            nodes = listOf(CapturedNode("Olá, tudo bem?", topPx = 100))
        )
        val result = PrivacyFilter.filter(poisonedContext)
        assertFalse("Planted banking package MUST fail privacy gate", result.allowed)
        assertEquals("blocked_package", result.reason)
        assertTrue(result.messages.isEmpty())
    }
}
