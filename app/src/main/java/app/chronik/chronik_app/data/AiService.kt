package app.chronik.chronik_app.data

import android.content.Context
import android.util.Base64
import app.chronik.chronik_app.util.PhotoUtil
import app.chronik.chronik_app.util.Ulid
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

class ApiException(message: String, val statusCode: Int? = null) : Exception(message)

data class ModelDiscovery(
    val models: List<ModelInfo>,
    val hiddenCount: Int,
    val rawCount: Int,
    val note: String? = null
)

data class TranscriptResult(
    val segments: List<TranscriptSegment>,
    val speakers: Map<String, String>,
    val speakerCount: Int,
    val usedDiarization: Boolean,
    val model: String
)

data class SummaryResult(
    val markdown: String,
    val gist: String,
    val tasks: List<TaskItem>,
    val model: String,
    val providerName: String,
    val recipeId: String,
    val recipeName: String,
    val generatedAt: Long = System.currentTimeMillis()
)

data class PhotoInput(
    val attachment: PhotoAttachment,
    val file: File
)

data class VisionImage(
    val attachment: PhotoAttachment,
    val base64: String,
    val mimeType: String = "image/jpeg"
)

class AiService(
    context: Context,
    private val providers: ProviderRepository,
    private val secrets: SecretStore,
    private val client: OkHttpClient = defaultClient()
) {
    private val gson = Gson()
    private val audioConverter = AudioConverter(context.applicationContext)
    private val audioSplitter = AudioSplitter(context.applicationContext)
    private val transcriptionClient: OkHttpClient by lazy {
        client.newBuilder()
            .writeTimeout(10, TimeUnit.MINUTES)
            .readTimeout(45, TimeUnit.MINUTES)
            .callTimeout(60, TimeUnit.MINUTES)
            .build()
    }

    fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.MINUTES)
        .callTimeout(15, TimeUnit.MINUTES)
        .build()

    suspend fun fetchModels(
        provider: ProviderConfig,
        apiKeyOverride: String? = null
    ): ModelDiscovery = withContext(Dispatchers.IO) {
        val key = apiKeyOverride?.takeIf { it.isNotBlank() } ?: keyOrThrow(provider)
        val base = normalizeBaseUrl(provider.protocol, provider.baseUrl)
        if (base.isBlank()) throw ApiException("Add the provider's base URL first.")
        val isOpenRouter = base.contains("openrouter.ai", ignoreCase = true)

        val url = when (provider.protocol) {
            ProviderProtocol.GEMINI -> "$base/models?pageSize=1000"
            ProviderProtocol.ANTHROPIC -> "$base/models?limit=1000"
            ProviderProtocol.OPENAI -> "$base/models"
        }
        val request = Request.Builder()
            .url(url)
            .applyAuth(provider, key)
            .get()
            .build()
        val body = execute(request, provider)
        val rawIds = parseModelIds(provider.protocol, body)
        val extraTranscriptionIds = if (
            provider.protocol == ProviderProtocol.OPENAI &&
            provider.transcriptionEnabled &&
            isOpenRouter
        ) {
            val sttRequest = Request.Builder()
                .url("$base/models?output_modalities=transcription")
                .applyAuth(provider, key)
                .get()
                .build()
            parseModelIds(ProviderProtocol.OPENAI, execute(sttRequest, provider))
        } else {
            emptyList()
        }
        val allRawIds = (rawIds + extraTranscriptionIds).distinct()
        val customRole = provider.role.takeIf { !isOpenRouter && it in setOf("chat", "transcription") }
        val classified = when {
            customRole == "transcription" -> rawIds.map { id ->
                ModelInfo(
                    id = id,
                    transcription = true,
                    diarization = id.contains("diarize", ignoreCase = true),
                    note = "Transcription (custom endpoint)"
                )
            }
            customRole == "chat" -> rawIds.map { id ->
                ModelInfo(id = id, chat = true, note = "Chat & vision (custom endpoint)")
            }
            extraTranscriptionIds.isNotEmpty() -> {
                val sttIds = extraTranscriptionIds.toSet()
                val chatAndOther = classifyModels(
                    provider.protocol,
                    rawIds.filterNot { it in sttIds },
                    provider.transcriptionEnabled
                ).filterNot { it.id in sttIds }
                val sttModels = extraTranscriptionIds.map { id ->
                    ModelInfo(
                        id = id,
                        transcription = true,
                        diarization = id.contains("diarize", ignoreCase = true),
                        note = "Transcription"
                    )
                }
                (chatAndOther + sttModels).sortedWith(
                    compareByDescending<ModelInfo> { it.chat }
                        .thenByDescending { it.diarization }
                        .thenByDescending { it.transcription }
                        .thenBy { it.id.lowercase() }
                )
            }
            else -> classifyModels(provider.protocol, rawIds, provider.transcriptionEnabled)
        }
        ModelDiscovery(
            models = classified,
            hiddenCount = (allRawIds.size - classified.size).coerceAtLeast(0),
            rawCount = allRawIds.size,
            note = when {
                customRole == "chat" ->
                    "All ${rawIds.size} models returned by the custom endpoint are selectable for chat, summaries and vision."
                customRole == "transcription" ->
                    "All ${rawIds.size} models returned by the custom endpoint are selectable for transcription."
                provider.protocol == ProviderProtocol.OPENAI -> if (provider.transcriptionEnabled) {
                    if (isOpenRouter) {
                        "Chat models come from /models; speech-to-text models come from OpenRouter's output_modalities=transcription catalogue. Embedding, image, TTS and moderation models are hidden."
                    } else {
                        "Chat and file-transcription models are selectable. Embedding, image, TTS and moderation models are hidden."
                    }
                } else {
                    "Transcription is disabled for this provider. Turn it on to discover speech-to-text models."
                }
                provider.protocol == ProviderProtocol.ANTHROPIC ->
                    "Anthropic models are chat-only here. Add a transcription-capable provider for speech-to-text."
                provider.protocol == ProviderProtocol.GEMINI ->
                    "Gemini models accept text and audio in the same endpoint; they can be used for both chat and transcription."
                else -> ""
            }
        )
    }

    suspend fun testConnection(
        provider: ProviderConfig,
        apiKeyOverride: String? = null
    ): ModelDiscovery = fetchModels(provider, apiKeyOverride)

    suspend fun transcribe(
        provider: ProviderConfig,
        audioFile: File,
        durationMs: Long,
        identifySpeakers: Boolean,
        speakerChatProvider: ProviderConfig? = null
    ): TranscriptResult = withContext(Dispatchers.IO) {
        if (!audioFile.exists() || audioFile.length() < 32L) {
            throw ApiException("The recording audio file is missing or empty.")
        }
        val model = provider.transcriptionModel?.takeIf { it.isNotBlank() }
            ?: throw ApiException(
                "No transcription model is selected. Pick one in Settings → Transcription."
            )
        val chunkMs = when {
            provider.protocol == ProviderProtocol.GEMINI -> 10 * 60 * 1000L
            provider.protocol == ProviderProtocol.OPENAI &&
                normalizeBaseUrl(provider.protocol, provider.baseUrl).contains("openrouter.ai", ignoreCase = true) ->
                5 * 60 * 1000L
            provider.protocol == ProviderProtocol.OPENAI -> 15 * 60 * 1000L
            else -> 0L
        }
        if (chunkMs > 0L && durationMs > chunkMs) {
            return@withContext transcribeChunked(
                provider, model, audioFile, durationMs, identifySpeakers, chunkMs, speakerChatProvider
            )
        }
        try {
            transcribeWith(provider, model, audioFile, durationMs, identifySpeakers, speakerChatProvider)
        } catch (error: ApiException) {
            val extension = audioFile.extension.lowercase(java.util.Locale.US)
            if (extension in setOf("ogg", "opus") && error.statusCode in listOf(400, 415, 422)) {
                val converted = runCatching { audioConverter.toM4a(audioFile) }.getOrNull()
                if (converted != null && converted.length() > 32L) {
                    transcribeWith(provider, model, converted, durationMs, identifySpeakers, speakerChatProvider)
                } else {
                    throw error
                }
            } else {
                throw error
            }
        }
    }

    private suspend fun transcribeChunked(
        provider: ProviderConfig,
        model: String,
        audioFile: File,
        durationMs: Long,
        identifySpeakers: Boolean,
        chunkMs: Long,
        speakerChatProvider: ProviderConfig?
    ): TranscriptResult {
        val source = if (audioFile.extension.lowercase(Locale.US) in setOf("ogg", "opus")) {
            audioConverter.toM4a(audioFile)
        } else audioFile
        val chunks = audioSplitter.split(source, durationMs, chunkMs)
        try {
            val mergedSegments = mutableListOf<TranscriptSegment>()
            val mergedSpeakers = linkedMapOf<String, String>()
            var usedDiarization = false
            chunks.forEach { chunk ->
                val part = transcribeWith(
                    provider = provider,
                    model = model,
                    audioFile = chunk.file,
                    durationMs = chunk.durationMs,
                    identifySpeakers = identifySpeakers,
                    speakerChatProvider = speakerChatProvider
                )
                mergedSegments += part.segments.map { segment ->
                    segment.copy(
                        startMs = (segment.startMs + chunk.offsetMs).coerceAtLeast(0L),
                        endMs = (segment.endMs + chunk.offsetMs).coerceAtLeast(0L)
                    )
                }
                part.speakers.forEach { (label, name) -> mergedSpeakers.putIfAbsent(label, name) }
                usedDiarization = usedDiarization || part.usedDiarization
            }
            if (mergedSegments.isEmpty()) {
                throw ApiException("The transcription provider returned no speech for this recording.")
            }
            val speakerCount = mergedSegments.mapNotNull { it.speaker?.takeIf(String::isNotBlank) }.distinct().size
            return TranscriptResult(
                segments = mergedSegments,
                speakers = mergedSpeakers,
                speakerCount = speakerCount,
                usedDiarization = usedDiarization,
                model = model
            )
        } finally {
            audioSplitter.cleanup(chunks)
        }
    }

    private suspend fun transcribeWith(
        provider: ProviderConfig,
        model: String,
        audioFile: File,
        durationMs: Long,
        identifySpeakers: Boolean,
        speakerChatProvider: ProviderConfig?
    ): TranscriptResult = when (provider.protocol) {
        ProviderProtocol.ANTHROPIC -> throw ApiException(
            "Anthropic does not provide speech-to-text. Add an OpenAI-compatible or Gemini provider."
        )
        ProviderProtocol.OPENAI -> transcribeOpenAi(
            provider = provider,
            model = model,
            audioFile = audioFile,
            durationMs = durationMs,
            identifySpeakers = identifySpeakers,
            speakerChatProvider = speakerChatProvider
        )
        ProviderProtocol.GEMINI -> transcribeGemini(
            provider = provider,
            model = model,
            audioFile = audioFile,
            durationMs = durationMs
        )
    }

    private fun transcribeOpenAi(
        provider: ProviderConfig,
        model: String,
        audioFile: File,
        durationMs: Long,
        identifySpeakers: Boolean,
        speakerChatProvider: ProviderConfig?
    ): TranscriptResult {
        val key = keyOrThrow(provider)
        val base = normalizeBaseUrl(provider.protocol, provider.baseUrl)
        val lowerModel = model.lowercase()
        val openRouter = base.contains("openrouter.ai", ignoreCase = true)
        val diarizing = !openRouter && lowerModel.contains("diarize")
        val attempts = when {
            // OpenRouter routes to several STT providers; verbose_json is the richest
            // response and supports timestamps plus optional speaker labels. Fall back
            // one feature at a time when a routed provider rejects a request.
            openRouter -> buildList {
                if (identifySpeakers) add(Attempt("verbose_json", diarize = true, timestamps = true))
                add(Attempt("verbose_json", timestamps = true))
                add(Attempt("verbose_json"))
                add(Attempt("json"))
            }
            else -> buildList {
                if (diarizing) add(Attempt("diarized_json"))
                add(Attempt("verbose_json"))
                add(Attempt("json"))
            }.distinct()
        }

        var lastError: ApiException? = null
        var json: JsonObject? = null
        var usedFormat: String? = null
        for (attempt in attempts) {
            try {
                json = requestTranscription(
                    url = "$base/audio/transcriptions",
                    key = key,
                    model = model,
                    audioFile = audioFile,
                    format = attempt.format,
                    diarizing = diarizing && attempt.format == "diarized_json",
                    diarize = attempt.diarize,
                    timestamps = attempt.timestamps
                )
                usedFormat = attempt.format
                break
            } catch (error: ApiException) {
                lastError = error
                if (error.statusCode !in listOf(400, 404, 415, 422)) throw error
            }
        }
        val body = json ?: throw lastError ?: ApiException("Transcription failed.")
        val rawSegments = parseSegments(body, durationMs)
        val hasSpeakers = rawSegments.any { !it.speaker.isNullOrBlank() }
        var segments = rawSegments
        var usedDiarization = hasSpeakers

        if (identifySpeakers && !hasSpeakers) {
            val chatProvider = speakerChatProvider?.takeIf { !it.chatModel.isNullOrBlank() }
                ?: provider.takeIf { !it.chatModel.isNullOrBlank() }
            if (chatProvider != null) {
                segments = labelSpeakersWithChat(chatProvider, segments)
            }
        }

        val cleaned = cleanTranscriptSegments(segments)
        val normalized = normalizeSpeakerLabels(cleaned)
        if (normalized.first.any { !it.speaker.isNullOrBlank() }) usedDiarization = true

        return TranscriptResult(
            segments = normalized.first,
            speakers = normalized.second,
            speakerCount = normalized.first.mapNotNull { it.speaker }.distinct().size,
            usedDiarization = usedDiarization || usedFormat == "diarized_json",
            model = model
        )
    }

    private fun requestTranscription(
        url: String,
        key: String,
        model: String,
        audioFile: File,
        format: String,
        diarizing: Boolean,
        diarize: Boolean = false,
        timestamps: Boolean = false
    ): JsonObject {
        val mime = when (audioFile.extension.lowercase(Locale.US)) {
            "ogg", "opus" -> "audio/ogg"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            else -> "audio/mp4"
        }
        val builder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("model", model)
            .addFormDataPart("response_format", format)
            .addFormDataPart(
                "file",
                audioFile.name,
                audioFile.asRequestBody(mime.toMediaType())
            )
        if (diarizing) {
            builder.addFormDataPart("chunking_strategy", "auto")
        }
        if (diarize) {
            if (model.contains("elevenlabs", ignoreCase = true)) {
                // ElevenLabs requires diarization through its provider option rather
                // than the top-level OpenRouter diarize flag.
                builder.addFormDataPart(
                    "provider",
                    "{\"options\":{\"elevenlabs\":{\"diarize\":true}}}"
                )
            } else {
                builder.addFormDataPart("diarize", "true")
            }
        }
        if (timestamps) {
            builder.addFormDataPart(
                "timestamp_granularities[]",
                if (model.contains("elevenlabs", ignoreCase = true)) "word" else "segment"
            )
        }
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $key")
            .post(builder.build())
            .build()
        val raw = execute(request, null, transcriptionClient)
        return JsonParser.parseString(raw).asJsonObject
    }

    private fun transcribeGemini(
        provider: ProviderConfig,
        model: String,
        audioFile: File,
        durationMs: Long
    ): TranscriptResult {
        if (audioFile.length() > 18L * 1024 * 1024) {
            throw ApiException(
                "This recording is too large for inline Gemini transcription. Use an OpenAI-compatible transcription provider or a shorter file."
            )
        }
        val bytes = audioFile.readBytes()
        val mime = when (audioFile.extension.lowercase(Locale.US)) {
            "ogg", "opus" -> "audio/ogg"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            else -> "audio/mp4"
        }
        val instruction = """
Transcribe this audio exactly. Return ONLY a JSON object with this shape:
{"segments":[{"start":0.0,"end":2.4,"speaker":"S1","text":"..."}],"speaker_count":2}
Rules:
- start and end are seconds from the start of the audio.
- Split on speaker turns, not every sentence.
- Use S1, S2, ... in order of first appearance. Use only S1 when one person speaks.
- Preserve the original language; do not translate, summarize or clean up meaning.
- Do not wrap the JSON in Markdown.
""".trimIndent()
        val body = geminiGenerate(
            provider = provider,
            model = model,
            parts = listOf(
                JsonObject().apply {
                    add("inlineData", JsonObject().apply {
                        addProperty("mimeType", mime)
                        addProperty("data", Base64.encodeToString(bytes, Base64.NO_WRAP))
                    })
                },
                JsonObject().apply { addProperty("text", instruction) }
            ),
            temperature = 0.0
        )
        val parsed = extractJsonObject(body)
        val segments = if (parsed != null) {
            val array = parsed.getAsJsonArray("segments")
            array?.mapNotNull { element ->
                val obj = element.asJsonObject
                val text = obj.string("text").orEmpty().trim()
                if (text.isBlank()) return@mapNotNull null
                TranscriptSegment(
                    startMs = obj.double("start")?.let(::secondsToMs) ?: 0L,
                    endMs = obj.double("end")?.let(::secondsToMs) ?: 0L,
                    text = text,
                    speaker = obj.string("speaker")?.takeIf { it.isNotBlank() }
                )
            }.orEmpty()
        } else {
            segmentsFromText(body, durationMs)
        }
        val normalized = normalizeSpeakerLabels(
            cleanTranscriptSegments(segments.ifEmpty { segmentsFromText(body, durationMs) })
        )
        return TranscriptResult(
            segments = normalized.first,
            speakers = normalized.second,
            speakerCount = normalized.first.mapNotNull { it.speaker }.distinct().size,
            usedDiarization = normalized.first.any { !it.speaker.isNullOrBlank() },
            model = model
        )
    }

    private fun labelSpeakersWithChat(
        provider: ProviderConfig,
        segments: List<TranscriptSegment>
    ): List<TranscriptSegment> {
        if (segments.isEmpty()) return segments
        val model = provider.chatModel ?: return segments
        val lines = segments.mapIndexed { index, segment ->
            "$index [${app.chronik.chronik_app.util.TimeFormat.timestamp(segment.startMs)}] ${segment.text.replace("\n", " ")}"
        }.joinToString("\n")
        val system = """
You label who is speaking in a recording transcript. You do not rewrite, translate or summarize.
Return ONLY valid JSON in this exact shape:
{"segments":[{"index":0,"speaker":"S1"}]}
Use S1, S2, ... in order of first appearance. Use only the speakers you can actually distinguish.
A monologue or one voice must use S1 for every segment; never invent a second speaker from pauses,
questions, or punctuation. Do not assume there are two people. Group adjacent lines by the same speaker.
Never invent text.
""".trimIndent()
        val user = "Label this transcript:\n\n$lines"
        return try {
            val raw = chat(provider, model, system, user, temperature = 0.0)
            val json = extractJsonObject(raw) ?: return segments
            val array = json.getAsJsonArray("segments") ?: return segments
            val labels = mutableMapOf<Int, String>()
            array.forEach { element ->
                val obj = element.asJsonObject
                val index = obj.int("index")
                val speaker = obj.string("speaker")?.trim()?.takeIf { it.isNotBlank() }
                if (index != null && speaker != null) labels[index] = speaker
            }
            segments.mapIndexed { index, segment ->
                segment.copy(speaker = labels[index] ?: segment.speaker)
            }
        } catch (_: Exception) {
            segments
        }
    }

    suspend fun summarize(
        provider: ProviderConfig,
        recipe: Recipe,
        recording: Recording,
        photos: List<PhotoInput> = emptyList()
    ): SummaryResult = withContext(Dispatchers.IO) {
        if (recording.transcript.isEmpty()) {
            throw ApiException("Transcribe the recording before generating notes.")
        }
        val model = provider.chatModel?.takeIf { it.isNotBlank() }
            ?: throw ApiException("No chat model is selected. Pick one in Settings → AI providers.")
        val images = encodeVisionImages(photos)
        val photoMarkers = images.map { it.attachment }
        val transcriptChars = recording.transcript.sumOf { it.text.length }
        val markdown = if (photoMarkers.size > 12 || transcriptChars > 40_000) {
            summarizeInWindows(provider, model, recipe, recording, images)
        } else {
            val userPrompt = buildSummaryUserPrompt(
                recipe = recipe,
                title = recording.title,
                recordedAt = app.chronik.chronik_app.util.TimeFormat.dateTime(recording.createdAt),
                duration = app.chronik.chronik_app.util.TimeFormat.duration(recording.durationMs),
                transcript = recording.transcript,
                recording = recording,
                photos = photoMarkers
            )
            chatWithPhotos(
                provider = provider,
                model = model,
                system = L0_SYSTEM_RULES.trim(),
                user = userPrompt,
                temperature = 0.2,
                images = images,
                reasoningEffort = "low"
            ).trim()
        }
        if (markdown.isBlank()) throw ApiException("The provider returned an empty summary.")
        SummaryResult(
            markdown = markdown,
            gist = makeGist(markdown),
            tasks = parseTasks(markdown, recording),
            model = model,
            providerName = provider.name,
            recipeId = recipe.id,
            recipeName = recipe.name
        )
    }

    suspend fun ask(
        provider: ProviderConfig,
        recording: Recording,
        question: String,
        photos: List<PhotoInput> = emptyList()
    ): String = withContext(Dispatchers.IO) {
        if (recording.transcript.isEmpty() && recording.summary.isNullOrBlank()) {
            throw ApiException("Transcribe the recording before asking questions.")
        }
        val model = provider.chatModel?.takeIf { it.isNotBlank() }
            ?: throw ApiException("No chat model is selected. Pick one in Settings → AI providers.")
        val images = encodeVisionImages(photos)
        val photoMarkers = images.map { it.attachment }
        val transcriptChars = recording.transcript.sumOf { it.text.length }
        val answer = if (photoMarkers.size > 12 || transcriptChars > 60_000) {
            answerInWindows(provider, model, recording, question, images)
        } else {
            val transcript = transcriptWithPhotoMarkers(recording, photoMarkers).take(120_000)
            val history = recording.chat.takeLast(12).joinToString("\n") { message ->
                "${if (message.isUser) "User" else "Assistant"}: ${message.text.take(1500)}"
            }
            val userPrompt = buildString {
                appendLine("Answer the question using ONLY the recording below. If the answer is not in the recording, say that plainly.")
                appendLine("Cite the timestamp of every factual claim inline exactly like [mm:ss], using the timestamps shown in the transcript.")
                appendLine()
                appendLine("Recording: ${recording.title}")
                appendLine("Question: $question")
                if (history.isNotBlank()) {
                    appendLine()
                    appendLine("Earlier conversation:")
                    appendLine(history)
                }
                if (!recording.summary.isNullOrBlank()) {
                    appendLine()
                    appendLine("Current notes (for reference; transcript wins on details):")
                    appendLine(recording.summary.take(8_000))
                }
                if (photoMarkers.isNotEmpty()) {
                    appendLine()
                    appendLine("Photos (attached in order; transcript marks them as [PHOTO N]):")
                    appendLine(photoLegend(photoMarkers))
                    appendLine("Use the photos as visual evidence. Cite the timestamp of the photo when referring to it.")
                }
                appendLine()
                appendLine("Transcript:")
                appendLine(transcript.ifBlank { "(No transcript available.)" })
            }
            chatWithPhotos(
                provider = provider,
                model = model,
                system = "You are Chronik, a careful assistant for one recording. Answer concisely, stay grounded in the supplied transcript and photos, and never invent timestamps or facts.",
                user = userPrompt,
                temperature = 0.2,
                images = images
            ).trim()
        }
        if (answer.isBlank()) throw ApiException("The provider returned an empty answer.")
        answer
    }

    private fun encodeVisionImages(photos: List<PhotoInput>): List<VisionImage> =
        photos.sortedBy { it.attachment.offsetMs }.mapNotNull { input ->
            if (!input.file.exists()) return@mapNotNull null
            val bytes = PhotoUtil.normalizedJpeg(input.file) ?: return@mapNotNull null
            VisionImage(
                attachment = input.attachment,
                base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            )
        }

    private data class Attempt(
        val format: String,
        val diarize: Boolean = false,
        val timestamps: Boolean = false
    )

    private data class Word(
        val startMs: Long,
        val endMs: Long,
        val speaker: String
    )

    private data class ContextWindow(
        val segments: List<TranscriptSegment>,
        val photos: List<PhotoAttachment>
    ) {
        val startMs: Long
            get() = segments.minOfOrNull { it.startMs }
                ?: photos.minOfOrNull { it.offsetMs }
                ?: 0L
        val endMs: Long
            get() = segments.maxOfOrNull { it.endMs }
                ?: photos.maxOfOrNull { it.offsetMs }
                ?: 0L
    }

    private fun splitWindows(
        segments: List<TranscriptSegment>,
        photos: List<PhotoAttachment>
    ): List<ContextWindow> {
        val chars = segments.sumOf { it.text.length + 40 }
        if (segments.size <= 1 && photos.size <= 12) {
            return listOf(ContextWindow(segments, photos))
        }
        if (chars <= 18_000 && photos.size <= 8) {
            return listOf(ContextWindow(segments, photos))
        }
        if (segments.size <= 1) {
            return if (photos.size > 8) {
                photos.chunked(8).map { ContextWindow(segments, it) }
            } else {
                listOf(ContextWindow(segments, photos))
            }
        }
        val mid = segments.size / 2
        val cut = segments[mid].startMs
        var leftSegments = segments.filter { it.startMs < cut }
        var rightSegments = segments.filter { it.startMs >= cut }
        if (leftSegments.isEmpty() || rightSegments.isEmpty()) {
            leftSegments = segments.take(mid)
            rightSegments = segments.drop(mid)
            val fallbackCut = rightSegments.first().startMs
            return splitWindows(leftSegments, photos.filter { it.offsetMs < fallbackCut }) +
                splitWindows(rightSegments, photos.filter { it.offsetMs >= fallbackCut })
        }
        val leftPhotos = photos.filter { it.offsetMs < cut }
        val rightPhotos = photos.filter { it.offsetMs >= cut }
        return splitWindows(leftSegments, leftPhotos) +
            splitWindows(rightSegments, rightPhotos)
    }

    private fun chatWithPhotos(
        provider: ProviderConfig,
        model: String,
        system: String,
        user: String,
        temperature: Double,
        images: List<VisionImage>,
        reasoningEffort: String? = null
    ): String {
        if (images.isEmpty()) {
            return chat(provider, model, system, user, temperature, reasoningEffort = reasoningEffort)
        }
        return try {
            chat(
                provider,
                model,
                system,
                user,
                temperature,
                images,
                reasoningEffort = reasoningEffort
            )
        } catch (e: ApiException) {
            val detail = e.message.orEmpty().lowercase()
            val looksLikeVisionProblem = listOf("image", "vision", "multimodal", "modality", "content type")
                .any { detail.contains(it) }
            if (e.statusCode in listOf(400, 404, 415, 422) && looksLikeVisionProblem) {
                throw ApiException(
                    "The selected chat model could not read the photos. Pick a vision-capable chat model in Settings → AI providers.",
                    e.statusCode
                )
            }
            throw e
        }
    }

    private suspend fun summarizeInWindows(
        provider: ProviderConfig,
        model: String,
        recipe: Recipe,
        recording: Recording,
        images: List<VisionImage>
    ): String {
        val photos = images.map { it.attachment }
        val imageById = images.associateBy { it.attachment.id }
        val windows = splitWindows(recording.transcript, photos)
        if (windows.size <= 1) {
            val prompt = buildSummaryUserPrompt(
                recipe = recipe,
                title = recording.title,
                recordedAt = app.chronik.chronik_app.util.TimeFormat.dateTime(recording.createdAt),
                duration = app.chronik.chronik_app.util.TimeFormat.duration(recording.durationMs),
                transcript = recording.transcript,
                recording = recording,
                photos = photos
            )
            return chatWithPhotos(
                provider, model, L0_SYSTEM_RULES.trim(), prompt, 0.2, images, reasoningEffort = "low"
            ).trim()
        }
        val gate = Semaphore(3)
        val partNotes = coroutineScope {
            windows.mapIndexed { index, window ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        val windowRecording = recording.copy(
                            transcript = window.segments,
                            photos = window.photos
                        )
                        val windowImages = window.photos.mapNotNull { imageById[it.id] }
                        val prompt = buildString {
                            append(
                                buildSummaryUserPrompt(
                                    recipe = recipe,
                                    title = recording.title,
                                    recordedAt = app.chronik.chronik_app.util.TimeFormat.dateTime(recording.createdAt),
                                    duration = app.chronik.chronik_app.util.TimeFormat.duration(
                                        (window.endMs - window.startMs).coerceAtLeast(0L)
                                    ),
                                    transcript = window.segments,
                                    recording = windowRecording,
                                    photos = window.photos
                                )
                            )
                            appendLine()
                            appendLine()
                            appendLine(
                                "PART ${index + 1} OF ${windows.size}: This is one time window of a longer recording. " +
                                    "Write detailed notes for THIS PART ONLY, following the recipe as applicable. " +
                                    "Preserve timestamps. Do not write a global summary yet."
                            )
                        }
                        val text = chatWithPhotos(
                            provider = provider,
                            model = model,
                            system = L0_SYSTEM_RULES.trim(),
                            user = prompt,
                            temperature = 0.2,
                            images = windowImages,
                            reasoningEffort = "low"
                        ).trim()
                        "PART ${index + 1} OF ${windows.size} " +
                            "(${app.chronik.chronik_app.util.TimeFormat.timestamp(window.startMs)}–" +
                            "${app.chronik.chronik_app.util.TimeFormat.timestamp(window.endMs)}):\n$text"
                    }
                }
            }.awaitAll()
        }
        val mergePrompt = buildString {
            appendLine("Merge the part notes below into ONE final output that follows the recipe.")
            appendLine("Preserve all timestamps, combine duplicate points, and synthesize across parts. Do not mention that the recording was processed in parts.")
            appendLine()
            appendLine("RECIPE")
            appendLine(recipe.prompt.trim())
            appendLine()
            appendLine("PART NOTES")
            appendLine(partNotes.joinToString("\n\n"))
        }
        return chat(
            provider = provider,
            model = model,
            system = L0_SYSTEM_RULES.trim(),
            user = mergePrompt,
            temperature = 0.2,
            reasoningEffort = "low"
        ).trim()
    }

    private suspend fun answerInWindows(
        provider: ProviderConfig,
        model: String,
        recording: Recording,
        question: String,
        images: List<VisionImage>
    ): String {
        val photos = images.map { it.attachment }
        val imageById = images.associateBy { it.attachment.id }
        val windows = splitWindows(recording.transcript, photos)
        if (windows.size <= 1) {
            val transcript = transcriptWithPhotoMarkers(recording, photos).take(120_000)
            return chatWithPhotos(
                provider = provider,
                model = model,
                system = "You are Chronik, a careful assistant for one recording.",
                user = "Question: $question\n\nTranscript:\n$transcript",
                temperature = 0.2,
                images = images
            ).trim()
        }
        val gate = Semaphore(3)
        val evidence = coroutineScope {
            windows.mapIndexed { index, window ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        val windowRecording = recording.copy(
                            transcript = window.segments,
                            photos = window.photos
                        )
                        val windowImages = window.photos.mapNotNull { imageById[it.id] }
                        val prompt = buildString {
                            appendLine("You are gathering evidence from PART ${index + 1} OF ${windows.size} of a longer recording.")
                            appendLine("Question: $question")
                            appendLine("Extract only facts from this part that help answer the question. Cite timestamps exactly like [mm:ss]. If nothing is relevant, say: Nothing relevant in this part.")
                            if (window.photos.isNotEmpty()) {
                                appendLine()
                                appendLine("Photos (attached in order; transcript marks them as [PHOTO N]):")
                                appendLine(photoLegend(window.photos))
                            }
                            appendLine()
                            appendLine("Transcript (this part):")
                            appendLine(
                                transcriptWithPhotoMarkers(windowRecording, window.photos)
                                    .ifBlank { "(No speech in this part.)" }
                            )
                        }
                        val text = chatWithPhotos(
                            provider = provider,
                            model = model,
                            system = "You are Chronik, a careful evidence gatherer. Stay grounded in this part of the recording and never invent timestamps or facts.",
                            user = prompt,
                            temperature = 0.1,
                            images = windowImages
                        ).trim()
                        "PART ${index + 1} (${
                            app.chronik.chronik_app.util.TimeFormat.timestamp(window.startMs)
                        }–${app.chronik.chronik_app.util.TimeFormat.timestamp(window.endMs)}):\n$text"
                    }
                }
            }.awaitAll()
        }
        val history = recording.chat.takeLast(12).joinToString("\n") { message ->
            "${if (message.isUser) "User" else "Assistant"}: ${message.text.take(1500)}"
        }
        val finalPrompt = buildString {
            appendLine("Answer the question using ONLY the evidence from all parts below. If the evidence does not contain the answer, say that plainly.")
            appendLine("Cite timestamps inline exactly like [mm:ss]. Synthesize across parts without mentioning that the recording was processed in windows.")
            appendLine()
            appendLine("Question: $question")
            if (history.isNotBlank()) {
                appendLine()
                appendLine("Earlier conversation:")
                appendLine(history)
            }
            if (!recording.summary.isNullOrBlank()) {
                appendLine()
                appendLine("Current notes (for reference):")
                appendLine(recording.summary.take(8_000))
            }
            appendLine()
            appendLine("Evidence from all parts:")
            appendLine(evidence.joinToString("\n\n"))
        }
        return chat(
            provider = provider,
            model = model,
            system = "You are Chronik, a careful assistant for one recording. Answer concisely from the supplied evidence and never invent timestamps or facts.",
            user = finalPrompt,
            temperature = 0.2
        ).trim()
    }

    /** Generate a short, content-based recording title (hard-capped at 10 words). */
    suspend fun generateTitle(provider: ProviderConfig, recording: Recording): String? = withContext(Dispatchers.IO) {
        val model = provider.chatModel?.takeIf { it.isNotBlank() } ?: return@withContext null
        val transcript = recording.transcript.joinToString("\n") { it.text }.take(5000).trim()
        if (transcript.isBlank()) return@withContext null
        val prompt = """
            Write a short title for this recording based on its content.
            Rules: 3 to 8 words, absolute maximum 10 words. No quotes, no trailing punctuation, no emoji,
            no "Recording", no clickbait. Use the main topic and/or the main activity. Plain text only.
            Transcript:
            $transcript
        """.trimIndent()
        val raw = runCatching {
            chat(provider, model, "You create concise, factual recording titles.", prompt, temperature = 0.2)
        }.getOrNull() ?: return@withContext null
        sanitizeTitle(raw)
    }

    /** Recap a day or week from the supplied context (recordings or day recaps). */
    suspend fun summarizeDaybook(
        provider: ProviderConfig,
        scopeLabel: String,
        context: String
    ): String = withContext(Dispatchers.IO) {
        if (context.isBlank()) throw ApiException("There is nothing recorded to recap yet.")
        val model = provider.chatModel?.takeIf { it.isNotBlank() }
            ?: throw ApiException("No chat model is selected. Pick one in Settings → AI providers.")
        val prompt = """
            Create a concise, useful recap of $scopeLabel from the material below.
            Use Markdown with these sections: a 2–3 sentence overview, "What happened", "Decisions", "Open loops", and "Worth revisiting".
            Only include sections that have content. Be factual; do not invent anything.
            Refer to a speaker only by their local label and the recording title/time (for example "Speaker 2 in 14:00 Bank setup").
            Never merge speakers across recordings. Use citations like [14:00 · Recording title] for factual claims.
            Material:
            $context
        """.trimIndent()
        val out = chat(provider, model, L0_SYSTEM_RULES.trim(), prompt, temperature = 0.2, reasoningEffort = "low").trim()
        if (out.isBlank()) throw ApiException("The provider returned an empty recap.")
        out
    }

    /** Answer a question across a day or week using the supplied context. */
    suspend fun askDaybook(
        provider: ProviderConfig,
        scopeLabel: String,
        context: String,
        question: String,
        history: List<ChatMessage>
    ): String = withContext(Dispatchers.IO) {
        if (context.isBlank()) throw ApiException("There is nothing recorded to ask about yet.")
        val model = provider.chatModel?.takeIf { it.isNotBlank() }
            ?: throw ApiException("No chat model is selected. Pick one in Settings → AI providers.")
        val recent = history.takeLast(12).joinToString("\n") { message ->
            "${if (message.isUser) "User" else "Assistant"}: ${message.text.take(1500)}"
        }
        val prompt = buildString {
            appendLine("Answer the question using ONLY the recordings for $scopeLabel below.")
            appendLine("If the answer is not there, say so plainly. Cite factual claims with the recording title and time, like [14:00 · Bank setup].")
            appendLine("Speakers are local to each recording; never assume Speaker 2 in one recording is the same person as Speaker 2 in another.")
            appendLine()
            if (recent.isNotBlank()) appendLine("Recent conversation:\n$recent\n")
            appendLine("Question: $question")
            appendLine()
            appendLine("Recordings:")
            append(context)
        }
        chat(provider, model, L0_SYSTEM_RULES.trim(), prompt, temperature = 0.2, reasoningEffort = "low").trim()
            .ifBlank { throw ApiException("The provider returned an empty answer.") }
    }

    private fun sanitizeTitle(raw: String): String? {
        var clean = raw.lineSequence().firstOrNull()?.trim().orEmpty()
        clean = clean.trim('"', '\'', '`', '*', '#', '-', ':', ' ', '.', ',', ';').trim()
        if (clean.isBlank()) return null
        val words = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        val capped = words.take(10).joinToString(" ")
        return capped.takeIf { it.isNotBlank() }
    }

    private fun chat(
        provider: ProviderConfig,
        model: String,
        system: String,
        user: String,
        temperature: Double,
        images: List<VisionImage> = emptyList(),
        reasoningEffort: String? = null
    ): String {
        return when (provider.protocol) {
            ProviderProtocol.OPENAI -> openAiChat(
                provider, model, system, user, temperature, images, reasoningEffort
            )
            ProviderProtocol.ANTHROPIC -> anthropicChat(provider, model, system, user, temperature, images)
            ProviderProtocol.GEMINI -> geminiChat(provider, model, system, user, temperature, images)
        }
    }

    private fun openAiChat(
        provider: ProviderConfig,
        model: String,
        system: String,
        user: String,
        temperature: Double,
        images: List<VisionImage> = emptyList(),
        reasoningEffort: String? = null
    ): String {
        val key = keyOrThrow(provider)
        val base = normalizeBaseUrl(provider.protocol, provider.baseUrl)
        val messages = JsonArray().apply {
            add(JsonObject().apply {
                addProperty("role", "system")
                addProperty("content", system)
            })
            add(JsonObject().apply {
                addProperty("role", "user")
                if (images.isEmpty()) {
                    addProperty("content", user)
                } else {
                    add("content", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("type", "text")
                            addProperty("text", user)
                        })
                        images.forEach { image ->
                            add(JsonObject().apply {
                                addProperty("type", "image_url")
                                add("image_url", JsonObject().apply {
                                    addProperty("url", "data:${image.mimeType};base64,${image.base64}")
                                })
                            })
                        }
                    })
                }
            })
        }
        fun body(includeTemperature: Boolean, includeReasoning: Boolean = true): JsonObject = JsonObject().apply {
            addProperty("model", model)
            add("messages", messages)
            addProperty("stream", false)
            if (includeTemperature) addProperty("temperature", temperature)
            if (includeReasoning && reasoningEffort != null && base.contains("openrouter.ai", ignoreCase = true)) {
                add("reasoning", JsonObject().apply { addProperty("effort", reasoningEffort) })
            }
        }
        val url = "$base/chat/completions"
        var response = try {
            execute(
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $key")
                    .header("X-Title", "Chronik")
                    .post(gson.toJson(body(true)).toRequestBody(JSON_MEDIA))
                    .build(),
                provider
            )
        } catch (error: ApiException) {
            if (error.statusCode == 400 || error.statusCode == 422) {
                execute(
                    Request.Builder()
                        .url(url)
                        .header("Authorization", "Bearer $key")
                        .header("X-Title", "Chronik")
                        .post(gson.toJson(body(false, includeReasoning = false)).toRequestBody(JSON_MEDIA))
                        .build(),
                    provider
                )
            } else {
                throw error
            }
        }
        val root = JsonParser.parseString(response).asJsonObject
        val choice = root.getAsJsonArray("choices")?.firstOrNull()?.asJsonObject
            ?: throw ApiException("The provider returned no choices.")
        val message = choice.getAsJsonObject("message")
            ?: throw ApiException("The provider returned no message.")
        val content = message.get("content")
        val text = when {
            content == null || content.isJsonNull -> ""
            content.isJsonPrimitive -> content.asString
            content.isJsonArray -> content.asJsonArray.joinToString("") { part ->
                val obj = part.asJsonObject
                obj.string("text") ?: obj.string("content") ?: ""
            }
            else -> content.toString()
        }
        if (text.isBlank()) {
            val refusal = message.string("refusal")
            if (!refusal.isNullOrBlank()) throw ApiException("The model refused: $refusal")
            throw ApiException("The provider returned an empty response.")
        }
        return text
    }

    private fun anthropicChat(
        provider: ProviderConfig,
        model: String,
        system: String,
        user: String,
        temperature: Double,
        images: List<VisionImage> = emptyList()
    ): String {
        val key = keyOrThrow(provider)
        val base = normalizeBaseUrl(provider.protocol, provider.baseUrl)
        fun body(includeTemperature: Boolean): JsonObject = JsonObject().apply {
            addProperty("model", model)
            addProperty("max_tokens", 4096)
            addProperty("system", system)
            if (includeTemperature) addProperty("temperature", temperature)
            add("messages", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("role", "user")
                    if (images.isEmpty()) {
                        addProperty("content", user)
                    } else {
                        add("content", JsonArray().apply {
                            images.forEach { image ->
                                add(JsonObject().apply {
                                    addProperty("type", "image")
                                    add("source", JsonObject().apply {
                                        addProperty("type", "base64")
                                        addProperty("media_type", image.mimeType)
                                        addProperty("data", image.base64)
                                    })
                                })
                            }
                            add(JsonObject().apply {
                                addProperty("type", "text")
                                addProperty("text", user)
                            })
                        })
                    }
                })
            })
        }
        val url = "$base/messages"
        var response = try {
            execute(
                Request.Builder()
                    .url(url)
                    .header("x-api-key", key)
                    .header("anthropic-version", "2023-06-01")
                    .post(gson.toJson(body(true)).toRequestBody(JSON_MEDIA))
                    .build(),
                provider
            )
        } catch (error: ApiException) {
            if (error.statusCode == 400 || error.statusCode == 422) {
                execute(
                    Request.Builder()
                        .url(url)
                        .header("x-api-key", key)
                        .header("anthropic-version", "2023-06-01")
                        .post(gson.toJson(body(false)).toRequestBody(JSON_MEDIA))
                        .build(),
                    provider
                )
            } else {
                throw error
            }
        }
        val root = JsonParser.parseString(response).asJsonObject
        val content = root.getAsJsonArray("content")
            ?: throw ApiException("Anthropic returned no content.")
        val text = content.joinToString("") { part ->
            val obj = part.asJsonObject
            if (obj.string("type") == "text") obj.string("text").orEmpty() else ""
        }
        if (text.isBlank()) throw ApiException("Anthropic returned an empty response.")
        return text
    }

    private fun geminiChat(
        provider: ProviderConfig,
        model: String,
        system: String,
        user: String,
        temperature: Double,
        images: List<VisionImage> = emptyList()
    ): String {
        val parts = buildList {
            images.forEach { image ->
                add(JsonObject().apply {
                    add("inline_data", JsonObject().apply {
                        addProperty("mime_type", image.mimeType)
                        addProperty("data", image.base64)
                    })
                })
            }
            add(JsonObject().apply { addProperty("text", user) })
        }
        val body = geminiGenerate(
            provider = provider,
            model = model,
            parts = parts,
            system = system,
            temperature = temperature
        )
        if (body.isBlank()) throw ApiException("Gemini returned an empty response.")
        return body
    }

    private fun geminiGenerate(
        provider: ProviderConfig,
        model: String,
        parts: List<JsonObject>,
        system: String? = null,
        temperature: Double
    ): String {
        val key = keyOrThrow(provider)
        val base = normalizeBaseUrl(provider.protocol, provider.baseUrl)
        val cleanModel = model.removePrefix("models/")
        fun body(includeTemperature: Boolean): JsonObject = JsonObject().apply {
            if (!system.isNullOrBlank()) {
                add("systemInstruction", JsonObject().apply {
                    add("parts", JsonArray().apply {
                        add(JsonObject().apply { addProperty("text", system) })
                    })
                })
            }
            add("contents", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("role", "user")
                    add("parts", JsonArray().apply { parts.forEach { add(it) } })
                })
            })
            add("generationConfig", JsonObject().apply {
                if (includeTemperature) addProperty("temperature", temperature)
            })
        }
        val url = "$base/models/${encodePathSegment(cleanModel)}:generateContent"
        var response = try {
            execute(
                Request.Builder()
                    .url(url)
                    .header("x-goog-api-key", key)
                    .post(gson.toJson(body(true)).toRequestBody(JSON_MEDIA))
                    .build(),
                provider
            )
        } catch (error: ApiException) {
            if (error.statusCode == 400 || error.statusCode == 422) {
                execute(
                    Request.Builder()
                        .url(url)
                        .header("x-goog-api-key", key)
                        .post(gson.toJson(body(false)).toRequestBody(JSON_MEDIA))
                        .build(),
                    provider
                )
            } else {
                throw error
            }
        }
        val root = JsonParser.parseString(response).asJsonObject
        val candidates = root.getAsJsonArray("candidates")
        val first = candidates?.firstOrNull()?.asJsonObject
            ?: throw ApiException(extractGeminiBlock(root) ?: "Gemini returned no candidates.")
        val finish = first.string("finishReason")
        val content = first.getAsJsonObject("content")
        val text = content?.getAsJsonArray("parts")?.joinToString("") { part ->
            part.asJsonObject.string("text").orEmpty()
        }.orEmpty()
        if (text.isBlank()) {
            if (finish != null && finish != "STOP") {
                throw ApiException("Gemini stopped before answering ($finish).")
            }
            throw ApiException("Gemini returned an empty response.")
        }
        return text
    }

    private fun extractGeminiBlock(root: JsonObject): String? {
        val feedback = root.getAsJsonObject("promptFeedback") ?: return null
        return feedback.string("blockReason")?.let { "Gemini blocked the request: $it" }
    }

    private fun parseModelIds(protocol: ProviderProtocol, body: String): List<String> {
        val root = try {
            JsonParser.parseString(body).asJsonObject
        } catch (_: Exception) {
            throw ApiException("The provider returned a non-JSON model list.")
        }
        val ids = mutableListOf<String>()
        when (protocol) {
            ProviderProtocol.GEMINI -> {
                root.getAsJsonArray("models")?.forEach { element ->
                    val obj = element.asJsonObject
                    val name = obj.string("name")?.removePrefix("models/") ?: return@forEach
                    val methods = obj.getAsJsonArray("supportedGenerationMethods")
                    val supportsGenerate = methods == null || methods.any {
                        it.isJsonPrimitive && it.asString == "generateContent"
                    }
                    if (supportsGenerate) ids += name
                }
            }
            else -> {
                val data = root.getAsJsonArray("data")
                if (data != null) {
                    data.forEach { element ->
                        val obj = element.asJsonObject
                        obj.string("id")?.let(ids::add)
                    }
                } else {
                    root.getAsJsonArray("models")?.forEach { element ->
                        val obj = element.asJsonObject
                        (obj.string("id") ?: obj.string("name")?.removePrefix("models/"))?.let(ids::add)
                    }
                }
            }
        }
        return ids.filter { it.isNotBlank() }.distinct()
    }

    private fun parseSegments(body: JsonObject, fallbackDurationMs: Long): List<TranscriptSegment> {
        val segments = body.getAsJsonArray("segments")
        if (segments != null && segments.size() > 0) {
            val parsed = segments.mapNotNull { element ->
                val obj = element.asJsonObject
                val text = obj.string("text")?.trim().orEmpty()
                if (text.isBlank()) return@mapNotNull null
                val start = obj.double("start")?.let(::secondsToMs)
                    ?: obj.double("start_ms")?.toLong()
                    ?: 0L
                val end = obj.double("end")?.let(::secondsToMs)
                    ?: obj.double("end_ms")?.toLong()
                    ?: start
                val speaker = obj.string("speaker") ?: obj.string("speaker_id")
                TranscriptSegment(
                    startMs = start,
                    endMs = end.coerceAtLeast(start),
                    text = text,
                    speaker = speaker
                )
            }
            if (parsed.isNotEmpty()) {
                return attachWordSpeakers(parsed, body)
            }
        }
        val text = body.string("text")?.trim().orEmpty()
        return segmentsFromText(text, fallbackDurationMs)
    }

    /**
     * Some providers (OpenRouter/Verbose JSON with diarize=true) put speaker labels
     * on the `words` array instead of on each segment. Use the dominant word speaker
     * for each segment when segment-level speakers are missing.
     */
    private fun attachWordSpeakers(
        segments: List<TranscriptSegment>,
        body: JsonObject
    ): List<TranscriptSegment> {
        val words = body.getAsJsonArray("words") ?: return segments
        val spoken = words.mapNotNull { element ->
            runCatching {
                val obj = element.asJsonObject
                val speaker = obj.string("speaker")?.trim()?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val start = obj.double("start")?.let(::secondsToMs)
                    ?: obj.double("start_ms")?.toLong()
                    ?: 0L
                val end = obj.double("end")?.let(::secondsToMs)
                    ?: obj.double("end_ms")?.toLong()
                    ?: start
                Word(start, end.coerceAtLeast(start), speaker)
            }.getOrNull()
        }
        if (spoken.isEmpty()) return segments
        val segmentSpeakers = segments.mapNotNull { it.speaker?.takeIf(String::isNotBlank) }.distinct()
        val wordSpeakers = spoken.map { it.speaker }.distinct()
        // Prefer word-level diarization when segments carry no speakers or collapse a
        // multi-speaker response into one label (common for provider-routed STT).
        if (segmentSpeakers.isNotEmpty() && wordSpeakers.size <= segmentSpeakers.size) return segments
        return segments.map { segment ->
            val overlapping = spoken.filter { word ->
                word.endMs > segment.startMs && word.startMs < segment.endMs.coerceAtLeast(segment.startMs + 1)
            }
            val speaker = overlapping
                .groupingBy { it.speaker }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
            if (speaker != null) segment.copy(speaker = speaker) else segment
        }
    }

    private fun segmentsFromText(text: String, durationMs: Long): List<TranscriptSegment> {
        if (text.isBlank()) return emptyList()
        val pieces = text.split(Regex("(?<=[.!?])\\s+|\\n+"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (pieces.isEmpty()) return emptyList()
        val totalChars = pieces.sumOf { it.length }.coerceAtLeast(1)
        var cursor = 0L
        return pieces.map { piece ->
            val span = (durationMs * (piece.length.toDouble() / totalChars)).toLong()
                .coerceAtLeast(if (durationMs > 0) 500L else 0L)
            val end = (cursor + span).coerceAtMost(durationMs.coerceAtLeast(cursor))
            TranscriptSegment(startMs = cursor, endMs = end, text = piece).also {
                cursor = end
            }
        }
    }

    private fun cleanTranscriptSegments(segments: List<TranscriptSegment>): List<TranscriptSegment> {
        val sorted = segments
            .filter { it.text.isNotBlank() }
            .sortedWith(compareBy({ it.startMs }, { it.endMs }))
        if (sorted.isEmpty()) return sorted
        val merged = mutableListOf<TranscriptSegment>()
        for (segment in sorted) {
            val last = merged.lastOrNull()
            if (last == null) {
                merged += segment
                continue
            }
            val gap = segment.startMs - last.endMs
            val duration = segment.endMs - segment.startMs
            val sameSpeaker = segment.speaker != null && segment.speaker == last.speaker
            val tinyContinuation = duration < 650L && gap < 250L
            if ((sameSpeaker && gap <= 1500L) || tinyContinuation) {
                val text = joinTranscriptText(last.text, segment.text)
                merged[merged.lastIndex] = last.copy(
                    startMs = minOf(last.startMs, segment.startMs),
                    endMs = maxOf(last.endMs, segment.endMs),
                    text = text
                )
            } else if (gap < 0L) {
                // Some diarizers emit overlapping word-level segments. Keep the text but
                // make the timeline monotonic instead of showing overlapping turns.
                merged += segment.copy(startMs = last.endMs)
            } else {
                merged += segment
            }
        }
        return merged
    }

    private fun joinTranscriptText(left: String, right: String): String {
        val a = left.trimEnd()
        val b = right.trimStart()
        if (a.isBlank()) return b
        if (b.isBlank()) return a
        val needsSpace = !a.last().isWhitespace() && !b.first().isWhitespace()
        return if (needsSpace) "$a $b" else "$a$b"
    }

    private fun normalizeSpeakerLabels(
        segments: List<TranscriptSegment>
    ): Pair<List<TranscriptSegment>, Map<String, String>> {
        val mapping = LinkedHashMap<String, String>()
        var next = 1
        val normalized = segments.map { segment ->
            val raw = segment.speaker?.trim()
            if (raw.isNullOrBlank()) {
                segment
            } else {
                val label = mapping.getOrPut(raw) {
                    val existing = raw.takeIf { it.matches(Regex("S\\d+")) }
                    existing ?: "S${next++}"
                }
                segment.copy(speaker = label)
            }
        }
        val defaultNames = mapping.values.associateWith { label ->
            "Speaker ${label.removePrefix("S")}"
        }
        return normalized to defaultNames
    }

    private fun secondsToMs(value: Double): Long = (value * 1000.0).toLong().coerceAtLeast(0)

    private fun makeGist(markdown: String): String {
        val paragraph = markdown.lineSequence()
            .map { it.trim() }
            .firstOrNull { line ->
                line.isNotBlank() && !line.startsWith("#") && !line.startsWith("- [") &&
                    !line.startsWith("|") && !line.startsWith("```")
            }
            .orEmpty()
        return paragraph
            .replace(Regex("[*_`>#]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .let { if (it.length > 170) it.take(167).trimEnd() + "…" else it }
    }

    private fun parseTasks(markdown: String, recording: Recording): List<TaskItem> {
        val taskRegex = Regex("""(?m)^\s*[-*]\s*\[\s*]\s*(.+)$""")
        val timeRegex = Regex("""\[(\d{1,2}):(\d{2})]""")
        return taskRegex.findAll(markdown).mapNotNull { match ->
            val raw = match.groupValues[1].trim()
            if (raw.isBlank()) return@mapNotNull null
            val dueMatch = Regex("""\(due:\s*([^)]+)\)""", RegexOption.IGNORE_CASE).find(raw)
            val due = dueMatch?.groupValues?.get(1)?.trim()?.takeIf {
                it.isNotBlank() && !it.equals("no due date", ignoreCase = true)
            }
            val withoutDue = raw.replace(Regex("""\s*\(due:\s*[^)]+\)""", RegexOption.IGNORE_CASE), "")
            val timeMatch = timeRegex.find(raw)
            val timestamp = timeMatch?.let {
                (it.groupValues[1].toLongOrNull() ?: 0) * 60_000 +
                    (it.groupValues[2].toLongOrNull() ?: 0) * 1000
            }
            val cleaned = withoutDue.replace(timeRegex, "").trim()
            val ownerSeparator = cleaned.indexOf(" — ").takeIf { it > 0 }
                ?: cleaned.indexOf(" - ").takeIf { it > 0 }
            val owner = ownerSeparator?.let { cleaned.substring(0, it).trim() }
                ?.takeIf { it.isNotBlank() && !it.equals("unassigned", ignoreCase = true) }
            val text = if (ownerSeparator != null) cleaned.substring(ownerSeparator + 3).trim()
            else cleaned
            TaskItem(
                id = "${recording.id}_${Ulid.new()}",
                text = text,
                owner = owner,
                due = due,
                recordingId = recording.id,
                recordingTitle = recording.title,
                timestampMs = timestamp
            )
        }.toList()
    }

    private fun Request.Builder.applyAuth(provider: ProviderConfig, key: String): Request.Builder {
        return when (provider.protocol) {
            ProviderProtocol.OPENAI -> header("Authorization", "Bearer $key")
                .header("X-Title", "Chronik")
            ProviderProtocol.ANTHROPIC -> header("x-api-key", key)
                .header("anthropic-version", "2023-06-01")
            ProviderProtocol.GEMINI -> header("x-goog-api-key", key)
        }
    }

    private fun keyOrThrow(provider: ProviderConfig): String {
        val key = secrets.get("provider.${provider.id}")
        if (key.isNullOrBlank()) {
            throw ApiException("Add an API key for ${provider.name} in Settings → AI providers.")
        }
        return key
    }

    private fun execute(
        request: Request,
        provider: ProviderConfig?,
        callClient: OkHttpClient = client
    ): String {
        callClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw ApiException(friendlyError(response.code, body, provider), response.code)
            }
            return body
        }
    }

    private fun friendlyError(code: Int, body: String, provider: ProviderConfig?): String {
        val providerName = provider?.name ?: "the provider"
        val detail = extractErrorMessage(body)
        return when (code) {
            401, 403 -> "Authentication failed for $providerName. Check the API key and model access."
            402 -> "The provider reports a billing or credit problem. $detail"
            404 -> "Endpoint or model not found. Fetch the model list again and pick a model that still exists."
            413 -> "The audio file is too large for $providerName's API."
            429 -> "The provider rate limit was hit. Wait a moment and try again."
            in 500..599 -> "$providerName is temporarily unavailable (HTTP $code)."
            else -> "Request failed (HTTP $code).$detail"
        }.trim()
    }

    private fun extractErrorMessage(body: String): String {
        if (body.isBlank()) return ""
        return try {
            val root = JsonParser.parseString(body).asJsonObject
            val error = root.get("error")
            when {
                error == null || error.isJsonNull -> root.string("message") ?: ""
                error.isJsonPrimitive -> error.asString
                error.isJsonObject -> error.asJsonObject.string("message")
                    ?: error.asJsonObject.string("type")
                    ?: ""
                else -> error.toString()
            }
        } catch (_: Exception) {
            body.take(220).replace(Regex("\\s+"), " ")
        }.let { message ->
            if (message.isBlank()) "" else " $message"
        }
    }

    private fun extractJsonObject(raw: String): JsonObject? {
        return try {
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            JsonParser.parseString(raw.substring(start, end + 1)).asJsonObject
        } catch (_: Exception) {
            null
        }
    }

    private fun JsonObject.string(name: String): String? =
        get(name)?.takeIf { it.isJsonPrimitive }?.asString

    private fun JsonObject.double(name: String): Double? =
        get(name)?.takeIf { it.isJsonPrimitive }?.asDouble

    private fun JsonObject.int(name: String): Int? =
        get(name)?.takeIf { it.isJsonPrimitive }?.asInt

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.MINUTES)
            .callTimeout(15, TimeUnit.MINUTES)
            .build()
    }
}
