# Inaya

**Inaya** is a bring-your-own-key (BYOK) Android AI companion with a live 2D
video-call-style avatar, a local on-device memory, multi-provider LLM routing,
and realistic voice output with automatic local TTS fallback.

- **App name:** Inaya
- **Package / applicationId:** `com.soriful.inaya`
- **Version:** 1.0.4
- **Created by:** Soriful Islam Mogdo · Mogdo Studio
- **License:** Apache License 2.0 (see [LICENSE](LICENSE) and [NOTICE](NOTICE))

---

## Highlights

| Area | What it does |
| --- | --- |
| Live avatar call screen | Top ~68% is the live rigged `inaya_avatar.svg` stage (WebView + JS/CSS value interpolation). Bottom ~32% is a compact Bangla/English chat and subtitle panel with mic and text input. |
| Avatar rig | Idle breathing, head tilt/nods, micro-framing sway, hair sway, natural blinking, mirrored dual-arm/hand speech gestures, playback-gated lip-sync, emotion gestures and a Low-motion / battery saver mode. |
| Local memory | Room (SQLite) + FTS4 indexes. Facts, language, preferences, routines, names, dates and periodic conversation summaries are saved on-device, searched locally, and injected into the LLM prompt. Pinned facts come first. |
| Memory Manager | View, search, add, pin/unpin, edit, delete, export and import local memories, and review or clear chat history. |
| Remote config (optional) | Fetch a JSON file from an HTTPS URL for extra model lists, prompt profiles and quota thresholds without rebuilding the APK. No secrets are allowed. |
| LLM engine | Google Gemini, OpenRouter and Groq with **Auto mode** (health-aware ordering + failover on `429` / timeout / network / auth errors) and **Manual override** with free-text model IDs and preset chips. |
| Voice | ElevenLabs TTS with free-text model ID (default `eleven_v4`), dynamic "Fetch Models", `xi-api-key`, Bengali voice ID, emotion/delivery tags with safe plain-text retry, and automatic Android local TTS fallback (Bangla/English). |
| Settings | Tabs for LLM, Voice, Memory & Storage, Avatar & Motion, and About. |
| Privacy | Zero hardcoded API keys. Keys live only in `EncryptedSharedPreferences`. Chats and memories live only in the local Room database. Cloud backup and device transfer are disabled. |

**Opt-in with explicit consent:** screen awareness (`MediaProjection`), the
accessibility action runner, and scheduled tasks. They are off until you enable
them in Settings → Automation and grant the Android permissions. Screen capture
always shows a notification and floating indicator with Stop, and the action
engine has a global kill switch and dry-run/confirmation guardrails.

---

## Install the APK

### Option 1 — GitHub Actions (recommended)

Every push to `main` and every manual run of **Actions → Android Debug APK → Run workflow**
builds the app with JDK 17 + Android SDK and uploads `app-debug.apk`.

1. Open the **Actions** tab of the repository.
2. Select **Android Debug APK** → latest green run.
3. Download the artifact **inaya-debug-apk** and unzip it.
4. Copy `app-debug.apk` to your Android phone and install it (allow "install unknown apps" for your file manager).

If an older Inaya debug build was installed, uninstall it once. The 1.0.0 and
1.0.1 CI builds were signed with a new random debug key each time, so Android
rejects every newer Inaya build with the generic "App not installed" message
after the install dialog. This looks like a broken APK, but it is a signature
conflict with the old copy. Uninstall the old Inaya first (Settings → Apps →
Inaya → Uninstall; also check PrivateSpace, App Twin and other users), then
install the new APK. From 1.0.2 on, every build signs with the same committed
debug-only key (`keystore/inaya-debug.keystore`), so later updates install over
it normally. If the old copy cannot be removed, use `adb uninstall com.soriful.inaya`.

