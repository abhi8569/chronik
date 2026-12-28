package app.earmark.earmark_app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderClassificationTest {
    @Test
    fun openAi_models_are_split_into_chat_and_transcription() {
        val result = classifyModels(
            protocol = ProviderProtocol.OPENAI,
            rawIds = listOf(
                "gpt-4.1",
                "gpt-4o-mini-tts",
                "text-embedding-3-large",
                "whisper-1",
                "gpt-4o-transcribe",
                "gpt-4o-transcribe-diarize",
                "gpt-4o-mini-transcribe",
                "dall-e-3"
            ),
            transcriptionEnabled = true
        )

        assertTrue(result.any { it.id == "gpt-4.1" && it.chat })
        assertTrue(result.any { it.id == "whisper-1" && it.transcription && !it.chat })
        assertTrue(result.any { it.id == "gpt-4o-transcribe-diarize" && it.diarization })
        assertTrue(result.any { it.id == "gpt-4o-mini-transcribe" && it.transcription })
        assertFalse(result.any { it.id.contains("embed") })
        assertFalse(result.any { it.id.contains("tts") })
        assertFalse(result.any { it.id.contains("dall-e") })
    }

    @Test
    fun transcriptionDisabled_hidesSttModels() {
        val result = classifyModels(
            protocol = ProviderProtocol.OPENAI,
            rawIds = listOf("openai/gpt-4.1", "openai/whisper-1"),
            transcriptionEnabled = false
        )

        assertTrue(result.any { it.id == "openai/gpt-4.1" && it.chat })
        assertFalse(result.any { it.id.contains("whisper") })
        assertFalse(result.any { it.transcription })
    }

    @Test
    fun gemini_models_are_multimodal_and_embeddings_hidden() {
        val result = classifyModels(
            protocol = ProviderProtocol.GEMINI,
            rawIds = listOf("gemini-2.5-flash", "text-embedding-004", "gemini-2.5-pro"),
            transcriptionEnabled = true
        )

        assertTrue(result.any { it.id == "gemini-2.5-flash" && it.chat && it.transcription && it.diarization })
        assertFalse(result.any { it.id.contains("embedding") })
    }

    @Test
    fun anthropic_models_are_chatOnly() {
        val result = classifyModels(
            protocol = ProviderProtocol.ANTHROPIC,
            rawIds = listOf("claude-sonnet-4-5", "claude-haiku-4-5"),
            transcriptionEnabled = false
        )

        assertEquals(2, result.size)
        assertTrue(result.all { it.chat && !it.transcription })
    }

    @Test
    fun baseUrlNormalisation_addsVersionWhenMissing() {
        assertEquals(
            "https://api.openai.com/v1",
            normalizeBaseUrl(ProviderProtocol.OPENAI, "api.openai.com")
        )
        assertEquals(
            "https://openrouter.ai/api/v1",
            normalizeBaseUrl(ProviderProtocol.OPENAI, "https://openrouter.ai/api/v1/")
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta",
            normalizeBaseUrl(ProviderProtocol.GEMINI, "generativelanguage.googleapis.com")
        )
    }

    @Test
    fun nextcloud_serverUrl_stripsWebdavPath() {
        assertEquals(
            "https://cloud.example",
            NextcloudRepository.normalizeServerUrl("cloud.example/remote.php/dav/files/me/")
        )
        assertEquals(
            "https://cloud.example",
            NextcloudRepository.normalizeServerUrl("https://cloud.example/index.php/apps/files")
        )
    }

    @Test
    fun ulid_isCrockfordBase32AndCorrectLength() {
        val id = app.earmark.earmark_app.util.Ulid.new()
        assertEquals(26, id.length)
        assertNotNull(id.firstOrNull { it in "0123456789ABCDEFGHJKMNPQRSTVWXYZ" })
        assertTrue(id.all { it in "0123456789ABCDEFGHJKMNPQRSTVWXYZ" })
    }
}
