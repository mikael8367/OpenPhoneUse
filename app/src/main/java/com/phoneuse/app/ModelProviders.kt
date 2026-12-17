package com.phoneuse.app

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.phoneuse.i18n.tr
import com.phoneuse.model.ChatCompletionsClient
import com.phoneuse.model.ClaudeClient

/** What each [AuthMode] (the model provider) brings: where its key and chosen model are kept, its model ids. */
object ModelProviders {
    const val KEY_CLAUDE = "claude_api_key"
    const val KEY_XAI = "xai_api_key"
    const val KEY_GEMINI = "gemini_api_key"
    const val KEY_OPENROUTER = "openrouter_api_key"
    const val KEY_DEEPSEEK = "deepseek_api_key"
    const val KEY_GROQ = "groq_api_key"
    const val KEY_MISTRAL = "mistral_api_key"
    const val KEY_TOGETHER = "together_api_key"
    const val KEY_CEREBRAS = "cerebras_api_key"
    const val KEY_FIREWORKS = "fireworks_api_key"
    const val KEY_KIMI = "kimi_api_key"
    const val KEY_ZAI = "zai_api_key"
    const val KEY_QWEN = "qwen_api_key"
    const val KEY_HUGGINGFACE = "huggingface_api_key"
    const val KEY_SAMBANOVA = "sambanova_api_key"
    const val KEY_NEBIUS = "nebius_api_key"
    const val KEY_SILICONFLOW = "siliconflow_api_key"
    const val KEY_COMPATIBLE = "compatible_api_key"

    /** Fallbacks until the user picks from the provider's own list. */
    const val GROK_DEFAULT = "grok-4"
    const val GEMINI_DEFAULT = "gemini-flash-latest"

    const val XAI_BASE_URL = "https://api.x.ai/v1/"
    const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/openai/"
    const val OPENROUTER_BASE_URL = "https://openrouter.ai/api/v1/"
    const val DEEPSEEK_BASE_URL = "https://api.deepseek.com/"
    const val GROQ_BASE_URL = "https://api.groq.com/openai/v1/"
    const val MISTRAL_BASE_URL = "https://api.mistral.ai/v1/"
    const val TOGETHER_BASE_URL = "https://api.together.ai/v1/"
    const val CEREBRAS_BASE_URL = "https://api.cerebras.ai/v1/"
    const val FIREWORKS_BASE_URL = "https://api.fireworks.ai/inference/v1/"
    const val KIMI_BASE_URL = "https://api.moonshot.ai/v1/"
    const val ZAI_BASE_URL = "https://api.z.ai/api/paas/v4/"
    const val QWEN_BASE_URL = "https://dashscope-intl.aliyuncs.com/compatible-mode/v1/"
    const val HUGGINGFACE_BASE_URL = "https://router.huggingface.co/v1/"
    const val SAMBANOVA_BASE_URL = "https://api.sambanova.ai/v1/"
    const val NEBIUS_BASE_URL = "https://api.tokenfactory.nebius.com/v1/"
    const val SILICONFLOW_BASE_URL = "https://api.siliconflow.com/v1/"

    private val ADDITIONAL_MODES = listOf(
        AuthMode.OPENROUTER,
        AuthMode.DEEPSEEK,
        AuthMode.GROQ,
        AuthMode.MISTRAL,
        AuthMode.TOGETHER,
        AuthMode.CEREBRAS,
        AuthMode.FIREWORKS,
        AuthMode.KIMI,
        AuthMode.ZAI,
        AuthMode.QWEN,
        AuthMode.HUGGINGFACE,
        AuthMode.SAMBANOVA,
        AuthMode.NEBIUS,
        AuthMode.SILICONFLOW,
    )
    /** Providers shown directly in the account selector, in addition to Claude, Grok and Gemini. */
    val additionalModes: List<AuthMode> get() = ADDITIONAL_MODES

