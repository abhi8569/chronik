package app.chronik.chronik_app.data

import androidx.compose.runtime.mutableStateOf

data class Recipe(
    val id: String,
    val name: String,
    val tagline: String,
    val description: String,
    val prompt: String,
    val symbol: String
)

const val L0_SYSTEM_RULES = """
You are Chronik, a careful note-taking assistant.
Work only from the supplied recording transcript. Never invent facts, names, numbers, dates, decisions or action items.
Cite evidence with transcript timestamps in square brackets, for example [02:14].
Use speaker labels exactly as they appear in the transcript.
Write clean, compact Markdown. If something is uncertain, say so plainly.
"""

val BuiltInRecipes: List<Recipe> = listOf(
    Recipe(
        id = "meeting",
        name = "Meeting",
        tagline = "Decisions, owners, next steps",
        description = "A crisp working record for team meetings: context, decisions, action items and open questions.",
        symbol = "groups",
        prompt = """
Turn this meeting into notes with exactly these sections:
## Overview
Two or three sentences describing why the group met and the outcome.
## Key points
Short bullets grouped by theme, each with a timestamp citation.
## Decisions
Only decisions actually made. Include who made them if stated.
## Action items
Markdown checkboxes in the form "- [ ] Owner — task (due: date)" using "Unassigned" or "No due date" when absent.
## Open questions
Unresolved items or follow-ups.
"""
    ),
    Recipe(
        id = "study-notes",
        name = "Study notes",
        tagline = "Concepts, examples, review questions",
        description = "Turn a lecture or class into revision material with definitions, examples and a short self-quiz.",
        symbol = "school",
        prompt = """
Turn this recording into study notes with these sections:
## Big picture
A short summary of the topic.
## Key concepts
For each concept: a definition in plain language and a timestamp citation.
## Examples and worked details
Only examples actually discussed.
## Quotes worth keeping
Up to five short quotes with timestamps and speaker labels.
## Review questions
Five questions that can be answered from the recording, with brief answers.
"""
    ),
    Recipe(
        id = "interview",
        name = "Interview",
        tagline = "Themes, quotes, follow-ups",
        description = "Distil a user interview or research conversation into themes, evidence and next questions.",
        symbol = "record_voice_over",
        prompt = """
Turn this interview into research notes with these sections:
## Participant snapshot
Only details the participant actually stated.
## Themes
Group observations into themes, each supported by timestamps.
## Notable quotes
Short direct quotes with timestamp and speaker label.
## Surprises or tensions
Places where the participant contradicted themselves or expectations.
## Follow-up questions
Questions the interviewer should ask next time.
"""
    ),
    Recipe(
        id = "one-on-one",
        name = "One-on-one",
        tagline = "Check-in, growth, commitments",
        description = "A private, people-first recap for a 1:1: what was discussed, what was agreed and what to revisit.",
        symbol = "favorite",
        prompt = """
Turn this one-on-one into a respectful recap with these sections:
## Check-in
What the person shared about their current state, without over-interpreting.
## Progress and blockers
Concrete updates, decisions and obstacles.
## Support and growth
What the person asked for, and any feedback discussed.
## Commitments
Checkboxes in the form "- [ ] Owner — commitment (due: date)" for both participants.
## Revisit next time
Topics explicitly parked for later.
"""
    ),
    Recipe(
        id = "brainstorm",
        name = "Brainstorm",
        tagline = "Ideas, clusters, promising bets",
        description = "Capture a messy idea session without flattening it: clusters, standout ideas and experiments.",
        symbol = "lightbulb",
        prompt = """
Turn this brainstorm into an idea map with these sections:
## The question
What the group was trying to solve or explore.
## Idea clusters
Group the ideas under short theme names, with short bullets and timestamps.
## Standout ideas
The ideas that received the most energy or build on each other. Explain why.
## Assumptions to test
What must be true for the strongest ideas to work.
## Small next experiments
Concrete, low-cost tests, each with an owner when stated.
"""
    ),
    Recipe(
        id = "client-call",
        name = "Client call",
        tagline = "Needs, risks, commitments",
        description = "A clean client-facing recap: what they need, what we promised and what could get in the way.",
        symbol = "handshake",
        prompt = """
Turn this client call into an account-ready recap with these sections:
## Snapshot
Who spoke, the purpose of the call and the outcome.
## Client needs and context
Needs, constraints and priorities stated by the client.
## What we committed to
Checkboxes in the form "- [ ] Owner — commitment (due: date)" with timestamps.
## Risks and concerns
Risks raised by either side, with the exact concern.
## Next touchpoint
Date, owner and agenda if discussed.
"""
    ),
    Recipe(
        id = "journal",
        name = "Journal memo",
        tagline = "Personal voice memo, reflected back",
        description = "A gentle, structured reflection for a solo voice memo: what happened, what matters and what to carry forward.",
        symbol = "edit_note",
        prompt = """
Turn this personal recording into a reflective memo with these sections:
## What happened
A neutral recap of the main things the speaker described.
## What seems to matter
Themes and feelings the speaker emphasised, using their own words where possible.
## Decisions and intentions
Anything the speaker decided or said they want to do.
## Loose threads
Things left unresolved.
Keep the tone warm and grounded. Do not diagnose or advise unless the speaker asked for advice.
"""
    ),
    Recipe(
        id = "action-items",
        name = "Action items",
        tagline = "Only what needs doing",
        description = "Skip the narrative and pull out commitments, owners and deadlines.",
        symbol = "task_alt",
        prompt = """
Extract only action items from this recording. Output:
## Action items
Checkboxes in the form "- [ ] Owner — task (due: date)" using "Unassigned" or "No due date" when absent.
## Waiting on
Anything someone said they are waiting for from someone else.
## Deadlines mentioned
A short list of explicit dates or relative deadlines with timestamps.
Do not add a narrative summary.
"""
    )
)