Compatibility: minSdk 24 (Android 7.0 and newer), targetSdk 35 (Android 15;
required level 34+ for Android 14). The APK is a single universal APK with no
native ABI split. Native libraries are stored compressed and extracted on install
(`extractNativeLibs=true`), which older OEM installers accept. If native code is
added later, only `arm64-v8a` and `armeabi-v7a` are packaged, and the same single
APK still installs on phones and tablets.
The APK is signed with v1 + v2 + v3 schemes and is not marked `testOnly`.
CI checks every build with `apksigner verify` (v1, v2, v3), `zipalign -c`, and
`aapt2 dump badging` before it uploads the artifact.

### If the phone shows "App not installed"

The phone can block a sideloaded APK even when the APK is valid. Check these on
Honor / MagicOS phones first:

1. The artifact download from GitHub is a ZIP. Unzip it and install the
   `app-debug.apk` inside it. Do not rename the ZIP to `.apk`.
2. Turn off **Pure Mode** (Settings → System & updates → Pure Mode, or the
   Security app) during the install. Pure Mode blocks apps that did not come
   from an app store and shows "App not installed" after its risk prompt.
3. Allow **Install unknown apps** for the file manager or browser you install from.
4. Uninstall any older Inaya build (Settings → Apps → Inaya → Uninstall), then
   install again. A build signed with a different key fails only at this last
   step, with the plain "App not installed" message.
5. If it still fails, connect the phone by USB and run `adb install -r app-debug.apk`.
   The exact Android error code tells which check blocked it: for example
   `INSTALL_FAILED_UPDATE_INCOMPATIBLE` means an old copy with another signature
   is still installed, `INSTALL_FAILED_VERIFICATION_FAILURE` means a security
   scanner (Play Protect or the Honor scanner) blocked it, and
   `INSTALL_FAILED_USER_RESTRICTED` means Pure Mode or another device policy.

### Option 2 — Build locally

Requirements: JDK 17 and Android SDK Platform 35 + Build-Tools 35.