    /** The Chat Completions backend of providers that use the OpenAI-compatible API. */
    fun endpoint(mode: AuthMode): ChatCompletionsClient.Endpoint? = when (mode) {
        AuthMode.GROK -> ChatCompletionsClient.Endpoint(XAI_BASE_URL, tr("Check your xAI API key", "xAI API 키를 확인해 주세요"))
        AuthMode.GEMINI -> ChatCompletionsClient.Endpoint(GEMINI_BASE_URL, tr("Check your Gemini API key", "Gemini API 키를 확인해 주세요"))
        AuthMode.OPENROUTER -> ChatCompletionsClient.Endpoint(OPENROUTER_BASE_URL, tr("Check your OpenRouter API key", "OpenRouter API 키를 확인해 주세요"))
        AuthMode.DEEPSEEK -> ChatCompletionsClient.Endpoint(DEEPSEEK_BASE_URL, tr("Check your DeepSeek API key", "DeepSeek API 키를 확인해 주세요"))
        AuthMode.GROQ -> ChatCompletionsClient.Endpoint(GROQ_BASE_URL, tr("Check your Groq API key", "Groq API 키를 확인해 주세요"))
        AuthMode.MISTRAL -> ChatCompletionsClient.Endpoint(MISTRAL_BASE_URL, tr("Check your Mistral API key", "Mistral API 키를 확인해 주세요"))
        AuthMode.TOGETHER -> ChatCompletionsClient.Endpoint(TOGETHER_BASE_URL, tr("Check your Together AI API key", "Together AI API 키를 확인해 주세요"))
        AuthMode.CEREBRAS -> ChatCompletionsClient.Endpoint(CEREBRAS_BASE_URL, tr("Check your Cerebras API key", "Cerebras API 키를 확인해 주세요"))
        AuthMode.FIREWORKS -> ChatCompletionsClient.Endpoint(FIREWORKS_BASE_URL, tr("Check your Fireworks API key", "Fireworks API 키를 확인해 주세요"))
        AuthMode.KIMI -> ChatCompletionsClient.Endpoint(KIMI_BASE_URL, tr("Check your Kimi API key", "Kimi API 키를 확인해 주세요"))
        AuthMode.ZAI -> ChatCompletionsClient.Endpoint(ZAI_BASE_URL, tr("Check your Z.ai API key", "Z.ai API 키를 확인해 주세요"))
        AuthMode.QWEN -> ChatCompletionsClient.Endpoint(QWEN_BASE_URL, tr("Check your Qwen API key", "Qwen API 키를 확인해 주세요"))
        AuthMode.HUGGINGFACE -> ChatCompletionsClient.Endpoint(HUGGINGFACE_BASE_URL, tr("Check your Hugging Face token", "Hugging Face 토큰을 확인해 주세요"))
        AuthMode.SAMBANOVA -> ChatCompletionsClient.Endpoint(SAMBANOVA_BASE_URL, tr("Check your SambaNova API key", "SambaNova API 키를 확인해 주세요"))
        AuthMode.NEBIUS -> ChatCompletionsClient.Endpoint(NEBIUS_BASE_URL, tr("Check your Nebius API key", "Nebius API 키를 확인해 주세요"))
        AuthMode.SILICONFLOW -> ChatCompletionsClient.Endpoint(SILICONFLOW_BASE_URL, tr("Check your SiliconFlow API key", "SiliconFlow API 키를 확인해 주세요"))
        else -> null
    }

    /** The Chat Completions backend of [AuthMode.COMPATIBLE] at the base URL the user saved. */
    fun compatibleEndpoint(baseUrl: String): ChatCompletionsClient.Endpoint =
        ChatCompletionsClient.Endpoint(baseUrl, tr("Check the API key for this server", "이 서버의 API 키를 확인해 주세요"))

    /** The encrypted secret that holds this provider's API key; null for the ChatGPT sign-in. */
    fun secretName(mode: AuthMode): String? = when (mode) {
        AuthMode.CHATGPT -> null
        AuthMode.API_KEY -> SettingsStore.KEY_API
        AuthMode.CLAUDE -> KEY_CLAUDE
        AuthMode.GROK -> KEY_XAI
        AuthMode.GEMINI -> KEY_GEMINI
        AuthMode.OPENROUTER -> KEY_OPENROUTER
        AuthMode.DEEPSEEK -> KEY_DEEPSEEK
        AuthMode.GROQ -> KEY_GROQ
        AuthMode.MISTRAL -> KEY_MISTRAL
        AuthMode.TOGETHER -> KEY_TOGETHER
        AuthMode.CEREBRAS -> KEY_CEREBRAS
        AuthMode.FIREWORKS -> KEY_FIREWORKS
        AuthMode.KIMI -> KEY_KIMI
        AuthMode.ZAI -> KEY_ZAI
        AuthMode.QWEN -> KEY_QWEN
        AuthMode.HUGGINGFACE -> KEY_HUGGINGFACE
        AuthMode.SAMBANOVA -> KEY_SAMBANOVA
        AuthMode.NEBIUS -> KEY_NEBIUS
        AuthMode.SILICONFLOW -> KEY_SILICONFLOW
        AuthMode.COMPATIBLE -> KEY_COMPATIBLE
    }

