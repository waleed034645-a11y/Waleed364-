# Waleed AI Video Maker (Android)

Native Kotlin + Jetpack Compose Android video creation application powered by **Firebase AI Logic (Gemini)**, **Firebase App Check**, **Firebase Cloud Functions**, **Room** local persistence for resumable jobs, and on-device **MediaCodec (H.264 + AAC) + EGL14 (OES + 2D) + MediaMuxer** 720p MP4 stitching & rendering.

## Core Features

1. **Home Screen & Instant 10-Second AI Video**
   - Topic / story prompt input
   - Categories: `Cartoon`, `Islamic`, `Horror`, `Funny`, `Story`, `Educational`, `Gaming`
   - Durations: `1, 5, 10, 15, 20, 30` minutes plus dedicated **Generate 10-Second Video** instant workflow
   - Languages: `Urdu`, `Roman Urdu`, `Hindi`, `English`
   - Aspect ratios: `9:16` (720×1280) and `16:9` (1280×720)
   - Dynamic video model discovery status banner (honestly displays `"Free video generation is currently unavailable"` unless an eligible free-tier video model is active)
   - Resumable list of locally saved unfinished and completed projects

2. **AI Story Engine & Scene Queue (`StoryStudioScreen`)**
   - Uses Firebase AI Logic (`gemini-4-hydrogen` with automatic failover to `gemini-3.5-flash-lite`)
   - Generates structured story, character consistency bible, visual style, dialogue, narration, and scene descriptions
   - Supports **Text-to-Video** and **Image-to-Video** scene modes, sequential last-frame continuity (`MediaMetadataRetriever`), operation polling/resume, reference image generation/Photo Picker import, and per-scene SFX import

3. **Real AI Voice Generator & Multi-Track Mixer (`VoiceSelectionScreen`)**
   - Uses Gemini Text-to-Speech (`gemini-3.1-flash-tts-preview`) via Firebase AI Logic
   - All 30 built-in Gemini voices with Male-style / Female-style descriptions and live preview playback
   - Separate character & narrator voice assignment, separate narration & dialogue WAV files, language, speaking speed, emotion, and per-track **volume + mute** controls for Dialogue, Narration, Music, and Ambience/SFX

4. **MP4 Stitching & Export (`VideoExportScreen`)**
   - Combines multi-clip AI MP4s via `SurfaceTexture` + `MediaCodec` + OpenGL ES 2.0 + 5-track AAC audio mixing
   - Enforces explicit user consent (`Consent to Image-Motion Fallback`) before rendering image-based scenes if free AI video clips are unavailable
   - In-app preview (`VideoView`), `Save MP4` (`Movies/WaleedAIVideoMaker` via `MediaStore`), notification alert when finished, and `Share MP4` (`FileProvider`)

5. **Free-Tier Policy & Security**
   - Dynamically checks available video models via `discoverVideoModels` Cloud Function; never enables paid billing automatically or calls paid Veo models silently
   - Secures backend endpoints (`discoverVideoModels`, `startVideoGenerationJob`, `pollVideoGenerationJob`, `downloadVideoAsset`) with Firebase App Check (`X-Firebase-AppCheck`) and `defineSecret("GEMINI_API_KEY")` server-side
   - Zero hardcoded API keys in Android source code

## Building & Testing

```bash
./gradlew assembleDebug
./gradlew :app:testDebugUnitTest
node -c functions/index.js
```