```bash
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

On Windows use `gradlew.bat assembleDebug`.

---

## First run

1. Open Inaya. The avatar stage appears with the chat panel below it.
2. Tap the **Settings** icon (top right) → **LLM**.
3. Paste at least one API key: Google Gemini, OpenRouter or Groq.
4. (Optional) Keep **Manual override** off for Auto mode, or turn it on and pick a provider.
5. Tap **Test & Auto-Select**. Inaya checks each configured provider and remembers the first healthy one.
6. (Optional) Open the **Voice** tab:
   - Paste your ElevenLabs `xi-api-key` and a Bengali `voice_id`.
   - Keep or edit the model ID (`eleven_v4` by default) and tap **Fetch Models** to list models available to your key.
   - Tap **Test voice**.
7. Go back to the call screen and say hello. Inaya replies in the language you write in, speaks the reply, and saves useful facts to local memory.

No key yet? Inaya still runs, and the chat shows a clear message asking you to add a key.

---

## How it works

### 1. Live avatar

- Asset: [`app/src/main/assets/avatar/inaya_avatar.svg`](app/src/main/assets/avatar/inaya_avatar.svg).
  It is a fully vector, rigged character with these layer IDs:
  `layer-hair-back`, `layer-arm-left`, `layer-hand-left`, `layer-arm-right`,
  `layer-hand-right`, `layer-torso`, `layer-neck`, `layer-head-group`,
  `layer-brows`, `eye-left`, `eye-right`, `layer-mouth`, `layer-blush`,
  `layer-hair-front-left`, `layer-hair-front-right`, `layer-bangs`.
- Rig page: [`app/src/main/assets/avatar/rig.html`](app/src/main/assets/avatar/rig.html).
  It is loaded inline into a hardware-accelerated `WebView`. A single
  `requestAnimationFrame` loop (throttled to ~34 fps for low-end phones)
  interpolates layer transforms with exponential smoothing. There is no frame
  swapping: every movement is a continuous value.
- **Framing:** at runtime the rig measures the SVG bounds and computes a new
  `viewBox` + `preserveAspectRatio` for the actual stage aspect ratio, anchored
  on the face. White frames and outer margins are cropped, so no blank side or
  bottom bands appear on any device.
- **Bring your own SVG:** replace `inaya_avatar.svg` with your own export.
  If the file does not contain the layer IDs (for example a raster image
  wrapped in an `<image>` tag), the rig detects this and falls back to gentle
  image motion (breathing, sway, tilt) while still cropping to the subject.

### 2. Lip-sync

- **ElevenLabs audio:** `PcmEnvelope` decodes the downloaded MP3 to PCM with
  `MediaExtractor` + `MediaCodec`, computes a loudness value every 50 ms,
  normalises it, and streams it to the avatar as the mouth opening level.
- **Local TTS / decode failure:** a syllable-like synthetic envelope drives the
  mouth so speech always looks alive.
- **Strict playback gate:** mouth and jaw opening use only the playback amplitude
  value. Emotion changes lip width but never opens the mouth. `TtsManager` reports
  speaking only after `MediaPlayer.start()` (or the local TTS `onStart` callback),
  with a 90 ms start offset. The mouth stays closed between words and when idle.
- **Framing and idle life:** torso breathing, gentle head tilt/nods, hair lag and a
  small micro-framing sway move the whole subject inside the viewport.
- **Dual arms and hands:** both arms share a relaxed mirrored idle pose with
  shoulder-aware translation. During speech both hands get soft, asynchronous
  micro-gestures, so neither arm is frozen or held up stiffly.
- **Low-motion / battery saver:** Settings → Avatar & Motion → Low-motion / battery
  saver caps the rig at 20 fps, softens motion, reduces framing sway, and swaps the
  layered background gradients for a simple gradient to cut GPU paint cost.

### 3. Local memory

- Room tables: `memories`, `messages`, and FTS4 indexes `memories_fts`,
  `messages_fts`.
- After each user message, a local rule engine extracts structured facts:
  language (`language`), preferences (`pref`), routines (`routine`), plus names,
  dislikes, birthdays, location, work/study facts and "remember …" requests in
  English, Banglish and Bangla.
- Every ~10 dialogue lines Inaya asks the LLM for a short summary and stores it
  as a `summary` memory (best effort, never blocks the chat).
- Before each reply, Inaya searches local memories (FTS prefix query with LIKE
  fallback and relevance + recency ranking), puts pinned memories first, adds
  core language/identity/preference/routine facts, and injects the result into
  the system prompt.
- **Memory Manager** (Settings → Memory → Open Memory Manager) lets you view,
  search, add, edit, delete and pin/unpin any memory, browse chat history, and
  clear it. Pinned memories show a badge and stay at the top of the list.
- **Backup:** Settings → Memory → Export JSON / Import JSON (includes the pinned flag).
- **Database migration:** Room version 1 → 2 adds the `pinned` column with an
  `ALTER TABLE` migration, so existing memories stay intact.

### 4. LLM routing

- Endpoints:
  - Gemini: `https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent`
    with `x-goog-api-key`.
  - OpenRouter: `https://openrouter.ai/api/v1/chat/completions` (Bearer).
  - Groq: `https://api.groq.com/openai/v1/chat/completions` (Bearer).
- **Auto mode** order: last healthy provider → configured providers sorted by
  cooldown, failure count and latency. On `429`, `401/403`, `4xx`, timeout or
  network error, Inaya cools the provider down and tries the next one.
- **Manual override:** the chosen provider is tried first, then others as
  fallback. Model IDs are free-text fields, so any current or future model
  works. Preset chips are shortcuts only.
- **Test & Auto-Select** sends a tiny `OK` prompt to each provider and stores
  the first one that answers.

### 5. Voice output

- ElevenLabs: `POST /v1/text-to-speech/{voice_id}?output_format=mp3_44100_128`
  with `xi-api-key`, free-text `model_id`, and `voice_settings`.
