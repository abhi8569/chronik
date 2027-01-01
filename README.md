# Chronik — Android

Personal AI note-taker for long recordings. Native Android (Kotlin + Jetpack Compose), API-based AI only, with a self-contained local library, open bundle export, and Nextcloud backup via Login Flow (SSO / 2FA) plus WebDAV.

## What is implemented

- Five-step onboarding (skip-able), default recipe selection, double-back guard.
- Local recording through a foreground microphone service: AAC 64 kbps mono in M4A (widest speech-to-text compatibility), Ogg Opus fallback, pause/resume, marks, live log-scale waveform at 20 fps, notification controls. Legacy Ogg/Opus files are transcoded to M4A only if a transcription provider rejects the original format.
- Recording continues with the screen locked (foreground microphone service + partial wake lock). Recording can be minimized to a mini-bar while navigating the app, and the ongoing notification has Pause, Mark and Stop actions.
- Photos taken during recording appear as a timestamped thumbnail strip in the recording screen; tap any thumbnail for full-screen review before saving.
- Record screen with studio-dark focus mode; automatic title `Recording - YYYY-MM-DD HH:mm`; rename/delete; optional content-based auto-title (3–8 words, hard-capped at 10, never overwrites a manual rename).
- Home is a month calendar: dots mark days with recordings, Record stays available, search covers all recordings, and tapping a day opens that day's recording list (no back-dated add).
- Daybook: per-day and per-week recaps and chat across all recordings in that scope, with recording/time citations. Speakers are local to each recording only; Daybook never merges identities across recordings. Manual recap always available; auto day/week recaps and auto-title have separate toggles.
- Media3 playback with seekable timeline and clickable `[mm:ss]` citations.
- Two independent AI capabilities in Settings: **Chat & vision** and **Transcription**. Each can use **OpenRouter** (one key, discovered chat + transcription catalogues) or a **custom endpoint**: enter the base URL (a full `/chat/completions` or `/audio/transcriptions` path is trimmed), choose an OpenAI-compatible, Anthropic or Gemini protocol, enter the API key, fetch `/models`, and select a model. Custom endpoints can also use a manually entered model ID. Keys stay in Android Keystore.
- The active chat/vision provider and active transcription provider are chosen separately, so one task can use OpenRouter while the other uses a custom endpoint. Every chat task (recipes, recording chat, Daybook, auto-title, speaker-label fallback, photo prompts) uses the active chat provider; every STT task uses the active transcription provider.
- API keys stored in Android Keystore (never in JSON, exports or logs).
- Model discovery from each provider's `/models` API and classification into selectable chat, transcription and diarization models. Custom model IDs are supported when a provider list is incomplete or unavailable.
- Transcription:
  - OpenAI-compatible `/audio/transcriptions`; `diarized_json` + `chunking_strategy=auto` for diarization models.
  - Gemini inline-audio transcription with speaker turns.
  - Chat-model speaker labeling when the transcription model does not diarize.
  - Long recordings are automatically split into timestamped parts for transcription (5 min on OpenRouter, 10 min on Gemini, 15 min on other OpenAI-compatible providers) and stitched back together with original timestamps. This stays under OpenRouter's 60-second upstream processing timeout and provider upload limits.
  - Transcription runs in an application-scoped manager, so a long upload continues if you leave the recording screen or use the rest of the app.
  - Transcript versions, speaker renaming, SRT/VTT generation.
- Eight built-in recipes, generation versions, provenance, Markdown notes, action-item extraction.
- Per-recording chat (`Chat` tab) grounded in the transcript, summaries and captured photos, with clickable timestamp citations.
- Photo capture while recording via in-app CameraX (multi-shot), timestamped exactly to the session timeline. Photos appear in a Captured moments filmstrip and inline in the transcript, open in a full-screen viewer, and are sent directly to the selected chat model for Summary and Chat (no OCR layer).
- Version history for transcripts and summaries, with a Versions sheet showing recipe, model, provider and photo count; tap to switch the current version.
- Backup dirty tracking: content changes clear the Backed up tick until the bundle is uploaded again.
- Tasks tab with completion toggles; Recipes tab; Settings tab.
- Export bundle (`chronik.bundle/2`): audio, transcript JSON/Markdown/SRT/VTT, speakers, timeline, tasks JSON/ICS, AI summary/recipe/provenance, offline `index.html`, and SHA-256 manifest.
- Nextcloud: Login Flow v2 browser sign-in (works with SSO/2FA), manual app-password fallback, WebDAV folder upload for one or all recordings, **Restore from Nextcloud** (list remote bundles, restore one or all, incremental sync), connection test, folder setting, disconnect. Backup compares the bundle SHA-256 manifest with the remote manifest and uploads only changed files (in parallel); an unchanged recording transfers no files and reports “already up to date”. Multi-device safety: bundles carry an `updated_at` revision; backing up an older device copy is skipped with a warning instead of overwriting newer Nextcloud data, restoring an older bundle over a newer local copy is skipped with a warning, and replacing files on either side shows a warning dialog. Restore downloads only missing/changed files (in parallel) and can re-sync an existing recording. Day/week recaps and their chat threads are uploaded as `<folder>/daybook.json` by “Back up recordings & Daybook”; remote Daybook data is merged before upload so stale devices cannot erase newer recaps or chats; “Restore day/week recaps” merges them back by date (newer recaps win, chats combine without deleting local turns).
- Google Drive: phone Google account picker via Google Sign-In with the `drive.file` scope; one-tap Connect in Settings → Google Drive backup. Backups live in a visible `Chronik` folder as one `.chronik.zip` bundle per recording plus `daybook.json`. Uses the same revision timestamps, unchanged-skip, newer-wins conflict checks, Daybook merge and overwrite warnings as Nextcloud. No OAuth client secret or refresh token is stored in the app; only the connected account email is kept locally.
- Settings: recording quality (Low / Standard / High), auto-transcribe after saving a recording, auto-title, auto day recap, auto week recap, and theme choice (System / White / Dark). The launch splash and system resources follow the selected theme; app icon and splash use the Chronik C + waveform mark (dark and light variants, with monochrome themed-icon support).