/** Custom recipes loaded from recipes.json, observed by Compose. */
val customRecipes = mutableStateOf<List<Recipe>>(emptyList())

fun setCustomRecipes(recipes: List<Recipe>) {
    customRecipes.value = recipes
}

val allRecipes: List<Recipe>
    get() = BuiltInRecipes + customRecipes.value

fun recipeById(id: String?): Recipe =
    allRecipes.firstOrNull { it.id == id } ?: BuiltInRecipes.first()

fun isBuiltInRecipe(id: String): Boolean =
    BuiltInRecipes.any { it.id == id }

fun transcriptWithPhotoMarkers(
    recording: Recording,
    photos: List<PhotoAttachment>
): String {
    if (photos.isEmpty()) {
        return recording.transcript.joinToString("\n") { segment ->
            val speaker = recording.speakerDisplay(segment.speaker)
            "[${app.chronik.chronik_app.util.TimeFormat.timestamp(segment.startMs)}] $speaker: ${segment.text}"
        }
    }
    data class Event(val offsetMs: Long, val order: Int, val text: String)
    val events = mutableListOf<Event>()
    recording.transcript.forEach { segment ->
        val speaker = recording.speakerDisplay(segment.speaker)
        events += Event(
            segment.startMs,
            1,
            "[${app.chronik.chronik_app.util.TimeFormat.timestamp(segment.startMs)}] $speaker: ${segment.text}"
        )
    }
    photos.forEachIndexed { index, photo ->
        events += Event(
            photo.offsetMs,
            0,
            "[${app.chronik.chronik_app.util.TimeFormat.timestamp(photo.offsetMs)}] [PHOTO ${index + 1}]"
        )
    }
    return events.sortedWith(compareBy<Event> { it.offsetMs }.thenBy { it.order })
        .joinToString("\n") { it.text }
}

fun photoLegend(photos: List<PhotoAttachment>): String =
    photos.mapIndexed { index, photo ->
        "Photo ${index + 1} — captured at ${app.chronik.chronik_app.util.TimeFormat.timestamp(photo.offsetMs)}"
    }.joinToString("\n")

fun buildSummaryUserPrompt(
    recipe: Recipe,
    title: String,
    recordedAt: String,
    duration: String,
    transcript: List<TranscriptSegment>,
    recording: Recording,
    photos: List<PhotoAttachment> = emptyList()
): String {
    val transcriptText = transcriptWithPhotoMarkers(recording, photos)
    return buildString {
        appendLine("Recording title: $title")
        appendLine("Recorded: $recordedAt")
        appendLine("Duration: $duration")
        appendLine()
        appendLine("SPEAKER LABELS")
        appendLine(
            if (recording.speakers.isEmpty()) "No custom names. Use the labels in the transcript."
            else recording.speakers.entries.joinToString(", ") { "${it.key} = ${it.value}" }
        )
        appendLine()
        appendLine("RECIPE")
        appendLine(recipe.prompt.trim())
        if (photos.isNotEmpty()) {
            appendLine()
            appendLine("PHOTOS")
            appendLine(
                "The photos are attached to this message in order. The transcript marks each capture " +
                    "as [PHOTO N] at its timestamp. Photo 1, Photo 2, ... below match the attachment order."
            )
            appendLine(photoLegend(photos))
            appendLine()
            appendLine(
                "Use the photos as visual evidence alongside the transcript. Refer to what is visible in " +
                    "a photo when it matters, and cite the timestamp of the moment. Do not invent details " +
                    "that are not visible in the photo or stated in the transcript."
            )
        }
        appendLine()
        appendLine("TRANSCRIPT")
        appendLine(transcriptText.ifBlank { "(no transcript text)" })
    }
}
