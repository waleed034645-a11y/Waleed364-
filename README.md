# Waleed AI Video Maker (Android)

Native Kotlin + Jetpack Compose Android video creation application powered by **Firebase AI Logic (Gemini)**, **Firebase App Check**, **Room** local persistence for resumable jobs, and on-device **MediaCodec (H.264 + AAC) + EGL14 + MediaMuxer** 720p MP4 rendering.

## Core Features

1. **Home Screen**
   - Topic / prompt input
   - Duration options: `1, 5, 10, 15, 20, 30` minutes
   - Languages: `Urdu`, `Roman Urdu`, `Hindi`, `English`
   - Aspect ratios: `9:16` (720×1280) and `16:9` (1280×720)
   - Resumable list of locally saved unfinished and completed projects

2. **AI Story Engine (`StoryStudioScreen`)**
   - Uses Firebase AI Logic (`gemini-4-hydrogen` with automatic failover to `gemini-3.5-flash-lite`)
   - Generates structured story, character consistency bible, visual style, dialogue, narration, and scene descriptions
   - Editable scene scripts with persistent Room checkpoints

3. **Real AI Voice Generator (`VoiceSelectionScreen`)**
   - Uses Gemini Text-to-Speech (`gemini-3.1-flash-tts-preview`) via Firebase AI Logic
   - Exposes all 30 built-in Gemini voices with Male-style / Female-style descriptions and live preview playback
   - Supports per-character voice assignment, language, speaking speed, tone/emotion, and automatic chunked synthesis for long narrations saved locally as WAV files

4. **Video Creation Engine (`VideoExportScreen`)**
   - Generates scene visuals via `gemini-nano-banana-2.1` or lets users import photos via the zero-permission Android Photo Picker (`PickVisualMedia`)
   - Renders 720p MP4 videos with pan/zoom motion, crossfade transitions, optional background music, and optional subtitles
   - Includes in-app video preview, `Save to Phone` (`Movies/WaleedAIVideoMaker` via `MediaStore`), and `Share MP4` (`FileProvider`)

5. **Free AI Policy & Security**
   - Prioritizes Gemini free-tier models, never enables paid billing automatically, and never calls paid Veo models
   - Uses Firebase App Check (`DebugAppCheckProviderFactory` in debug, `RecaptchaAppCheckProviderFactory` in release)
   - Includes Firebase Cloud Functions backend files (`/firebase.json`, `/functions/index.js`) using Google Secret Manager (`defineSecret("GEMINI_API_KEY")`) with zero hardcoded keys in Android source code

## Building Debug & Release APKs

```bash
./gradlew assembleDebug
./gradlew :app:testDebugUnitTest
```