- **Emotion tags:** when enabled, tags such as `[confident]` and `[softly]` are
  sent inline. If ElevenLabs answers `400` or `422`, Inaya strips all `[...]`
  tags and retries once with plain text.
- **Fallback:** any ElevenLabs failure (missing key, `401`, quota, network)
  silently falls back to Android `TextToSpeech` with Bangla (`bn-BD`) when the
  text contains Bengali script, otherwise English, and finally the device
  default locale. Chat is never interrupted.
- The mute button on the call screen stops playback and suppresses speech.

### 5b. Proactive conversation

- **App-open greeting:** when Inaya opens and the 4-hour cross-launch cooldown has passed,
  Inaya sends a short greeting or check-in without waiting for user input.
- **Idle follow-up:** after a quiet pause (off / 45s / 2m / 5m in Settings → Voice),
  Inaya generates a short, varied follow-up from recent chat history. Generated lines
  avoid repeats of earlier proactive lines.
- **Guardrails:** max 4 proactive messages per app session, 30s minimum gap, and never
  during recording, transcription, listening, thinking or while a reply is speaking.
  If muted, proactive lines are text-only. If the ElevenLabs quota is low, ElevenLabs
  is skipped (local TTS fallback only) so proactive speech never drains the quota reserve.
- **Settings:** Settings → Voice → Proactive conversation has an on/off switch and
  delay chips (Off / 45s / 2m / 5m).

### 5d. App-aware context profiles

- **Detection:** when the opt-in accessibility service is on, `InayaAccessibilityService` reports
  window changes to `ForegroundAppTracker`. System UI, keyboards and Inaya itself are ignored;
  when Inaya is in front, the safe default profile applies.
- **Profiles:** `Default` (normal chat and proactive check-ins), `Browser / Docs` (summary and
  translation bias in the system prompt), and `Media / Chat` (short replies and proactive
  check-ins suppressed).
- **Settings:** Settings → Automation → App-aware profiles has a master switch, default profile
  chips, a live "detected app / effective profile" line, per-app rule toggles (add, enable/disable,
  remove), and a profile choice per app. Unknown apps use the safe default profile.

### 5e. Notification & clipboard intelligence (opt-in)

- **Notification access:** tap **Open notification access settings** in the Automation screen and
  allow Inaya. The listener only works while notification access is granted, and only when the
  master switch **Quick actions for notifications and clipboard** is on (off by default).
- **Quick actions:** for an allowed notification or copied text, Inaya offers **Summarize**,
  **Translate**, **Draft reply** and **Link check**. Summarize, Translate and Draft reply use your
  configured LLM key (with a local summary fallback). Link check is an offline pattern check for
  HTTP links, shorteners, raw IP hosts, encoded domains and risky words.
- **Clipboard:** Inaya reads the clipboard only while an Inaya screen is in front or when you tap
  **Read clipboard now**. Captured text stays in memory and is not written to disk.
- **Strict blocking:** OTP and verification codes, passwords and PINs, card/account numbers,
  banking and payment content, and notifications from banking/payment/security apps are always
  blocked. The same guard runs again before every quick action, so no action can run on sensitive
  text even if it is passed directly.
- **Per-source allow/block:** every notification source seen is listed with a toggle. New sources
  start blocked. Blocked sources and sensitive notifications are logged in the Automation status
  log and never captured.

### 5f. Structured memory & remote config

- **Structured memory:** Inaya saves concise facts about language, preferences and routines as
  typed memories (`language`, `pref`, `routine`). In Settings → Memory → Open Memory Manager you
  can view, search, pin/unpin, edit or delete any memory. Pinned facts are injected first into the
  system prompt and are exported with JSON backups.
- **Remote config (optional, off by default):** in Settings → LLM → Remote config, enter an HTTPS
  URL to a JSON file and turn on **Use remote config**. **Fetch now** downloads and validates the
  file (max 64 KB, 15 s timeout). The saved copy is used offline and refreshes automatically when
  it is older than 6 hours while the switch is on.
