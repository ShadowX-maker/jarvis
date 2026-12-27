package com.jarvis.assistant.core.governor.adapters

import com.jarvis.assistant.core.governor.registry.AdapterType

/**
 * Factory resolving the reusable LlmProviderAdapter implementation for any AdapterType.
 */
object AdapterFactory {

    private val openAiAdapter by lazy { OpenAiCompatibleAdapter() }
    private val geminiAdapter by lazy { GeminiNativeAdapter() }
    private val tavilyAdapter by lazy { TavilySearchAdapter() }

    fun get(adapterType: AdapterType): LlmProviderAdapter = when (adapterType) {
        AdapterType.GEMINI_NATIVE -> geminiAdapter
        AdapterType.OPENAI_COMPATIBLE, AdapterType.CUSTOM_REST -> openAiAdapter
        AdapterType.TAVILY_SEARCH -> tavilyAdapter
    }
}
