# Waleed AI Video Maker (Android)

Scene-based long-form Android video creation studio supporting **1 to 30-minute** projects, **8 categories** (Islamic, Cartoon, Horror, Funny, Educational, Story, Gaming, General), **Urdu / Roman Urdu / Hindi / English**, **9:16 / 16:9 / 1:1** aspect ratios, character consistency locks, device Text-to-Speech narration, manual photo/audio workflows, resumable Room persistence, and real on-device **MediaCodec + MediaMuxer MP4** export.

## AI & Service Status

- **Firebase AI Logic (Gemini & Image Generation):** Firebase setup was declined during project setup, so all AI script and image calls are routed cleanly through `AiVideoRepository` (`PlaceholderAiVideoRepository`), returning clearly labeled sample outputs and displaying an in-app notice. No client-side API keys are embedded.
- **To Connect Live Gemini AI:** Enable Firebase (`ai_logic`) in AI Studio and swap `PlaceholderAiVideoRepository` for a `Firebase.ai` implementation with App Check.
- **100% Free On-Device Features Included:**
  - Full Manual Scene Script Editor
  - Zero-permission Android Photo Picker (`PickVisualMedia`) & custom Storyboard Card Renderer
  - Android `TextToSpeech` voice synthesis (`synthesizeToFile` WAV narration) & custom audio import (`OpenDocument`)
  - Real `MediaCodec` (H.264 + AAC) + `EGL14` + `MediaMuxer` MP4 assembler & `MediaStore` Movies gallery saver

## Building Debug & Signed Release APKs

### 1. Debug APK
```bash
./gradlew assembleDebug
```
Output: `app/build/outputs/apk/debug/app-debug.apk`

### 2. Generate an Upload Keystore (for Signed APK / Play Store)
```bash
keytool -genkey -v -keystore my-upload-key.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload
```

### 3. Build a Signed Release APK or AAB
Set signing environment variables (or configure them in AI Studio Secrets) without committing credentials:
```bash
export KEYSTORE_PATH="./my-upload-key.jks"
export STORE_PASSWORD="your-store-password"
export KEY_PASSWORD="your-key-password"
./gradlew assembleRelease
./gradlew bundleRelease
```
Outputs:
- Signed APK: `app/build/outputs/apk/release/app-release.apk`
- Signed App Bundle: `app/build/outputs/bundle/release/app-release.aab`