- **What the JSON file can set:**
  - `models`: extra model IDs per provider (`gemini`, `openrouter`, `groq`). They appear as chips in
    the provider card and are added to the failover model list. Local presets and typed model IDs
    still work.
  - `promptProfiles`: named profiles with `id`, `label`, optional `instructions` (max 1200 chars)
    and optional `replyLanguage`. Pick one in the Remote config card. It adds its instructions and
    language preference to the system prompt.
  - `quota`: `elevenLabsMonthlyChars` (1000–10,000,000) and `elevenLabsReserve` (0–5000). These
    replace the local ElevenLabs monthly budget and proactive reserve while remote config is on.
  - Example:
    `{"version":1,"models":{"gemini":["gemini-2.5-pro"]},"promptProfiles":[{"id":"concise","label":"Concise","instructions":"Keep replies short.","replyLanguage":"Bangla"}],"quota":{"elevenLabsMonthlyChars":12000,"elevenLabsReserve":400}}`
- **Security:** only `https://` URLs are accepted. The parser rejects any field that looks like a
  secret (`api_key`, `secret`, `token`, `password`, `authorization`, `bearer`, `private_key`,
  `credential`) at any depth. No config content or URL is logged; status reports show counts,
  version and fetch time only. API keys stay only in `EncryptedSharedPreferences`.

### 5g. Barge-in, avatar moods, failure timeline & thermal governor

- **Voice barge-in:** when you start recording (or start device speech input), any active TTS reply
  stops at once: the speech coroutine is cancelled, playback stops, the avatar speaking state is
  cleared, and the status returns to listening. A barge-in line is added to the Automation log
  only when speech was actually active.
- **Avatar moods:** the rig has four mood postures: `idle`, `thinking`, `warning` and `confirm`.
  CallViewModel maps them to app state: thinking while a reply is generated or transcribed,
  confirm while a failed reply waits for Retry, warning during failure banners (quota, STT or
  voice fallback), idle otherwise. Moods only adjust posture, head, gaze, brows and mirrored
  arm/hand offsets. Mouth opening stays strictly playback-driven (lip-sync), and both arms and
  hands keep symmetric mirrored motion.
- **Action & API Failure Timeline:** a rolling list of the last 40 failures, shown in the
  Automation screen. Each entry stores the time, kind, title, detail, the foreground package and
  a short screen-text snapshot at that moment. API entries include provider, model and only a
  masked key hint (`••••last4`) for 429, timeout, auth, network and server errors. Action entries
  mark selector misses (text not found, no tappable area, no focused field, app not found) and
  step timeouts. Voice fallbacks and capture errors are also recorded. Entries persist on device;
  Clear timeline removes them.
- **Thermal governor:** a background watcher in `power/ThermalGovernor.kt` reads battery level,
  charging state, battery temperature and Android thermal status. On low battery (15% or less and
  not charging) or high heat (40°C or more, or thermal status moderate or worse) it throttles:
  avatar FPS drops from 34 to 16, background proactive check-ins pause, and screen capture gets a
  5 s cooldown with JPEG quality 55 instead of 72. The Automation screen shows live battery,
  temperature, thermal status and what is throttled.

### 5c. Screen awareness, actions and scheduled tasks (opt-in)

Open **Settings → Automation** to reach the Automation screen and the Permission &
OEM Readiness screen.