    /** Every provider keeps its own chosen model; the ChatGPT plan and OpenAI key share theirs. */
    fun modelPref(mode: AuthMode): Preferences.Key<String> = when (mode) {
        AuthMode.CHATGPT, AuthMode.API_KEY -> MODEL_OPENAI
        AuthMode.CLAUDE -> MODEL_CLAUDE
        AuthMode.GROK -> MODEL_GROK
        AuthMode.GEMINI -> MODEL_GEMINI
        AuthMode.OPENROUTER -> MODEL_OPENROUTER
        AuthMode.DEEPSEEK -> MODEL_DEEPSEEK
        AuthMode.GROQ -> MODEL_GROQ
        AuthMode.MISTRAL -> MODEL_MISTRAL
        AuthMode.TOGETHER -> MODEL_TOGETHER
        AuthMode.CEREBRAS -> MODEL_CEREBRAS
        AuthMode.FIREWORKS -> MODEL_FIREWORKS
        AuthMode.KIMI -> MODEL_KIMI
        AuthMode.ZAI -> MODEL_ZAI
        AuthMode.QWEN -> MODEL_QWEN
        AuthMode.HUGGINGFACE -> MODEL_HUGGINGFACE
        AuthMode.SAMBANOVA -> MODEL_SAMBANOVA
        AuthMode.NEBIUS -> MODEL_NEBIUS
        AuthMode.SILICONFLOW -> MODEL_SILICONFLOW
        AuthMode.COMPATIBLE -> MODEL_COMPATIBLE
    }

    fun defaultModel(mode: AuthMode): String = when (mode) {
        AuthMode.CHATGPT, AuthMode.API_KEY -> SettingsStore.DEFAULT_MODEL
        AuthMode.CLAUDE -> ClaudeClient.DEFAULT_MODEL
        AuthMode.GROK -> GROK_DEFAULT
        AuthMode.GEMINI -> GEMINI_DEFAULT
        // These providers publish changing catalogs; the user chooses from the live list.
        AuthMode.OPENROUTER, AuthMode.DEEPSEEK, AuthMode.GROQ, AuthMode.MISTRAL, AuthMode.TOGETHER,
        AuthMode.CEREBRAS, AuthMode.FIREWORKS, AuthMode.KIMI, AuthMode.ZAI, AuthMode.QWEN,
        AuthMode.HUGGINGFACE, AuthMode.SAMBANOVA, AuthMode.NEBIUS, AuthMode.SILICONFLOW,
        AuthMode.COMPATIBLE -> ""
    }

    /** A single-model endpoint can use its only model; other dynamic catalogs require an explicit choice. */
    fun defaultModel(prefs: Preferences, mode: AuthMode): String {
        val base = defaultModel(mode)
        val saved = prefs[autoPref(mode)]?.takeIf { it.isNotBlank() }
        return if (base.isBlank()) saved.orEmpty() else saved?.takeIf { upgradesFrom(base, it) } ?: base
    }

    /** The quick model for the helper, routines and side calls; null = use the chosen model. */
    fun lightModel(mode: AuthMode): String? = when (mode) {
        AuthMode.CHATGPT, AuthMode.API_KEY -> SettingsStore.ROUTINE_LIGHT_MODEL
        AuthMode.CLAUDE -> ClaudeClient.LIGHT_MODEL
        AuthMode.GROK, AuthMode.GEMINI, AuthMode.OPENROUTER, AuthMode.DEEPSEEK,
        AuthMode.GROQ, AuthMode.MISTRAL, AuthMode.TOGETHER, AuthMode.CEREBRAS, AuthMode.FIREWORKS,
        AuthMode.KIMI, AuthMode.ZAI, AuthMode.QWEN, AuthMode.HUGGINGFACE, AuthMode.SAMBANOVA,
        AuthMode.NEBIUS, AuthMode.SILICONFLOW, AuthMode.COMPATIBLE -> null
    }

    /** Whether this provider has a stable built-in model family that supports automatic upgrades. */
    fun supportsAuto(mode: AuthMode): Boolean =
        mode != AuthMode.COMPATIBLE && mode !in ADDITIONAL_MODES

    /** [lightModel], or the newer one of its family the provider's own list showed last. */
    fun lightModel(prefs: Preferences, mode: AuthMode): String? =
        lightModel(mode)?.let { base -> prefs[autoLightPref(mode)]?.takeIf { upgradesFrom(base, it) } ?: base }

    /**
     * A saved upgrade counts only while it is a newer model of [base]'s family: when a new version moves the default
     * to another family (Terra to Sol), an upgrade an older version saved for the old one is left behind.
     */
    private fun upgradesFrom(base: String, saved: String): Boolean =
        saved.isNotBlank() && ModelUpgrade.newest(base, listOf(saved)) == saved

