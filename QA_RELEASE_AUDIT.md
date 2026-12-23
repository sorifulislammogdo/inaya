# Inaya Android — QA Build Audit (v1.0.4, versionCode 5)

## Follow-up build: UI & interaction states

Focused step on branch `freebuff/e897281ce2ec8384fe483a5a` (PR #2). All earlier fixes and features stay intact.

- **Chat viewport and scroll lock:** message list stays in a reverse `LazyColumn` above the fixed composer. User bubbles are right-aligned peach; assistant bubbles are left-aligned dark with a Copy icon button. A `derivedStateOf` check on `firstVisibleItemIndex` follows new messages and the "Thinking…" row only while the user is at the bottom; scrolling up locks the view position.
- **Header and status:** existing status pill shows connection state (`Online`, `Thinking…`, `Speaking…`, `Listening…`) plus provider/model; memory badge opens Memory Manager, and mute/settings sit on the right.
- **Avatar fallback:** a lightweight radial "Inaya" placeholder sits behind the WebView so the stage is not blank while the rig loads. Mood postures still map idle/thinking/warning/confirm.
- **Composer guards:** live character counter appears near the 4,000-character limit (`CallViewModel.MAX_MESSAGE_CHARS`), turns red and blocks Send over the limit; Send stays disabled while a reply is in progress. Draft stays in the field when Send is blocked.
- **Retry persistence:** failed-reply banners with `retryable = true` no longer auto-dismiss after 4.5 s; they stay until Retry or Dismiss. Dismiss clears `retryable`.
- **Plain-language errors:** `plainErrorMessage` maps 429/rate-limit/quota/resource-exhausted to "The AI service is temporarily busy or over its limit. Wait a moment, then tap Retry."; bad key and network/timeout errors get short next-step lines.
- **Attachment picker:** paperclip icon opens the system file picker (`ActivityResultContracts.OpenDocument`). Accepts small plain-text files (`.txt`, `.md`, `.markdown`, `.json`, `.csv`, `.log`, `.xml`, `.yaml`, `.yml`, `.ini`, or `text/*`/JSON/XML MIME), max 64 KB, rejects binary files with NUL bytes, appends text to the draft (truncated to the 4,000-character limit). Cancel, unsupported format, too large, empty and read errors each show a clear banner; focus returns to the composer in every case.
- **Recovery actions:** Retry on failed banners, Copy on every assistant bubble (clipboard + "Reply copied" toast), Clear draft (X in composer) empties the draft without sending. Recording Cancel still discards voice input.
- **Modified files:** `ui/CallScreen.kt` (attachment picker and text reader, scroll lock, character guard, copy reply, clear draft, avatar placeholder, attachment icons), `ui/CallViewModel.kt` (`MAX_MESSAGE_CHARS`, retry-persistent banner, `plainErrorMessage`, `clearBanner` resets `retryable`), `ui/SettingsScreen.kt` (About feature list), `README.md` (new `UI & interaction` section).
- **Build status:** `assembleDebug` PASS, `assembleRelease` PASS (toolchain rebuilt: Temurin JDK 17, Android SDK platform 35, build-tools 35.0.0).
- **Runtime status:** not installed or tested on a phone/emulator (none available here). Phone checks needed for scroll lock when scrolling up, attachment picker with cancel and unsupported formats, focus return to composer, character counter near 4,000, copy reply, clear draft, and retry-persistent error banner.

## Follow-up build: voice barge-in, avatar moods, failure timeline & thermal governor (step 5 of 5)

Focused step on branch `freebuff/e897281ce2ec8384fe483a5a` (PR #2). All earlier fixes and features stay intact.

- **Voice barge-in:** `CallViewModel.bargeIn()` cancels the active TTS job, calls `TtsManager.stop()`, clears the avatar speaking state and logs `Barge-in: active speech stopped` only when speech was active. It runs when recording starts (`startRecording`), when listening starts (`setListening(true)`, including device speech input) and before sending a message.
- **Avatar moods:** `rig.html` adds four blended mood postures (`idle`, `thinking`, `warning`, `confirm`) and `InayaRig.setMood`; `AvatarController.setMood` posts them and replays the last mood on rig ready. Moods only adjust head, gaze, brows, blush and mirrored arm/hand offsets. Mouth opening stays strictly playback-driven, and left/right arm and hand offsets stay equal and opposite (same Y), so lip-sync and dual-hand symmetry are kept. CallViewModel maps thinking during reply/transcription, confirm while a failed reply waits for Retry, warning during failure banners (quota, STT, voice fallback), and idle otherwise.
- **Action & API Failure Timeline:** new `debug/FailureTimeline.kt` keeps the last 40 failures on device and shows them in the Automation screen with a Clear button. Each entry stores time, kind, title, detail, foreground package and a short accessibility screen-text snapshot. LLM failures record provider, model and only a masked key hint (`••••last4`) for 429, timeout, auth, network and server errors. Action failures record selector misses (text not found, no tappable area, no focused field, app not found) and step timeouts. Voice fallbacks and capture errors are also recorded. Full API keys are never stored or logged.
- **Thermal governor:** new `power/ThermalGovernor.kt` watches battery level, charging, battery temperature and Android thermal status (receiver plus 20 s poll and thermal status listener on API 30+). On battery 15% or less while not charging, temperature 40°C or more, or thermal status moderate or worse, it sets avatar FPS from 34 to 16, pauses proactive check-ins (idle and app-open greeting), and applies a 5 s screen-capture cooldown with JPEG quality 55 instead of 72. The Automation screen shows live battery, temperature, thermal status and the active throttles; state changes are logged.
- **New files:** `app/src/main/java/com/soriful/inaya/debug/FailureTimeline.kt`, `app/src/main/java/com/soriful/inaya/power/ThermalGovernor.kt`.
- **Modified files:** `InayaApp.kt` (init timeline and governor), `ui/CallViewModel.kt` (barge-in, mood mapping, governor FPS cap and check-in pause, voice failure record), `ui/CallScreen.kt` (warning banners), `ui/AvatarController.kt` (mood, target FPS config), `assets/avatar/rig.html` (moods, target FPS clamp 12–60), `ui/AutomationScreen.kt` (thermal governor and failure timeline cards), `automation/AccessibilityActionEngine.kt` (action failure record), `llm/LlmEngine.kt` (API failure record), `screen/ScreenCaptureService.kt` (capture cooldown, quality, failure record), `ui/SettingsScreen.kt` (About feature list), `README.md`.
- **Build status:** `assembleDebug` PASS, `assembleRelease` PASS, and the CI debug and release verification scripts pass locally (exit 0). `rig.html` script passes `node --check`.
- **Release APK:** 12,669,966 bytes = 12.67 MB = 12.08 MiB (14,899 bytes larger than the step 4 build). versionCode 5, versionName 1.0.4. Signing v1/v2/v3 verified with the release key `9c2a2258...`; debug key `ce825100...` unchanged.
- **ABIs/assets unchanged:** `lib/arm64-v8a/libandroidx.graphics.path.so` (10,096), `lib/armeabi-v7a/libandroidx.graphics.path.so` (7,252); 4 assets (`inaya_avatar.svg` 11,673, `rig.html` 22,456, `baseline.prof` 7,630, `baseline.profm` 370); 177 ZIP entries, 46,124,577 bytes uncompressed. `classes*.dex`: 32,447,444 / 9,460,648 / 3,446,900.
- **Runtime status:** not installed or tested on a phone/emulator (none available here). Phone checks needed for barge-in during ElevenLabs and local TTS, mood changes on thinking/warning/confirm/idle with lip-sync and dual-hand symmetry intact, failure timeline entries for 429/timeout and selector miss with last screen state, and thermal throttling on low battery or high heat.

## Follow-up build: structured memory + remote config (step 4 of 5)

Focused step on branch `freebuff/e897281ce2ec8384fe483a5a` (PR #2). All earlier fixes and features stay intact.

- **Structured memory:** memory extraction now saves concise typed facts about language (`language`), preferences (`pref`) and routines (`routine`), plus the existing identity/date/fact/explicit rules, in English, Banglish and Bangla. Pinned memories come first in search ranking and in the LLM prompt context, and pinned facts are included in JSON backup export/import.
- **Pin/edit/view/delete controls:** Memory Manager now has a Pin/Unpin button and a `pinned` badge on every memory card. Pinned memories stay at the top of the list. View, search, edit and delete remain available for every memory. New categories appear in the edit dialog.
- **Schema migration:** `memories` gains a `pinned` column. Room version moves 1 → 2 with `AppDatabase.MIGRATION_1_2` (`ALTER TABLE memories ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0`), so existing memories are kept.
- **Optional remote config:** new `config/RemoteConfigManager` loads a JSON file from an HTTPS URL (off by default in Settings → LLM → Remote config; **Fetch now**, max 64 KB, 15 s timeout, cached offline, auto-refresh if older than 6 h while on). It supplies extra model IDs per provider (added to model chips and the failover list), prompt profiles (optional instructions and reply language preference added to the system prompt, selected by chip), and quota thresholds (`elevenLabsMonthlyChars`, `elevenLabsReserve`) used by the ElevenLabs quota guard and proactive speech reserve. While the switch is off, local presets and defaults apply.
- **Security:** remote config accepts only `https://` URLs and rejects any field whose name looks like a secret (`api_key`, `secret`, `token`, `password`, `authorization`, `bearer`, `private_key`, `credential`) at any depth. Config body and URL are never logged; status shows only version, counts and time. API keys remain only in `EncryptedSharedPreferences` and are still masked in the UI. No new permissions and no manifest changes.
- **New files:** `app/src/main/java/com/soriful/inaya/config/RemoteConfig.kt`.
- **Modified files:** `data/db/Entities.kt` (pinned column), `data/db/InayaDao.kt` (pinned ordering and pinned query), `data/db/AppDatabase.kt` (version 2 + migration), `data/MemoryRepository.kt` (pin, structured extraction, prompt context, backup), `data/Models.kt` (prompt profile setting), `data/SettingsRepository.kt` (quota provider, prompt profile setting), `llm/LlmEngine.kt` (remote models), `llm/PromptBuilder.kt` (prompt profile), `core/AppContainer.kt` (remote config wiring), `ui/CallViewModel.kt` (profile and reserve threshold), `ui/MemoryManager.kt` (pin UI), `ui/SettingsViewModel.kt` (remote config state), `ui/SettingsScreen.kt` (remote config card, remote model chips, About and Memory text), `README.md`.
- **Build status:** `assembleDebug` PASS, `assembleRelease` PASS, and the CI debug and release verification scripts pass locally (exit 0).
- **Release APK:** 12,655,067 bytes = 12.66 MB = 12.07 MiB (17,061 bytes larger than the step 3 build). versionCode 5, versionName 1.0.4. Signing v1/v2/v3 verified with the release key `9c2a2258...`; debug key `ce825100...` unchanged.
- **ABIs/assets unchanged:** `lib/arm64-v8a/libandroidx.graphics.path.so` (10,096), `lib/armeabi-v7a/libandroidx.graphics.path.so` (7,252); 4 assets (`inaya_avatar.svg` 11,673, `rig.html` 20,790, `baseline.prof` 7,651, `baseline.profm` 369); 177 ZIP entries, 46,090,995 bytes uncompressed. `classes*.dex`: 32,447,444 / 9,428,712 / 3,446,900.
- **Runtime status:** not installed or tested on a phone/emulator (none available here). Phone checks needed for existing-data migration after update, structured fact capture, pin/unpin order and prompt use, remote config fetch/refresh/error handling, remote model failover, prompt profile selection, and remote quota thresholds.

## Follow-up build: notification & clipboard intelligence (step 3 of 5)

Focused step on branch `freebuff/e897281ce2ec8384fe483a5a` (PR #2). All earlier fixes and features stay intact.

- **Opt-in notification listener:** new `notifications/InayaNotificationListenerService` is declared in the manifest with `exported="true"` and the system-only `BIND_NOTIFICATION_LISTENER_SERVICE` permission, so Android can bind it only after the user grants Notification access. The Automation screen has an **Open notification access settings** button and shows the live access state. Quick actions are off by default until the master switch is enabled.
- **Quick actions:** summarize, translate, draft reply and link check for allowed incoming notifications or copied text, shown in the Automation screen's new "Notification & clipboard intelligence (opt-in)" card. Summarize, Translate and Draft reply call the existing `LlmEngine.complete` (with local extractive summary fallback); Link check is an offline pattern check (HTTPS, shorteners, raw IP hosts, encoded domains, risky words).
- **Clipboard capture:** new `notifications/ClipboardWatcher` watches clipboard changes only while `MainActivity` is resumed (Android 10+ restricts clipboard reads to the foreground app) and is also available through **Read clipboard now**. Captured text stays in memory only and is not written to disk.
- **Strict sensitivity guard:** `SensitivityGuard` blocks OTP/verification codes (including 4-8 digit code patterns, category `otp`, and Bangla keywords), passwords/PINs/CVV/card and account numbers, banking/payment words and packages (bank, wallet, bKash, Nagad, Rocket, PayPal, Stripe, etc.) before capture and again before every quick action. Blocked events are logged with a reason and never surfaced as quick actions.
- **Per-source allow/block:** every source seen is recorded with allow/block state in `inaya_notification_intel` SharedPreferences. New sources start blocked; each has a switch in the Automation card. Blocked notifications are logged and dropped.
- **Status and reporting:** source rules persist; captured text is in-memory only; every capture, block and quick action result is written to the existing Automation status log. CI manifest verification now allows only the notification listener as an exported service, and only with the system bind permission and the `NotificationListenerService` action; no new normal permissions are added.
- **New files:** `app/src/main/java/com/soriful/inaya/notifications/NotificationIntelligence.kt`, `notifications/InayaNotificationListenerService.kt`, `notifications/ClipboardWatcher.kt`.
- **Modified files:** `AndroidManifest.xml` (notification listener service), `MainActivity.kt` (clipboard watcher lifecycle), `ui/AutomationScreen.kt` (intelligence card, quick actions, per-source switches, clipboard read), `ui/SettingsScreen.kt` (Automation text and About feature list), `.github/workflows/android-debug.yml`, `.github/workflows/android-release.yml` (exported notification listener allowlist check), `README.md`.
- **Build status:** `assembleDebug` PASS, `assembleRelease` PASS, and the CI debug and release verification scripts pass locally (exit 0).
- **Release APK:** 12,638,006 bytes = 12.64 MB = 12.05 MiB (22,876 bytes larger than the step 2 build). versionCode 5, versionName 1.0.4. Signing v1/v2/v3 verified with the release key `9c2a2258...`; debug key `ce825100...` unchanged.
- **ABIs/assets unchanged:** `lib/arm64-v8a/libandroidx.graphics.path.so` (10,096), `lib/armeabi-v7a/libandroidx.graphics.path.so` (7,252); 4 assets (`inaya_avatar.svg` 11,673, `rig.html` 20,790, `baseline.prof` 6,965, `baseline.profm` 368); 177 ZIP entries, 46,033,228 bytes uncompressed. `classes*.dex`: 32,447,444 / 9,371,632 / 3,446,900.
- **Runtime status:** not installed or tested on a phone/emulator (none available here). Phone checks needed for notification access grant, notification capture and quick actions, OTP/password/banking blocking, clipboard capture while Inaya is in front, and per-source allow/block toggles.

## Follow-up build: multi-step task planner + dry-run preview (step 2 of 5)

Focused step on branch `freebuff/e897281ce2ec8384fe483a5a` (PR #2). All earlier fixes and features stay intact.

- **Task planner:** new `automation/TaskPlanner.kt` splits a multi-step automation request into ordered steps (one per line, or separated by `;`, `then` or `→`; numbering and bullets are stripped; `type:` text is never split). Each `PlanStep` stores the command, parsed action, target, destructive flag, timeout and retry cap. Supported commands stay the existing action-engine grammar: `open:`, `tap:<x>,<y>`, `tap <label>`, `type:`, `scroll:<up|down>`, `back`, `capture`.
- **Dry-run preview:** the Automation screen has a new "Multi-step task planner (dry-run preview)" card. **Preview (dry run)** builds the plan and shows each target UI action (open app, tap text, tap coordinates, type text, scroll, back, capture), the 8 s timeout and retry count per step, marks destructive steps `[confirm]` and invalid steps `[invalid]`, and logs the preview. Preview never executes anything. Plans are capped at 20 steps and warn on unknown steps, repeats over 3 and destructive steps.
- **Explicit destructive confirmation:** if a plan has any step that can send, pay, submit or delete, **Run plan** opens a confirmation dialog that lists those steps and waits for an explicit tap. `confirmed = true` is passed only from that dialog. Dry-run mode still blocks destructive steps even when confirmed, as before.
- **Retry caps and step timeouts:** `AccessibilityActionEngine` now has `MAX_RETRIES = 1` (2 attempts per step). Each attempt uses the existing 8 s `withTimeoutOrNull` timeout. A failed or timed-out step is retried once, then the failure is logged and the plan moves to the next step.
- **Kill switch and loops:** the kill switch is checked before every step and before every retry, and aborts the rest of the run at once. Loop protection still aborts the remaining plan when the same step repeats more than 3 times. The plan preview warns about repeats before running. The single-command Run command flow is unchanged.
- **New files:** `app/src/main/java/com/soriful/inaya/automation/TaskPlanner.kt`.
- **Modified files:** `automation/AccessibilityActionEngine.kt` (retry cap, kill-switch check on retries), `ui/AutomationScreen.kt` (planner card, preview list, confirm dialog, last-run results), `ui/SettingsScreen.kt` (Automation tab text), `README.md`.
- **Build status:** `assembleDebug` PASS, `assembleRelease` PASS, and the CI debug and release verification scripts pass locally (exit 0).
- **Release APK:** 12,615,130 bytes = 12.62 MB = 12.03 MiB (15,875 bytes larger than the step 1 build). versionCode 5, versionName 1.0.4. Signing v1/v2/v3 verified with the release key `9c2a2258...`; debug key `ce825100...` unchanged.
- **ABIs/assets unchanged:** `lib/arm64-v8a/libandroidx.graphics.path.so` (10,096), `lib/armeabi-v7a/libandroidx.graphics.path.so` (7,252); 4 assets (`inaya_avatar.svg` 11,673, `rig.html` 20,790, `baseline.prof` 7,650, `baseline.profm` 369); 177 ZIP entries, 45,980,402 bytes uncompressed. `classes*.dex`: 32,447,444 / 9,318,772 / 3,446,900.
- **Runtime status:** not installed or tested on a phone/emulator (none available here). Phone checks needed for preview rendering, destructive-plan confirmation, retry/timeout behavior, loop abort and the kill switch during a plan run.

## Follow-up build: push-to-record voice messages + About metadata sync

Focused update on branch `freebuff/e897281ce2ec8384fe483a5a` (PR #2). No new providers or major features were added. All earlier PR #2 fixes stay in place.

## Follow-up build: app-aware rules and context profiles (step 1 of 5)

Focused step on branch `freebuff/e897281ce2ec8384fe483a5a` (PR #2). All earlier fixes and features stay intact.

- **Foreground app detection (when permitted):** `InayaAccessibilityService` now reports `TYPE_WINDOW_STATE_CHANGED` package names to `ForegroundAppTracker`. System UI, phone, keyboards and Inaya's own package are ignored; when Inaya itself is in front the tracker resets to null so the safe default profile applies. No usage-stats permission is used; detection only works while the opt-in accessibility service is enabled.
- **Context profiles:** new `profiles/AppProfiles.kt` with `ContextProfile.DEFAULT` (safe fallback), `BROWSER_DOCS` (summary/translation bias in the system prompt) and `MEDIA_CHAT` (short replies and proactive check-ins suppressed).
- **Prompt bias:** `PromptBuilder.system` accepts an optional `profileHint` that is appended to the system prompt. Chat replies and proactive lines both use the active profile's hint.
- **Proactive suppression:** `CallViewModel` reads the active profile for the app-open greeting, the idle timer loop and after generation. While the `Media / Chat` profile is active, check-ins stay quiet. `DEFAULT` and `Browser / Docs` keep normal proactive behavior.
- **Settings:** Settings -> Automation -> App-aware profiles has a master switch, default profile chips, a live detected-app / effective-profile line, per-app rules with enable/disable switches, remove buttons, and an add-rule dialog (package name, display name, profile). Rules, master switch and default profile persist in `inaya_app_profiles` SharedPreferences. Safe default: `DEFAULT`; master off always resolves to `DEFAULT`.
- **New files:** `app/src/main/java/com/soriful/inaya/profiles/AppProfiles.kt`.
- **Modified files:** `core/AppContainer.kt` (profiles instance), `accessibility/InayaAccessibilityService.kt` (foreground tracking and clear on unbind), `llm/PromptBuilder.kt` (profile hint), `ui/CallViewModel.kt` (profile resolution, prompt hint, proactive suppression), `ui/SettingsViewModel.kt` (profile flows and setters), `ui/SettingsScreen.kt` (App-aware profiles section and add-rule dialog, About feature line), `README.md`.
- **Build status:** `assembleDebug` PASS, `assembleRelease` PASS.
- **Release APK:** 12,599,255 bytes = 12.60 MB = 12.01 MiB (10,324 bytes larger than the previous audit build). versionCode 5, versionName 1.0.4. Signing v2/v3 true, same cert SHA-256.
- **ABIs/assets unchanged:** `lib/arm64-v8a/libandroidx.graphics.path.so` (10,096), `lib/armeabi-v7a/libandroidx.graphics.path.so` (7,252); 4 assets (`inaya_avatar.svg` 11,673, `rig.html` 20,790, `baseline.prof` 7,637, `baseline.profm` 370); 177 ZIP entries, 45,932,042 bytes uncompressed. `classes*.dex`: 32,447,444 / 9,481,592 / 3,235,732.
- **Runtime status:** not installed or tested on a phone/emulator (none available here). Phone checks needed for foreground app switching with accessibility on, profile prompt bias, Media/Chat proactive suppression, and per-app rule toggles.

## Follow-up build: screen awareness, safe UI actions and scheduled tasks

Major feature step on branch `freebuff/e897281ce2ec8384fe483a5a` (PR #2). All earlier fixes and features stay intact (null guard, Thinking..., push-to-record, About sync, Groq STT + fallback, ElevenLabs quota guard, multi-key/model pools, proactive check-in, avatar motion).

- **Screen awareness (opt-in):** new `ScreenCaptureService` is a foreground service with type `mediaProjection`. The user grants Android MediaProjection consent from Settings -> Automation -> Start. While active it shows a persistent notification with a Stop action and, when overlay permission is granted, a floating `● Screen capture active · Tap to stop` indicator. `Capture now` (or the `capture` action command) saves a JPEG frame to the app cache and logs time, size and visible accessibility screen text.
- **Accessibility action engine:** new `InayaAccessibilityService` (manifest-bound accessibility service) plus `AccessibilityActionEngine`. Supports `tap:<x>,<y>`, `tap <label>`, `scroll:<up|down>`, `back`, `type:<text>`, `open:<package|label>` and `capture`. Guardrails: global kill switch (screen button, Volume Down x3 in the accessibility service, or "Stop automation" on task notifications), dry-run default ON, confirmation dialog for destructive steps (send, pay, delete, order, etc. in English and Bangla), 8 s per-step timeout, 20-step cap per run, and loop protection after 3 identical steps. Blocked steps are logged, never crash.
- **Scheduled tasks:** new task model and repository in SharedPreferences with `AlarmManager.setAndAllowWhileIdle`, one-time or daily repeat, optional target app package/name, and boot restore via `BootReceiver`. When triggered, `TaskAlarmReceiver` logs the result, posts a notification with a "Stop automation" action, launches the target app when the device is unlocked and accessibility is on, or logs a clear skipped status when locked, kill-switched, accessibility off, or OEM-blocked.
- **Diagnostics:** new Permission & OEM readiness screen showing Accessibility, MediaProjection, Overlay, Battery Optimization and Notification status, with buttons to open the matching system settings, refresh, and OEM notes.
- **Settings / navigation:** Settings now has an "Automation" tab with buttons to Automation & Tasks and Permission & OEM Readiness. New routes `automation` and `readiness`. About features list and README updated (the old "screen capture / AccessibilityService excluded" note is replaced with the opt-in description).
- **New files:** `automation/AccessibilityActionEngine.kt`, `automation/AutomationLog.kt`, `automation/AutomationNotifications.kt`, `automation/KillSwitch.kt`, `accessibility/InayaAccessibilityService.kt`, `screen/ScreenCaptureService.kt`, `tasks/ScheduledTasks.kt`, `ui/AutomationScreen.kt`, `ui/ReadinessScreen.kt`, `res/xml/accessibility_service_config.xml`.
- **Modified files:** `AndroidManifest.xml` (new permissions, services, receivers, launcher query), `res/values/strings.xml` (accessibility description), `InayaApp.kt` (notification channels), `MainActivity.kt` (new routes), `ui/SettingsScreen.kt` (Automation tab and About list), `README.md`, `QA_RELEASE_AUDIT.md`.
- **Build status:** `assembleDebug` PASS, `assembleRelease` PASS.
- **Release APK:** 12,588,931 bytes = 12.59 MB = 12.01 MiB (61,932 bytes larger than the previous audit build). versionCode 5, versionName 1.0.4. Signing v2/v3 true, same cert SHA-256.
- **ABIs/assets unchanged:** `lib/arm64-v8a/libandroidx.graphics.path.so` (10,096), `lib/armeabi-v7a/libandroidx.graphics.path.so` (7,252); 4 assets (`inaya_avatar.svg` 11,673, `rig.html` 20,790, `baseline.prof` 8,253, `baseline.profm` 372); 177 ZIP entries, 45,891,696 bytes uncompressed. `classes*.dex`: 32,460,792 / 9,493,228 / 3,169,784.
- **Runtime status:** not installed or tested on a phone/emulator (none available here). Phone checks needed for MediaProjection consent and floating indicator, accessibility actions, kill switch (button, triple Volume Down, notification), scheduled task firing with locked/unlocked device, and OEM background restrictions.

## Follow-up build: natural in-frame avatar movement

Single-feature step on branch `freebuff/e897281ce2ec8384fe483a5a` (PR #2). All earlier PR #2 fixes, push-to-record, About sync and proactive check-ins stay intact. This step does not replace the avatar artwork; it improves the existing SVG rig motion.

- **Frame-level idle and breathing:** torso breathing and head pitch/roll remain, plus gentle head nods (`nod` oscillator) and a micro-framing sway that moves the whole `avatar-root` slightly inside the viewport (`frameX` / `frameY`, scaled down in low-motion mode). Hair, neck and head follow with lag.
- **Coordinated dual-arm and hand motion:** `layer-arm-left/right` and `layer-hand-left/right` now use combined translate+rotate (`transRot`) so the old translate was not overwritten by rotate. Both arms keep a relaxed mirrored idle pose, both shoulders lift/roll softly with breathing, and both hands get soft, asynchronous speech micro-gestures (`sin` phases offset, different frequencies) plus small translate. Wave stays limited to the greeting action and never becomes a stiff raised hand.
- **Speech-locked lip and expression sync:** mouth opening is now strictly `amp * 0.98` from the playback audio amplitude. Emotion affects lip width only and no longer opens the mouth on its own. `TtsManager` reports speaking after `MediaPlayer.start()` / local TTS `onStart` with the 90 ms playback offset, so mouth and jaw stay closed before speech and between words. Closed neutral mouth is a clean curved lip shape; lip lines fade fast as the mouth opens, so no horizontal seam shows across an open mouth.
- **Performance and controls:** new `Low-motion / battery saver` switch in Settings -> Avatar & Motion. Persisted as `lowMotion` in `AppSettings`. The rig reads `lowMotion` through `InayaRig.setConfig`, caps the loop at 20 fps, reduces motion intensity (~55%) and framing sway (~35%), and swaps the layered radial-gradient background for a simple gradient (`body.low-motion`) to cut GPU paint cost. Lip-sync still follows playback amplitude.
- **About sync:** About -> Active capabilities now lists avatar intensity, lip-sync sensitivity, idle sway and low-motion state; Features in this build mentions the motion and low-motion mode.
- **Files changed:** `app/src/main/assets/avatar/rig.html`, `ui/AvatarController.kt`, `data/Models.kt`, `data/SettingsRepository.kt`, `ui/SettingsViewModel.kt`, `ui/CallViewModel.kt`, `ui/SettingsScreen.kt`, `README.md`.
- **Build status:** `assembleDebug` PASS, `assembleRelease` PASS. Rig script syntax checked with `node --check`.
- **Release APK:** 12,526,999 bytes = 12.53 MB = 11.95 MiB (1,776 bytes larger than the previous audit build). versionCode 5, versionName 1.0.4. Signing v2/v3 true, same cert SHA-256.
- **ABIs/assets unchanged:** `lib/arm64-v8a/libandroidx.graphics.path.so` (10,096), `lib/armeabi-v7a/libandroidx.graphics.path.so` (7,252); 4 assets (`inaya_avatar.svg` 11,673, `rig.html` 20,790, `baseline.prof` 7,651, `baseline.profm` 377); 176 ZIP entries, 45,710,247 bytes uncompressed. `classes*.dex`: 32,447,444 / 9,429,188 / 3,070,948.
- **Runtime status:** not installed or viewed on a phone/emulator (none available here). Phone check needed for idle breathing/head nods/framing sway, both-hand speech motion, closed mouth before and between words, and Low-motion mode frame rate and look.

## Follow-up build: proactive / self-initiated conversation

Single-feature step on branch `freebuff/e897281ce2ec8384fe483a5a` (PR #2). All earlier PR #2 fixes and the push-to-record flow stay in place. The full avatar rig was not changed.

- **App-open greeting:** after a 1.5s settle delay, Inaya checks a 4-hour cross-launch cooldown and sends a short greeting/check-in without waiting for user input. The timestamp is stored in `inaya_prefs`.
- **Idle follow-up prompts:** a 1s timer checks inactivity. After the configured idle window (off / 45s / 2m / 5m; default 2m), Inaya asks one short follow-up or context-aware question from recent chat history and memories. Generated lines are checked against the recent proactive lines and the last assistant line so it does not repeat.
- **Generation:** uses the existing LLM engine with a new `PromptBuilder.proactiveSystem` instruction block (emotion tag, 1-2 short sentences, avoid list, reply language). When no LLM key exists or the call fails, a rotating local template list is used (English or Bangla based on the last language).
- **Guardrails:** max 4 proactive messages per app session; 30s minimum gap between proactive messages; never runs while recording, transcribing, listening, thinking, speaking, or while the generator is busy; user typing, recording, sending or cancelling resets the idle countdown; a guard is re-checked after generation before posting.
- **Voice and quota:** muted -> text-only. If ElevenLabs remaining quota is not above `message length + 400` reserve, ElevenLabs is skipped (`TtsManager.speak(..., allowElevenLabs = false)`); local TTS fallback still applies when enabled, otherwise the message stays text-only. Proactive speech never drains the ElevenLabs quota reserve.
- **Settings:** Settings -> Voice -> Proactive conversation card with an on/off switch and delay chips (Off / 45s / 2m / 5m). About -> Active capabilities and Features in this build show the proactive state.
- **Files changed:** `data/Models.kt` (new settings fields), `data/SettingsRepository.kt` (persist toggle, interval, greeting timestamp), `llm/PromptBuilder.kt` (proactive prompts), `voice/TtsManager.kt` (`allowElevenLabs` flag), `ui/CallViewModel.kt` (proactive scheduler, guards, generation, speech, cap/cooldown), `ui/CallScreen.kt` (typing resets idle timer), `ui/SettingsViewModel.kt` (setters), `ui/SettingsScreen.kt` (proactive controls, About sync), `README.md`.
- **Build status:** `assembleDebug` PASS, `assembleRelease` PASS.
- **Release APK:** 12,525,223 bytes = 12.53 MB = 11.94 MiB (11,887 bytes larger than the previous audit build). versionCode 5, versionName 1.0.4. Signing v2/v3 true, same cert SHA-256.
- **ABIs/assets unchanged:** `lib/arm64-v8a/libandroidx.graphics.path.so` (10,096), `lib/armeabi-v7a/libandroidx.graphics.path.so` (7,252); 4 assets (`inaya_avatar.svg` 11,673, `rig.html` 19,207, `baseline.prof` 7,680, `baseline.profm` 377); 176 ZIP entries, 45,706,045 bytes uncompressed. `classes*.dex`: 32,447,444 / 9,426,540 / 3,070,948.
- **Runtime status:** not installed or tested on a phone/emulator (none available here). Phone check needed for app-open greeting timing, idle follow-up after 45s/2m/5m, mute text-only mode, low-quota skip, and the recording/reply guards.

### 1. Push-to-Record voice messages

- Tapping the mic with a Groq key starts a recording into a local `.m4a` file. Recording does not stop on silence and does not auto-send.
- A compact bottom bar shows `Recording` / `Recording paused` and an elapsed timer (`m:ss`). It has `Pause` / `Resume`, `Send` and `Cancel` buttons. The avatar and chat stay visible.
- `Pause` calls `MediaRecorder.pause()`; `Resume` continues in the same file. Breaths and pauses do not cut the message.
- `Send` stops the recorder, shows `Transcribing…`, runs Groq Whisper (multi-key rotation) on the finished file, then sends the transcript as a user message.
- `Cancel` during recording or transcription discards the file and stops the job.
- If Groq STT fails or no Groq key exists, the existing Google speech recognizer fallback runs.
- Files changed: `ui/CallViewModel.kt` (recording timer, pause/resume, transcribing state, cancel/cleanup), `ui/CallScreen.kt` (`RecordingBar` with timer and Pause/Resume/Send/Cancel, `ProcessingBar`, disabled mic while busy).

### 2. About screen and build metadata sync

- The About tab no longer hardcodes `Version 1.0.0`. It reads `BuildConfig.VERSION_NAME` and `BuildConfig.VERSION_CODE` (1.0.4 / 5) and shows package ID and build type.
- New `Active capabilities` card is built from saved settings: configured LLM providers with key counts and models, routing mode, active STT (Groq Whisper model when a Groq key exists, otherwise Google device recognizer), and TTS (ElevenLabs key count/model/voice ID plus local TTS fallback state).
- New `Features in this build` card lists the current feature set.
- Files changed: `ui/SettingsScreen.kt`.

### Follow-up build artifact

- `assembleDebug` PASS, `assembleRelease` PASS.
- Release APK: `app/build/outputs/apk/release/app-release.apk`, 12,513,336 bytes = 12.51 MB = 11.93 MiB (7,652 bytes larger than the first v1.0.4 audit build).
- Version: versionCode `5`, versionName `1.0.4`. SDK: minSdk 24, targetSdk 35, compileSdk 35.
- Signing: v2 true, v3 true, v1 false. Cert SHA-256 unchanged: `9c2a225891efe4cf2cf150907f39aceebea960456ccede7a431e8f7fdb746b2e`.
- `lib/`: `lib/arm64-v8a/libandroidx.graphics.path.so` (10,096 bytes), `lib/armeabi-v7a/libandroidx.graphics.path.so` (7,252 bytes). No ABI dropped.
- Assets (4): `assets/avatar/inaya_avatar.svg` 11,673; `assets/avatar/rig.html` 19,207; `assets/dexopt/baseline.prof` 7,616; `assets/dexopt/baseline.profm` 378. No asset dropped.
- ZIP entries: 176, total uncompressed 45,676,762 bytes.
- `classes*.dex` uncompressed: `classes.dex` 32,447,444; `classes2.dex` 9,397,320; `classes3.dex` 3,070,948.

### Runtime test status

- Still not installed or tested on a physical phone or emulator: this build environment has no Android device and no emulator (`adb devices` shows no devices).
- The items to check on a phone: install the release APK, chat send/receive, retry button after a failed reply, Groq STT recording with Pause/Resume/Send/Cancel, Google STT fallback, ElevenLabs voice and quota fallback, avatar lip-sync/hand/blink motion, and About version/capabilities text.

## Delivery

- **Code commit:** `38a05a1cbd2c38887f5990d3baca10e55ff801ec` (`38a05a1`)
- **Branch:** `freebuff/e897281ce2ec8384fe483a5a` (base: `main`)
- **Build status:** `assembleDebug` PASS, `assembleRelease` PASS
- **Runtime status:** Not installed or tested on a device/emulator (none available in the build environment). Chat, voice, STT fallback, avatar motion and retry UI need a device check.

## Changed files (commit `38a05a1`, 13 files, +831 / -177)

| File | Change |
| --- | --- |
| `app/src/main/java/com/soriful/inaya/ui/CallScreen.kt` | Non-blocking recording bar, Groq-first mic flow, Google STT fallback, locale-aware prompt, "Thinking…" indicator, invalid bubble filter, hide "0 memories" badge, retry button |
| `app/src/main/java/com/soriful/inaya/ui/CallViewModel.kt` | Recording start/stop/transcribe, Groq STT availability, locale-bound STT, quota banner, retry state, invalid reply guard |
| `app/src/main/java/com/soriful/inaya/voice/GroqStt.kt` (new) | Groq Whisper STT with multi-key rotation and timeouts |
| `app/src/main/java/com/soriful/inaya/voice/TtsManager.kt` | Lip-sync gated on real playback start (90 ms offset), ElevenLabs quota guard (10,000 chars/month), per-key failover, local TTS fallback |
| `app/src/main/java/com/soriful/inaya/data/ProviderKey.kt` (new) | Encrypted multi-key pool data model |
| `app/src/main/java/com/soriful/inaya/data/SettingsRepository.kt` | Multi-key pools per provider and ElevenLabs, model lists per provider, Groq STT model, quota tracking, legacy key migration |
| `app/src/main/java/com/soriful/inaya/llm/LlmEngine.kt` | Failover across all enabled keys and all saved models per provider (401/403/429/timeout) |
| `app/src/main/java/com/soriful/inaya/llm/PromptBuilder.kt` | Reply language handling |
| `app/src/main/java/com/soriful/inaya/data/ChatRepository.kt` | Message loading/filter support |
| `app/src/main/java/com/soriful/inaya/ui/SettingsScreen.kt` | Key pool editors (add/toggle/remove), model list editors, Groq STT model field, key masking (`••••last4`), quota-safe voice controls |
| `app/src/main/java/com/soriful/inaya/ui/SettingsViewModel.kt` | Key pool, model list, Groq STT model and ElevenLabs pool state |
| `app/src/main/assets/avatar/rig.html` | Symmetric dual-hand idle breathing + coordinated speech micro-gestures (fixed wrong right-hand pivot), lip-sync gated by playback amplitude, mouth seam removal |
| `app/src/main/assets/avatar/inaya_avatar.svg` | Added `jaw-chin` group for jaw motion; synchronous arm/hand geometry |

Asset diff: `inaya_avatar.svg` (+9 / -12 lines), `rig.html` (+33 / -17 lines). Asset count stays **4**.

## Feature checklist

- No "null", "undefined", `{}`, `[]` chat bubbles; errors keep state and show Retry.
- All typing indicators use "Thinking…"; cleared on reply, error and timeout paths.
- STT locale follows active language (`bn-BD` / `en-US`), including Google fallback prompt.
- Voice capture uses a compact bottom bar; avatar and chat stay visible.
- Lip-sync starts only after audio playback starts; 90 ms buffer offset; amplitude stops on completion.
- Both arms/hands share a relaxed mirrored idle pose; both get speech micro-gestures.
- Mouth opens as one shape; lip lines fade fast so no static seam shows; jaw follows.
- Natural random blinks kept (with occasional double blink).
- "0 memories" badge hidden; header pills have status-bar padding and separate stage from chat panel.
- Groq Whisper is primary STT when a Groq key exists; Google SpeechRecognizer is the fallback.
- ElevenLabs budget is 10,000 chars/month; per-key failover; graceful local TTS fallback when exhausted.
- Multiple keys per provider: add, enable/disable, remove; failover on 401/403/429/timeout.
- Multiple models per provider: add/remove/select; routing covers chat (LLM), STT (Groq Whisper model) and TTS (ElevenLabs voice model).
- Keys stored in `EncryptedSharedPreferences`; no logging; UI masks keys to last 4 characters.

## Release APK audit

Artifact: `app/build/outputs/apk/release/app-release.apk`

- **Size:** 12,505,684 bytes = **12.51 MB** (decimal) = **11.93 MiB**
- **Version:** versionCode `5`, versionName `1.0.4`
- **SDK:** minSdk `24`, targetSdk `35`, compileSdk `35`
- **Signing:** v2 true, v3 true, v1 false (minSdk 24 does not require v1). Cert DN `CN=Inaya, OU=Mogdo Studio, O=Mogdo Studio, L=Dhaka, ST=Dhaka, C=BD`
- **Cert SHA-256:** `9c2a225891efe4cf2cf150907f39aceebea960456ccede7a431e8f7fdb746b2e`
- **ZIP entries:** 176 files, 45,652,577 bytes uncompressed

### `lib/` ABI folders

| Path | Entry |
| --- | --- |
| `lib/arm64-v8a/` | `libandroidx.graphics.path.so` |
| `lib/armeabi-v7a/` | `libandroidx.graphics.path.so` |

ABI filters are unchanged (`arm64-v8a`, `armeabi-v7a`). No ABI was dropped.

### `classes*.dex` summary

| File | Uncompressed bytes |
| --- | --- |
| `classes.dex` | 32,447,444 |
| `classes2.dex` | 9,373,116 |
| `classes3.dex` | 3,070,948 |

(3 dex files. Debug APK has 9 dex files and 44,295,008 bytes in `classes.dex`.)

### Assets (4)

| Asset | Bytes |
| --- | --- |
| `assets/avatar/inaya_avatar.svg` | 11,673 |
| `assets/avatar/rig.html` | 19,207 |
| `assets/dexopt/baseline.prof` | 7,635 |
| `assets/dexopt/baseline.profm` | 378 |

### Size history (18 MB → 12 MB → 11.5 MB)

- **~18 MB** = debug build (`app-debug.apk`, 17,994,581 bytes = 17.99 MB = 17.16 MiB). Debug keeps extra runtime/tooling code and 9 dex files.
- **~12 MB / ~11.5 MB** = the same release APK seen in two units: 12 MB decimal (e.g. 12.0 MB) equals about 11.5 MiB. The current release is 12.51 MB decimal / 11.93 MiB.
- The release is ~0.5 MB larger than the earlier 12 MB note because of the new Groq STT, key pool, model list, quota and avatar code added in this commit.
- No assets, ABIs or features were removed to shrink the APK. `ui-tooling` was already removed in commit `ab76f1a` (1.0.3) to drop the exported `PreviewActivity`; it was not a feature of the app.

## Build commands

```
JAVA_HOME=/tmp/tools/jdk ANDROID_HOME=/tmp/tools/sdk GRADLE_USER_HOME=/tmp/gradle \
  ./gradlew assembleDebug --no-daemon --max-workers=1 -Dorg.gradle.jvmargs="-Xmx1280m -XX:MaxMetaspaceSize=384m" -Dkotlin.daemon.jvmargs="-Xmx768m"

JAVA_HOME=/tmp/tools/jdk ANDROID_HOME=/tmp/tools/sdk GRADLE_USER_HOME=/tmp/gradle \
  ./gradlew assembleRelease --no-daemon --max-workers=1 -Dorg.gradle.jvmargs="-Xmx1400m -XX:MaxMetaspaceSize=384m" -Dkotlin.daemon.jvmargs="-Xmx768m"
```

Lower heap flags were used only because the 4 GB build sandbox killed the daemon with the default parallel settings. Project Gradle/AGP/Kotlin/SDK versions, release signing config, ABIs and version stay unchanged.