- **Screen awareness:** tap **Start** and accept the Android MediaProjection consent
dialog. A foreground notification and, when overlay permission is granted, a floating
`● Screen capture active · Tap to stop` indicator stay visible. **Capture now** saves a
JPEG frame to the app cache and logs the time, size and any visible screen text read
from the accessibility service. **Stop**, the notification action, the floating
indicator, or the kill switch ends capture.
- **Accessibility action engine:** supports `tap:<x>,<y>`, `tap <label>`, `scroll:<up|down>`,
`back`, `type:<text>`, `open:<package|label>` and `capture` (saves a screen frame
when screen capture is active). Guardrails: global kill switch
(Volume Down 3 times quickly, or **Stop all**), dry-run mode (on by default) and
confirmation for destructive steps (send, pay, delete, order, etc.), 8 s per-step
timeout, max 20 steps per run, and loop protection after 3 identical steps.
- **Multi-step task planner + dry-run preview:** in the Automation screen, write a
multi-step request with one command per line or separate steps with `;`, `then`
or `→`. **Preview (dry run)** turns it into ordered steps and shows each target UI
action (open app, tap text, tap coordinates, type, scroll, back, capture), the
step timeout and retry cap, and marks every destructive step `[confirm]`. Nothing
runs during preview. **Run plan** executes non-destructive steps only after a valid
plan; if any step can send, pay, submit or delete, Inaya shows a confirmation
dialog that lists those steps and waits for an explicit tap. Each step has an
8 s timeout and at most 1 retry, the kill switch is checked before every step and
every retry, and a repeated-step loop aborts the rest of the plan immediately.
- **Scheduled tasks:** save a goal prompt, a local time (`HH:mm`), an optional target
app package or name, and optional daily repeat. Alarms use `AlarmManager` with
`setAndAllowWhileIdle`, and are restored after reboot. When a task fires, Inaya logs
the result and posts a notification. If the device is locked, the kill switch is on,
the accessibility service is off, or the OEM blocks background launch, Inaya logs a
clear status instead of crashing.
- **Readiness screen:** shows Accessibility, MediaProjection, Overlay, Battery
Optimization and Notification status, with buttons to open the matching system
settings and a refresh button.

### 7. UI & interaction

- **Chat viewport:** the message list is a scrollable `LazyColumn` above a fixed composer. User bubbles are right-aligned in peach; Inaya replies are left-aligned in a dark surface, so the sender is clear at a glance. **Auto-scroll lock:** new messages and the "Thinking…" row scroll into view only while you are at the bottom; if you scroll up to read older messages, the view stays where you put it.
- **Header & status:** the top-left pill shows the connection state (`Online`, `Thinking…`, `Speaking…`, `Listening…`) and the active provider/model under the name. A memory badge (shown only when memories exist) opens the Memory Manager, and the mute and settings buttons sit on the right.
- **Avatar & media layer:** the local rig renders idle, listening, thinking, speaking and error/warning states through the avatar moods (`idle`, `thinking`, `warning`, `confirm`). A light brand placeholder sits behind the WebView so the stage is never a blank frame while the rig loads.
- **Composer:** multi-line input (up to 4 lines) with a live character guard: a counter appears near the 4,000-character limit, turns red and blocks Send over the limit, and the Send button is disabled while a reply is in progress. If a reply fails, the error banner keeps a **Retry** action until you retry or dismiss it; Retry resends the last user message.
- **Attachment picker:** the paperclip opens the standard Android system file picker (`OpenDocument`). Accepted files are small plain-text files (`.txt`, `.md`, `.json`, `.csv`, `.log`, `.xml`, `.yaml`, `.ini`, up to 64 KB) and are appended to the draft. A cancelled pick, an unsupported/binary format, an empty file or a read error each show a clear message, and focus returns to the composer in every case.
- **Voice / STT fallback:** the screen shows explicit states: the mic turns into a spinner while listening/transcribing, the recording bar shows the timer with Pause/Resume/Send/Cancel, `Transcribing…` shows the processing bar with Cancel, and a fallback to device speech recognition or local TTS is announced in a banner.
- **Quota & rate-limit banner:** provider errors are shortened to plain language with a next step — for example 429/quota becomes "The AI service is temporarily busy or over its limit. Wait a moment, then tap Retry." Bad keys and network problems get their own short messages. Prompts are never silently dropped: the failed turn stays visible and Retry is offered.
- **Recovery actions:** non-destructive controls are available across phone and tablet sizes and Android skins: **Retry** on failed banners, **Copy** on every assistant reply (copies the reply text to the clipboard), and **Clear draft** (the X inside the composer) to empty the draft without sending. Voice recording can also be cancelled without sending.

