package app.chronik.chronik_app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderEndpointTest {
    @Test
    fun openAiBaseUrlIsNormalized() {
        assertEquals(
            "https://api.example.com/v1",
            normalizeCustomEndpoint("api.example.com", ProviderProtocol.OPENAI)
        )
        assertEquals(
            "http://127.0.0.1:8788/v1",
            normalizeCustomEndpoint("http://127.0.0.1:8788/v1/", ProviderProtocol.OPENAI)
        )
    }

    @Test
    fun fullEndpointsAreTrimmed() {
        assertEquals(
            "https://api.example.com/v1",
            normalizeCustomEndpoint("https://api.example.com/v1/chat/completions", ProviderProtocol.OPENAI)
        )
        assertEquals(
            "https://api.example.com/v1",
            normalizeCustomEndpoint("https://api.example.com/v1/audio/transcriptions", ProviderProtocol.OPENAI)
        )
        assertEquals(
            "https://api.anthropic.com/v1",
            normalizeCustomEndpoint("https://api.anthropic.com/v1/messages", ProviderProtocol.ANTHROPIC)
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta",
            normalizeCustomEndpoint(
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
                ProviderProtocol.GEMINI
            )
        )
    }

    @Test
    fun providerNameUsesHost() {
        assertEquals(
            "api.example.com",
            providerNameForEndpoint("https://api.example.com/v1", ProviderProtocol.OPENAI)
        )
        assertEquals(
            "127.0.0.1:8788",
            providerNameForEndpoint("http://127.0.0.1:8788/v1", ProviderProtocol.OPENAI)
        )
    }
}
