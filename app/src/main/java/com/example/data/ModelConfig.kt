package com.example.data

/**
 * Single source of truth for all Gemini API model names and limits.
 */
object ModelConfig {
    const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com"

    // Interactions API audio transcription with word-level timestamps
    const val TRANSCRIBE_MODEL = "gemini-3.5-transcribe"

    // Fallback English translation models (primary model is discovered at runtime via /v1beta/models)
    const val TRANSLATE_MODEL = "gemini-3.8-flash"
    const val TRANSLATE_FALLBACK_MODEL = "gemini-3.5-flash-lite"

    // Maximum supported audio length (30 minutes)
    const val MAX_AUDIO_DURATION_MS = 30L * 60L * 1000L
}