    /** The newest default and light model [listed] holds for [mode]. */
    fun upgrades(mode: AuthMode, listed: List<String>): Pair<String?, String?> =
        if (mode == AuthMode.COMPATIBLE || mode in ADDITIONAL_MODES) listed.singleOrNull() to null
        else ModelUpgrade.newest(defaultModel(mode), listed) to lightModel(mode)?.let { ModelUpgrade.newest(it, listed) }

    /** Updates only automatic model choices from a successful catalog response, including an empty catalog. */
    fun rememberListedModels(prefs: MutablePreferences, mode: AuthMode, listed: List<String>) {
        val (default, light) = upgrades(mode, listed)
        if (default != null) prefs[autoPref(mode)] = default else prefs.remove(autoPref(mode))
        if (light != null) prefs[autoLightPref(mode)] = light else prefs.remove(autoLightPref(mode))
    }

    /** Ids offered before (and beside) the provider's own list. */
    fun presets(mode: AuthMode): List<String> = when (mode) {
        AuthMode.CHATGPT, AuthMode.API_KEY -> MODEL_PRESETS
        AuthMode.CLAUDE -> ClaudeClient.MODELS
        AuthMode.GROK, AuthMode.GEMINI, AuthMode.OPENROUTER, AuthMode.DEEPSEEK,
        AuthMode.GROQ, AuthMode.MISTRAL, AuthMode.TOGETHER, AuthMode.CEREBRAS, AuthMode.FIREWORKS,
        AuthMode.KIMI, AuthMode.ZAI, AuthMode.QWEN, AuthMode.HUGGINGFACE, AuthMode.SAMBANOVA,
        AuthMode.NEBIUS, AuthMode.SILICONFLOW, AuthMode.COMPATIBLE -> emptyList()
    }

    /** Fast mode is OpenAI's priority tier: the ChatGPT plan and an API key can ask for it. */
    fun supportsFast(mode: AuthMode): Boolean = mode == AuthMode.CHATGPT || mode == AuthMode.API_KEY

    /** Hosted web search is OpenAI's and Claude's. */
    fun supportsWebSearch(mode: AuthMode): Boolean = mode == AuthMode.CHATGPT || mode == AuthMode.API_KEY || mode == AuthMode.CLAUDE

    fun chosenModel(prefs: Preferences, mode: AuthMode): String =
        prefs[modelPref(mode)]?.takeIf { it.isNotBlank() } ?: defaultModel(prefs, mode)

    fun routineModel(prefs: Preferences, mode: AuthMode, light: Boolean): String =
        if (light) lightModel(prefs, mode) ?: chosenModel(prefs, mode) else chosenModel(prefs, mode)

    /** What the key field shows while empty: the start every key of that provider has. */
    fun keyHint(mode: AuthMode): String = when (mode) {
        AuthMode.CLAUDE -> "sk-ant-…"
        AuthMode.GROK -> "xai-…"
        AuthMode.GEMINI -> "AIza…"
        AuthMode.OPENROUTER -> "sk-or-v1-…"
        AuthMode.GROQ -> "gsk_…"
        AuthMode.HUGGINGFACE -> "hf_…"
        else -> "sk-…"
    }

    fun label(mode: AuthMode): String = when (mode) {
        AuthMode.CHATGPT -> tr("ChatGPT subscription", "ChatGPT 구독")
        AuthMode.API_KEY -> tr("OpenAI API key", "OpenAI API 키")
        AuthMode.CLAUDE -> "Claude"
        AuthMode.GROK -> "Grok"
        AuthMode.GEMINI -> "Gemini"
        AuthMode.OPENROUTER -> "OpenRouter"
        AuthMode.DEEPSEEK -> "DeepSeek"
        AuthMode.GROQ -> "Groq"
        AuthMode.MISTRAL -> "Mistral"
        AuthMode.TOGETHER -> "Together AI"
        AuthMode.CEREBRAS -> "Cerebras"
        AuthMode.FIREWORKS -> "Fireworks"
        AuthMode.KIMI -> "Kimi"
        AuthMode.ZAI -> "Z.ai (GLM)"
        AuthMode.QWEN -> "Qwen"
        AuthMode.HUGGINGFACE -> "Hugging Face"
        AuthMode.SAMBANOVA -> "SambaNova"
        AuthMode.NEBIUS -> "Nebius"
        AuthMode.SILICONFLOW -> "SiliconFlow"
        AuthMode.COMPATIBLE -> tr("OpenAI-compatible", "OpenAI 호환")
    }

