package com.phoneuse.app

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Test

class ModelCatalogRegressionTest {
    @Test fun grokAndGroqKeepTheirOwnBackends() {
        assertEquals(ModelProviders.XAI_BASE_URL, ModelProviders.endpoint(AuthMode.GROK)?.baseUrl)
        assertEquals(ModelProviders.GROQ_BASE_URL, ModelProviders.endpoint(AuthMode.GROQ)?.baseUrl)
    }

    @Test fun anEmptyDynamicCatalogClearsItsStaleAutomaticModel() {
        val prefs = mutablePreferencesOf()
        prefs[ModelProviders.autoPref(AuthMode.GROQ)] = "llama-previous-single-model"
        ModelProviders.rememberListedModels(prefs, AuthMode.GROQ, emptyList())
        assertEquals(null, prefs[ModelProviders.autoPref(AuthMode.GROQ)])
        assertEquals("", ModelProviders.chosenModel(prefs, AuthMode.GROQ))
    }

    @Test fun anEmptyCatalogDoesNotEraseAHandPickedModelOrBuiltInDefault() {
        val picked = mutablePreferencesOf()
        picked[ModelProviders.modelPref(AuthMode.GROQ)] = "my-explicit-model"
        ModelProviders.rememberListedModels(picked, AuthMode.GROQ, emptyList())
        assertEquals("my-explicit-model", ModelProviders.chosenModel(picked, AuthMode.GROQ))
        val builtIn = mutablePreferencesOf()
        builtIn[ModelProviders.autoPref(AuthMode.CHATGPT)] = "gpt-6.3-sol"
        ModelProviders.rememberListedModels(builtIn, AuthMode.CHATGPT, emptyList())
        assertEquals(SettingsStore.DEFAULT_MODEL, ModelProviders.chosenModel(builtIn, AuthMode.CHATGPT))
    }
}
