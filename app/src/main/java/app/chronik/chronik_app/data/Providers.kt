package app.chronik.chronik_app.data

import java.util.UUID

data class ProviderPreset(
    val key: String,
    val name: String,
    val baseUrl: String,
    val protocol: ProviderProtocol,
    val transcriptionEnabled: Boolean,
    val chatHint: String = "",
    val transcriptionHint: String? = null,
    val blurb: String
)

val ProviderPresets: List<ProviderPreset> = listOf(
    ProviderPreset(
        key = "openai",
        name = "OpenAI",
        baseUrl = "https://api.openai.com/v1",
        protocol = ProviderProtocol.OPENAI,
        transcriptionEnabled = true,
        chatHint = "gpt-4.1",
        transcriptionHint = "gpt-4o-transcribe-diarize",
        blurb = "Chat + Whisper / GPT transcription, including diarization models."
    ),
    ProviderPreset(
        key = "groq",
        name = "Groq",
        baseUrl = "https://api.groq.com/openai/v1",
        protocol = ProviderProtocol.OPENAI,
        transcriptionEnabled = true,
        chatHint = "llama-3.3-70b-versatile",
        transcriptionHint = "whisper-large-v3",
        blurb = "Fast open models, with Whisper-compatible transcription."
    ),
    ProviderPreset(
        key = "openrouter",
        name = "OpenRouter",
        baseUrl = "https://openrouter.ai/api/v1",
        protocol = ProviderProtocol.OPENAI,
        transcriptionEnabled = true,
        chatHint = "openai/gpt-4.1",
        transcriptionHint = "openai/whisper-large-v3-turbo",
        blurb = "One key for chat and speech-to-text. STT models are discovered from OpenRouter's transcription catalogue."
    ),
    ProviderPreset(
        key = "deepseek",
        name = "DeepSeek",
        baseUrl = "https://api.deepseek.com/v1",
        protocol = ProviderProtocol.OPENAI,
        transcriptionEnabled = false,
        chatHint = "deepseek-chat",
        blurb = "Chat models. Transcription requires a second provider."
    ),
    ProviderPreset(
        key = "anthropic",
        name = "Anthropic",
        baseUrl = "https://api.anthropic.com/v1",
        protocol = ProviderProtocol.ANTHROPIC,
        transcriptionEnabled = false,
        chatHint = "claude-sonnet-4-5",
        blurb = "Claude chat models. No audio transcription endpoint."
    ),
    ProviderPreset(
        key = "gemini",
        name = "Google Gemini",
        baseUrl = "https://generativelanguage.googleapis.com/v1beta",
        protocol = ProviderProtocol.GEMINI,
        transcriptionEnabled = true,
        chatHint = "gemini-2.5-flash",
        transcriptionHint = "gemini-2.5-flash",
        blurb = "Multimodal chat + audio transcription and speaker turns."
    ),
    ProviderPreset(
        key = "custom",
        name = "Custom / LAN",
        baseUrl = "",
        protocol = ProviderProtocol.OPENAI,
        transcriptionEnabled = true,
        blurb = "Any OpenAI-compatible endpoint, including Ollama or LM Studio."
    )
)

fun newProviderId(): String = "p_" + UUID.randomUUID().toString().replace("-", "").take(12)

fun protocolFromBaseUrl(baseUrl: String): ProviderProtocol {
    val host = baseUrl.lowercase()
    return when {
        host.contains("anthropic.com") -> ProviderProtocol.ANTHROPIC
        host.contains("generativelanguage.googleapis.com") -> ProviderProtocol.GEMINI
        else -> ProviderProtocol.OPENAI
    }
}

fun transcriptionAvailable(protocol: ProviderProtocol, baseUrl: String): Boolean {
    val normalized = baseUrl.lowercase()
    return when (protocol) {
        ProviderProtocol.ANTHROPIC -> false
        ProviderProtocol.GEMINI -> true
        ProviderProtocol.OPENAI -> !normalized.contains("deepseek.com")
    }
}

fun normalizeBaseUrl(protocol: ProviderProtocol, raw: String): String {
    var value = raw.trim().trimEnd('/')
    if (value.isBlank()) return value
    if (!value.startsWith("http://") && !value.startsWith("https://")) {
        value = "https://$value"
    }
    val hasPath = value.substringAfter("://").contains('/')
    return when {
        hasPath -> value
        protocol == ProviderProtocol.OPENAI -> "$value/v1"
        protocol == ProviderProtocol.ANTHROPIC -> "$value/v1"
        protocol == ProviderProtocol.GEMINI -> "$value/v1beta"
        else -> value
    }
}

/**
 * Model discovery from provider APIs returns every model id. These heuristics
 * classify only models that can be selected for a real app operation:
 * text chat, file transcription, and (when advertised) diarization.
 */
fun classifyModels(
    protocol: ProviderProtocol,
    rawIds: List<String>,
    transcriptionEnabled: Boolean
): List<ModelInfo> {
    val result = LinkedHashSet<ModelInfo>()
    rawIds.mapNotNull { it.trim().takeIf(String::isNotBlank) }
        .distinct()
        .forEach { id ->
            val lower = id.lowercase()
            when (protocol) {
                ProviderProtocol.ANTHROPIC -> {
                    if (!isObviouslyNonChat(lower)) {
                        result += ModelInfo(id = id, chat = true)
                    }
                }

                ProviderProtocol.GEMINI -> {
                    if (!lower.contains("embed") && !lower.contains("aqa") &&
                        !lower.contains("imagen") && !lower.contains("veo") &&
                        !lower.contains("tts") && !lower.contains("robotics")
                    ) {
                        result += ModelInfo(
                            id = id,
                            chat = true,
                            transcription = true,
                            diarization = true,
                            note = "Multimodal: chat + audio transcription"
                        )
                    }
                }

                ProviderProtocol.OPENAI -> {
                    val isTranscription = lower.contains("whisper") ||
                        lower.contains("transcribe") ||
                        lower.contains("speech-to-text") ||
                        lower.contains("speech_to_text") ||
                        lower.contains("stt-") ||
                        lower.contains("/stt")
                    if (isTranscription) {
                        if (transcriptionEnabled) {
                            val diarization = lower.contains("diarize")
                            result += ModelInfo(
                                id = id,
                                transcription = true,
                                diarization = diarization,
                                note = if (diarization) "Speaker diarization" else "Transcription"
                            )
                        }
                        return@forEach
                    }
                    if (isObviouslyNonChat(lower)) return@forEach
                    result += ModelInfo(id = id, chat = true)
                }
            }
        }
    return result.sortedWith(
        compareByDescending<ModelInfo> { it.chat }
            .thenByDescending { it.diarization }
            .thenByDescending { it.transcription }
            .thenBy { it.id.lowercase() }
    )
}

private fun isObviouslyNonChat(lower: String): Boolean {
    val blocked = listOf(
        "embed", "embedding", "moderation", "tts", "text-to-speech",
        "dall-e", "image", "imagen", "rerank", "realtime", "speech",
        "audio", "whisper", "transcribe", "tts-", "sora", "veo",
        "aqa", "babbage", "davinci", "curie", "text-", "omni-moderation",
        "guard", "reward", "classifier"
    )
    return blocked.any { lower.contains(it) }
}

fun ProviderConfig.hasUsableChat(): Boolean =
    !chatModel.isNullOrBlank() && transcriptionEnabled != false