    /**
     * The model ids [mode]'s own models endpoint lists for [apiKey], chat models only; empty for OpenAI (its
     * presets are the list). [baseUrl] is [AuthMode.COMPATIBLE]'s server.
     */
    suspend fun listModels(mode: AuthMode, apiKey: String, http: okhttp3.OkHttpClient, baseUrl: String = ""): List<String> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            when (mode) {
                AuthMode.CLAUDE -> ClaudeClient.listModels(ClaudeClient.sdkClient(apiKey))
                AuthMode.GROK, AuthMode.GEMINI, AuthMode.OPENROUTER, AuthMode.DEEPSEEK,
                AuthMode.GROQ, AuthMode.MISTRAL, AuthMode.TOGETHER, AuthMode.CEREBRAS, AuthMode.FIREWORKS,
                AuthMode.KIMI, AuthMode.ZAI, AuthMode.QWEN, AuthMode.HUGGINGFACE, AuthMode.SAMBANOVA,
                AuthMode.NEBIUS, AuthMode.SILICONFLOW ->
                    ChatCompletionsClient.listModels(endpoint(mode)!!, apiKey, http).filter(::chatCapable)
                AuthMode.COMPATIBLE -> ChatCompletionsClient.listModels(compatibleEndpoint(baseUrl), apiKey, http).filter(::chatCapable)
                AuthMode.CHATGPT -> com.phoneuse.auth.PlanModels.list(http, apiKey)
                AuthMode.API_KEY -> com.phoneuse.auth.PlanModels.list(http, apiKey).filter(::openAiChatModel).sorted()
            }
        }

    /** Model ids a provider's list holds that cannot drive the agent (embeddings, image and speech models). */
    fun chatCapable(id: String): Boolean {
        val lower = id.lowercase()
        return NOT_CHAT.none { it in lower }
    }

    /** An OpenAI API model that can drive the agent: the gpt, chatgpt and o families, without speech or search ones. */
    fun openAiChatModel(id: String): Boolean {
        val lower = id.lowercase()
        val family = lower.startsWith("gpt-") || lower.startsWith("chatgpt-") || OPENAI_O.containsMatchIn(lower)
        return family && chatCapable(lower) && OPENAI_NOT_CHAT.none { it in lower }
    }

    private val OPENAI_O = Regex("""^o\d""")
    private val OPENAI_NOT_CHAT = listOf("transcribe", "search", "realtime", "moderation", "instruct")
    private val NOT_CHAT = listOf("embedding", "imagen", "imagine", "-image", "veo", "tts", "aqa", "audio", "live", "lyria", "robotics")

    private val MODEL_OPENAI = stringPreferencesKey("model")
    private val MODEL_CLAUDE = stringPreferencesKey("model_claude")
    private val MODEL_GROK = stringPreferencesKey("model_grok")
    private val MODEL_GEMINI = stringPreferencesKey("model_gemini")
    private val MODEL_OPENROUTER = stringPreferencesKey("model_openrouter")
    private val MODEL_DEEPSEEK = stringPreferencesKey("model_deepseek")
    private val MODEL_GROQ = stringPreferencesKey("model_groq")
    private val MODEL_MISTRAL = stringPreferencesKey("model_mistral")
    private val MODEL_TOGETHER = stringPreferencesKey("model_together")
    private val MODEL_CEREBRAS = stringPreferencesKey("model_cerebras")
    private val MODEL_FIREWORKS = stringPreferencesKey("model_fireworks")
    private val MODEL_KIMI = stringPreferencesKey("model_kimi")
    private val MODEL_ZAI = stringPreferencesKey("model_zai")
    private val MODEL_QWEN = stringPreferencesKey("model_qwen")
    private val MODEL_HUGGINGFACE = stringPreferencesKey("model_huggingface")
    private val MODEL_SAMBANOVA = stringPreferencesKey("model_sambanova")
    private val MODEL_NEBIUS = stringPreferencesKey("model_nebius")
    private val MODEL_SILICONFLOW = stringPreferencesKey("model_siliconflow")
    private val MODEL_COMPATIBLE = stringPreferencesKey("model_compatible")

    /** Where the newer default and light model found in [mode]'s own list are kept. */
    fun autoPref(mode: AuthMode): Preferences.Key<String> = stringPreferencesKey("auto_model_" + mode.name.lowercase())
    fun autoLightPref(mode: AuthMode): Preferences.Key<String> = stringPreferencesKey("auto_light_model_" + mode.name.lowercase())
}