## Build

Requirements: JDK 21, Android SDK platform `android-37.1`, build-tools 36.0.0.

```bash
export JAVA_HOME="$HOME/tools/jdk-21"
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

Release signing: create an ignored `keystore.properties` in the repo root with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`, then run `./gradlew :app:assembleRelease`.

Tests:

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
```

Current status: Kotlin compile and APK build pass; 9 unit tests pass; lint has 0 errors.

## Nextcloud backup layout

Each recording uploads to:

```
<folder>/<recording folderName>/
  manifest.json
  session.json
  timeline.json
  audio/recording.m4a (or .ogg on fallback/legacy recordings)
  images/<timestamped-photo>.jpg
  photos.json
  transcript/latest.{md,json,srt,vtt}
  transcript/vN.json
  speakers.json
  notes/latest.md
  tasks/action-items.{json,ics}
  ai/summary_vN.{md,json}
  ai/provenance/summary_vN.json
  ai/recipes/<recipeId>.md
  chats/chat.json
  index.html
```

The same layout is used by local ZIP export. `manifest.json` lists every file with size and SHA-256.

Daybook recaps and chats are stored once at the backup root:

```
<folder>/daybook.json   format chronik.daybook/1
  dayRecaps / weekRecaps  keyed by date / week start
  dayChats  / weekChats   keyed by date / week start
```

### Google Drive layout

```
Chronik/ (visible in My Drive)
  <recording folderName>.chronik.zip
  daybook.json
```

Each zip is a normal Chronik bundle (manifest, audio, transcript, notes, photos, etc.). Drive file `appProperties` store the folder name, title, `updatedAt` revision and SHA-256 so unchanged bundles are skipped without downloading them.

Recording bundle manifests include `updated_at` (local content revision) plus `generated_at`; older bundles fall back to `generated_at`. Backup/restore compare these to avoid overwriting a newer copy.

## Technology

- Kotlin 2.4.21 (built-in Kotlin in AGP 9.5.3), Gradle 9.6.0
- Jetpack Compose BOM 2026.12.00, Material 3 Expressive 1.5.0
- Media3 ExoPlayer 1.11.2
- OkHttp 4.12, Gson
- Android Keystore AES/GCM secret vault
- minSdk 29, targetSdk 36, compileSdk 37.1

## Device / emulator notes

- The package is `app.chronik.chronik_app`.
- On a host without KVM the Android emulator has to run with `ANDROID_I_WANT_MY_TCG=yes` and `-accel off`. Software GPU modes can produce a black framebuffer while the Compose UI hierarchy is present; visual verification then needs a physical device or a KVM-enabled host.
- `tools/mock_openai.py` and `tools/mock_nextcloud.py` are local integration harnesses used to verify model discovery and the Nextcloud Login Flow/WebDAV shape without real credentials.

## Known gaps / deliberate choices

- No on-device AI models: every AI call goes to a user-configured remote API. Recording, storage, search, playback and export stay local.
- No Chronik backend, accounts or analytics.
- Photos are sent directly to the selected chat model; if a provider rejects image input, Chronik surfaces the provider error instead of silently skipping them.
- Speaker identification is provider diarization when available (including OpenRouter verbose/diarize responses and ElevenLabs' provider-level diarization option), otherwise LLM labeling of transcript turns — not an acoustic diarizer.
- Summary generation sends up to three analysis windows in parallel and uses low reasoning effort on OpenRouter when supported, falling back safely if the model rejects that option.
- Custom recipes can be created from the Recipes tab and are stored in `recipes.json`.
- Video capture, live draft transcript, background Nextcloud auto-sync and multi-device conflict handling are not in this build.
