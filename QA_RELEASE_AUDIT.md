# Inaya Android — QA Build Audit (v1.0.4, versionCode 5)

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
