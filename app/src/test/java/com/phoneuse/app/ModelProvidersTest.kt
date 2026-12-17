package com.phoneuse.app

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelProvidersTest {
    @Test fun fastModeIsForTheChatGptPlanAndAnOpenAiApiKey() {
        assertEquals(listOf(AuthMode.CHATGPT, AuthMode.API_KEY), AuthMode.entries.filter { ModelProviders.supportsFast(it) })
    }

    @Test fun astraIsOfferedWithTheChatGptPlanAndWithAnApiKey() {
        for (mode in listOf(AuthMode.CHATGPT, AuthMode.API_KEY)) {
            assertTrue(ModelProviders.presets(mode).contains("gpt-6-astra"))
            assertTrue(ModelProviders.presets(mode).contains("gpt-6.1-terra"))
            assertEquals("gpt-6.2-sol", ModelProviders.presets(mode).first())
        }
    }

    @Test fun aNewerListedModelBecomesTheDefaultUnlessOneWasPicked() {
        val prefs = mutablePreferencesOf()
        assertEquals("gpt-6.2-sol", ModelProviders.chosenModel(prefs, AuthMode.CHATGPT))
        val (default, light) = ModelProviders.upgrades(AuthMode.CHATGPT, listOf("gpt-6.2-sol", "gpt-6.3-sol", "gpt-6.2-terra", "gpt-6-luna", "gpt-7-luna"))
        assertEquals("gpt-6.3-sol", default)
        assertEquals("gpt-7-luna", light)
        prefs[ModelProviders.autoPref(AuthMode.CHATGPT)] = default!!
        prefs[ModelProviders.autoLightPref(AuthMode.CHATGPT)] = light!!
        assertEquals("gpt-6.3-sol", ModelProviders.chosenModel(prefs, AuthMode.CHATGPT))
        assertEquals("gpt-7-luna", ModelProviders.routineModel(prefs, AuthMode.CHATGPT, light = true))
        prefs[ModelProviders.modelPref(AuthMode.CHATGPT)] = "gpt-6-astra"
        assertEquals("gpt-6-astra", ModelProviders.chosenModel(prefs, AuthMode.CHATGPT))
    }

    // The default moved from Terra to Sol: a Terra upgrade saved by an older version must not keep people on Terra.
    @Test fun aSavedUpgradeFromAnotherFamilyIsIgnored() {
        val prefs = mutablePreferencesOf()
        prefs[ModelProviders.autoPref(AuthMode.CHATGPT)] = "gpt-6.2-terra"
        assertEquals("gpt-6.2-sol", ModelProviders.chosenModel(prefs, AuthMode.CHATGPT))
        prefs[ModelProviders.autoPref(AuthMode.CHATGPT)] = "gpt-6.1-sol"
        assertEquals("gpt-6.2-sol", ModelProviders.chosenModel(prefs, AuthMode.CHATGPT))
        prefs[ModelProviders.autoLightPref(AuthMode.CHATGPT)] = "gpt-7-terra"
        assertEquals(SettingsStore.ROUTINE_LIGHT_MODEL, ModelProviders.routineModel(prefs, AuthMode.CHATGPT, light = true))
    }

    @Test fun aModelPickedByHandStaysEvenIfItIsTerra() {
        val prefs = mutablePreferencesOf()
        prefs[ModelProviders.modelPref(AuthMode.CHATGPT)] = "gpt-6.1-terra"
        assertEquals("gpt-6.1-terra", ModelProviders.chosenModel(prefs, AuthMode.CHATGPT))
    }

    @Test fun additionalApiProvidersHaveSeparateKeysModelsAndEndpoints() {
        val modes = ModelProviders.additionalModes
        assertEquals(listOf(
            AuthMode.OPENROUTER, AuthMode.DEEPSEEK, AuthMode.GROQ, AuthMode.MISTRAL, AuthMode.TOGETHER,
            AuthMode.CEREBRAS, AuthMode.FIREWORKS, AuthMode.KIMI, AuthMode.ZAI, AuthMode.QWEN,
            AuthMode.HUGGINGFACE, AuthMode.SAMBANOVA, AuthMode.NEBIUS, AuthMode.SILICONFLOW,
        ), modes)
        assertEquals(modes.size, modes.map { ModelProviders.secretName(it) }.toSet().size)
        assertEquals(modes.size, modes.map { ModelProviders.modelPref(it).name }.toSet().size)
        for (mode in modes) {
            assertTrue(mode.name, ModelProviders.endpoint(mode)!!.baseUrl.startsWith("https://"))
            assertFalse(mode.name, ModelProviders.supportsFast(mode))
            assertFalse(mode.name, ModelProviders.supportsAuto(mode))
            assertEquals(mode.name, "", ModelProviders.defaultModel(mode))
            assertEquals(mode.name, null, ModelProviders.lightModel(mutablePreferencesOf(), mode))
        }
    }

    @Test fun additionalProvidersHaveUniqueCredentialsModelsAndHttpsEndpoints() {
        val modes = ModelProviders.additionalModes
        assertEquals(14, modes.size)
        assertEquals(modes.size, modes.distinct().size)
        assertEquals(modes.size, modes.map { ModelProviders.secretName(it) }.distinct().size)
        assertEquals(modes.size, modes.map { ModelProviders.modelPref(it).name }.distinct().size)
        assertEquals(modes.size, modes.map { ModelProviders.endpoint(it)!!.baseUrl }.distinct().size)
        for (mode in modes) {
            assertTrue(mode.name, ModelProviders.endpoint(mode)!!.baseUrl.startsWith("https://"))
            assertFalse(mode.name, ModelProviders.supportsFast(mode))
            assertFalse(mode.name, ModelProviders.supportsAuto(mode))
            assertEquals(mode.name, "", ModelProviders.defaultModel(mode))
            assertEquals(mode.name, null, ModelProviders.lightModel(mutablePreferencesOf(), mode))
        }
    }

    @Test fun directProvidersAreNotRepeatedInTheOtherMenu() {
        val directNames = ModelProviders.additionalModes.map { ModelProviders.label(it).lowercase() }.toSet()
        val otherNames = CompatibleEndpoints.PRESETS.map { it.name.lowercase() }
        assertEquals(otherNames.size, otherNames.distinct().size)
        assertTrue("Direct provider was duplicated in Other", directNames.intersect(otherNames.toSet()).isEmpty())
        val directUrls = ModelProviders.additionalModes.map { ModelProviders.endpoint(it)!!.baseUrl }.toSet()
        val otherUrls = CompatibleEndpoints.PRESETS.map { it.baseUrl }.toSet()
        assertTrue("Direct API endpoint was duplicated in Other", directUrls.intersect(otherUrls).isEmpty())
    }

    @Test fun grokAndGeminiHaveNoLightModel() {
        assertEquals(null, ModelProviders.lightModel(mutablePreferencesOf(), AuthMode.GROK))
        assertEquals(null, ModelProviders.lightModel(mutablePreferencesOf(), AuthMode.GEMINI))
    }

    @Test fun anOpenAiKeyListsTheGptChatgptAndOFamiliesOnly() {
        for (id in listOf("gpt-6.1-terra", "chatgpt-6-latest", "o5", "o4-mini")) assertTrue(id, ModelProviders.openAiChatModel(id))
        for (id in listOf("text-embedding-3-large", "whisper-1", "dall-e-3", "gpt-6-transcribe", "gpt-6-realtime", "omni-moderation-latest", "gpt-image-2", "gpt-6-tts"))
            assertFalse(id, ModelProviders.openAiChatModel(id))
    }
}
