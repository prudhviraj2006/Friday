<p align="center">
  <img src="docs/friday_logo.png" alt="Friday Logo" width="120" />
</p>

# Friday — Native Android Voice Assistant

A native Android voice assistant built in **Kotlin** and **Jetpack Compose (Material 3)** with a deep-black, electric-blue & violet UI.

## Download APK
- Prebuilt debug APK: [`releases/Friday-debug.apk`](releases/Friday-debug.apk) (`minSdk 26`, `targetSdk 35`)

## Features
1. **"Hey Friday" Wake Word Foreground Service** — Picovoice Porcupine running in a `microphone` foreground service with a persistent notification and one-tap **Stop** button.
2. **Speech Recognition & Spoken Replies** — Backup 72dp Mic button, Android `SpeechRecognizer` with live partial transcripts, and English `TextToSpeech` replies.
3. **Open Any Installed App by Name** — Fuzzy app matching via `PackageManager`.
4. **Alarms, Timers & Flashlight** — Set alarms/timers via `AlarmClock` intents and toggle the rear camera flashlight.
5. **Call Contacts by Name** — Looks up contacts and requires confirmation before dialing.
6. **Draft SMS & WhatsApp Messages** — Previews drafts in a frosted-glass confirmation card before sending/opening.
7. **AI Chat (Bring Your Own Key)** — Supports Google Gemini, OpenAI / compatible endpoints, and Anthropic Claude, with your API key encrypted via `AndroidKeyStore` (`AES/GCM/NoPadding`).
8. **Accessibility Service App Control** — Tap, scroll, type, go back, and go home in other apps strictly on your explicit command.

## Safety Rules
- Confirms before calling, sending messages, deleting, or paying.
- Acts in other apps only on explicit command.
- Never hardcodes API keys (encrypted at rest in `AndroidKeyStore`).
- Never bypasses the lock screen or stores your PIN.

## Build from Source
1. Open `f:\Friday` in Android Studio (or set `sdk.dir` in `local.properties`).
2. Run `./gradlew assembleDebug` (or `gradle assembleDebug`).