### 6. Voice input

- The mic button requests `RECORD_AUDIO`.
- With a Groq key, tapping the mic starts a push-to-record message: a local
  recording bar shows a timer and Pause/Resume, Send and Cancel buttons.
  Recording does not stop on silence. `Send` runs Groq Whisper on the finished
  file and then sends the transcript; `Cancel` discards it.
- Without a Groq key, or if Groq transcription fails, Inaya opens the system
  speech recognizer (`RecognizerIntent.ACTION_RECOGNIZE_SPEECH`). The first
  result is sent as a normal user message. If no recognizer is installed,
  Inaya shows a short notice.

---

## Permissions

| Permission | Why |
| --- | --- |
| `INTERNET` | Call the AI providers you configured. |
| `RECORD_AUDIO` | Voice input through the system speech recognizer. |
| `MODIFY_AUDIO_SETTINGS` | Audio playback for voice replies. |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MEDIA_PROJECTION` | Run opt-in screen capture with a visible notification and Stop action. |
| `POST_NOTIFICATIONS` | Show the capture indicator notification and scheduled task alerts. |
| `SYSTEM_ALERT_WINDOW` | Optional floating "screen capture active" indicator that stops capture when tapped. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Let you allow reliable scheduled task alarms on OEM battery savers. |
| `RECEIVE_BOOT_COMPLETED` | Restore saved scheduled tasks after a reboot. |
| Accessibility service (not a normal permission) | Opt-in tap, scroll, back, text input, app launch and screen text reading. Must be enabled by you in Android Accessibility settings. |
| Notification access (not a normal permission) | Opt-in notification listener for quick actions. Must be enabled by you in Android Notification access settings. |

---

## Project structure

```
.github/workflows/android-debug.yml   CI: build app-debug.apk and upload it as an artifact
app/src/main/assets/avatar/
  inaya_avatar.svg                    Rigged vector avatar (all layer IDs)
  rig.html                            Runtime rig: framing, blinking, lip-sync, gestures
app/src/main/java/com/soriful/inaya/
  InayaApp.kt, MainActivity.kt
  core/AppContainer.kt                Manual dependency container
  config/                             RemoteConfigManager (optional remote JSON config)
  data/                               Models, SettingsRepository, MemoryRepository, ChatRepository
  data/db/                            Room entities, DAO, database
  llm/                                LlmEngine (Gemini/OpenRouter/Groq), PromptBuilder
  voice/                              TtsManager (ElevenLabs + local TTS), PcmEnvelope
  ui/                                 CallScreen, CallViewModel, AvatarController, Settings, MemoryManager, theme
app/src/main/res/
  drawable/ic_launcher_foreground.xml Adaptive icon foreground (from the avatar face)
  drawable/ic_inaya_logo.xml          In-app brand mark
  mipmap-*/ic_launcher*.png           Legacy launcher icons
design/                               Master icon artwork
tools/make_icons.py                   Regenerates icons and vector drawables from inaya_avatar.svg
```

---

## Security notes

- No API keys exist anywhere in the source code or git history.
- Keys are stored with `EncryptedSharedPreferences` (AES-256-SIV / AES-256-GCM,
  master key in Android Keystore).
- Memories and chats stay in the app's private Room database. Cloud backup and
  device-to-device transfer are excluded in `data_extraction_rules.xml`.
- Cleartext HTTP is disabled. All provider calls use HTTPS.
- Optional remote config accepts only HTTPS URLs and rejects secret-looking fields. The config
  file must not contain API keys; keys stay in `EncryptedSharedPreferences` only.
- Exported JSON backups are written only where you choose in the system file picker.

---

## Regenerating icons

Icons are derived from the avatar artwork:

```bash
pip install resvg-py
python3 tools/make_icons.py
```

---

## License

```
Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```
