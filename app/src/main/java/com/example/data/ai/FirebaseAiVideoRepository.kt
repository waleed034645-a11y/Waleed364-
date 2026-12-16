package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.example.domain.model.AspectRatioOption
import com.example.domain.model.GeminiTtsVoiceCatalog
import com.example.domain.model.NarrationEmotion
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.example.media.AudioPcmUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

private const val TAG = "FirebaseAiVideoRepo"
private const val PRIMARY_TEXT_TIMEOUT_MS = 25_000L
private const val FALLBACK_TEXT_TIMEOUT_MS = 35_000L
private const val TTS_CHUNK_TIMEOUT_MS = 45_000L
private const val IMAGE_GEN_TIMEOUT_MS = 60_000L
private const val TTS_OUTPUT_SAMPLE_RATE = 24_000

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class FirebaseAiVideoRepository(
    private val context: Context
) : AiVideoRepository {

    private val storySchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string("Short engaging title for the video story"),
            "characterBible" to Schema.string("Detailed consistent visual appearance of every main character across all scenes (age, clothing, colors, facial traits, props)"),
            "visualStyle" to Schema.string("Consistent art direction, lighting, color grading, and camera mood across all scenes"),
            "scenes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string("Short scene title"),
                        "sceneDescription" to Schema.string("What happens visually in this scene"),
                        "narration" to Schema.string("Voiceover narration in the requested language"),
                        "dialogue" to Schema.string("Character spoken dialogue in the requested language, or empty string if narration only"),
                        "characterName" to Schema.string("Primary speaker or character name for voice assignment (e.g., Narrator, Zara, Omar)"),
                        "emotion" to Schema.enumeration(
                            values = listOf(
                                "Warm Storytelling",
                                "Calm & Reflective",
                                "Dramatic",
                                "Suspenseful",
                                "Energetic",
                                "Clear Neutral"
                            ),
                            description = "Vocal delivery mood for this scene"
                        ),
                        "visualPrompt" to Schema.string("Detailed English image-generation prompt incorporating exact character appearance from characterBible and visualStyle"),
                        "durationSeconds" to Schema.integer("Estimated duration of this scene in seconds")
                    )
                ),
                description = "Ordered list of scenes covering the requested total video duration"
            )
        )
    )

    private fun storyConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = storySchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryStoryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = storyConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackStoryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = storyConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runStoryWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TEXT_TIMEOUT_MS) { block(primaryStoryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary story model timed out; falling back to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary story model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TEXT_TIMEOUT_MS) { block(fallbackStoryModel) }
    }

    override suspend fun generateStoryAndScenes(
        request: StoryGenerationRequest,
        onStreamProgress: (String) -> Unit
    ): Result<GeneratedStoryResult> = try {
        val totalSeconds = if (request.isInstantTenSecond) 10 else request.duration.minutes * 60
        val targetScenes = if (request.isInstantTenSecond) 2 else request.duration.defaultSceneCount
        val avgSec = if (request.isInstantTenSecond) 5 else (totalSeconds / targetScenes).coerceAtLeast(10)

        val prompt = """
            Create a complete, engaging video story and scene-by-scene production script for:
            Topic / Prompt: ${request.topic}
            Genre / Category: ${request.category.displayName} (${request.category.promptHint})
            Target Total Duration: ${if (request.isInstantTenSecond) "10 seconds (2 quick 5-second cinematic clips)" else "${request.duration.minutes} minutes ($totalSeconds seconds)"}
            Recommended Scene Count: $targetScenes scenes (average ~$avgSec seconds each; distribute durations so total approximates $totalSeconds seconds)
            Output Language for narration and dialogue: ${request.language.displayName} (${request.language.nativeLabel})

            Strict requirements:
            1. Define a clear `characterBible` describing every recurring character's exact clothing, age, hair/beard/hijab, colors, and props.
            2. Define a cohesive `visualStyle` matching the ${request.category.displayName} category (lighting, art medium, color palette, lens mood).
            3. Every scene's `visualPrompt` MUST be written in English and repeat the exact character appearance from `characterBible` plus `visualStyle` so visual consistency holds across all scenes.
            4. Write natural, expressive `narration` and `dialogue` in ${request.language.displayName}. If Roman Urdu, use authentic conversational Roman Urdu script. If Urdu, use proper Urdu script. If Hindi, use Devanagari Hindi script. Keep lines punchy enough to fit each scene's duration.
            5. Keep each scene's `characterName` consistent across scenes so voices stay matched to characters.
        """.trimIndent()

        val jsonText = runStoryWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onStreamProgress("Drafting story & scenes (${buffer.length} chars)...")
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            Result.failure(IllegalStateException("Gemini returned an empty story response."))
        } else {
            val parsed = parseStoryJson(jsonText, avgSec)
            Result.success(parsed)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: TimeoutCancellationException) {
        Log.e(TAG, "Story generation timed out", e)
        Result.failure(IllegalStateException("Gemini story generation timed out. Check your connection and retry."))
    } catch (e: Exception) {
        Log.e(TAG, "Story generation failed", e)
        Result.failure(e)
    }

    private fun parseStoryJson(jsonString: String, defaultDurationSec: Int): GeneratedStoryResult {
        val root = JSONObject(jsonString)
        val title = root.optString("title", "AI Video Story").ifBlank { "AI Video Story" }
        val characterBible = root.optString("characterBible", "")
        val visualStyle = root.optString("visualStyle", "")
        val scenesArray = root.getJSONArray("scenes")

        val scenes = (0 until scenesArray.length()).map { idx ->
            val obj = scenesArray.getJSONObject(idx)
            val emotionRaw = obj.optString("emotion", NarrationEmotion.STORYTELLING.displayName)
            val emotion = NarrationEmotion.entries.firstOrNull {
                it.displayName.equals(emotionRaw, ignoreCase = true)
            } ?: NarrationEmotion.STORYTELLING

            GeneratedSceneItem(
                sceneIndex = idx,
                title = obj.optString("title", "Scene ${idx + 1}").ifBlank { "Scene ${idx + 1}" },
                sceneDescription = obj.optString("sceneDescription", ""),
                narrationText = obj.optString("narration", ""),
                dialogueText = obj.optString("dialogue", ""),
                visualPrompt = obj.optString("visualPrompt", ""),
                characterName = obj.optString("characterName", "Narrator").ifBlank { "Narrator" },
                emotion = emotion,
                durationSeconds = obj.optInt("durationSeconds", defaultDurationSec).coerceIn(5, 180)
            )
        }

        if (scenes.isEmpty()) {
            error("Gemini returned zero scenes.")
        }

        return GeneratedStoryResult(
            title = title,
            characterBible = characterBible,
            visualStyle = visualStyle,
            scenes = scenes
        )
    }

    @OptIn(PublicPreviewAPI::class)
    override suspend fun synthesizeGeminiSpeech(
        request: TtsSynthesisRequest,
        onChunkProgress: (currentChunk: Int, totalChunks: Int) -> Unit
    ): Result<File> = try {
        val cleanText = request.text.trim()
        require(cleanText.isNotEmpty()) { "Narration text cannot be empty." }

        val resolvedVoice = GeminiTtsVoiceCatalog.findByName(request.voiceName).name
        val ttsModel = Firebase.ai.generativeModel(
            modelName = "gemini-3.1-flash-tts-preview",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.AUDIO)
                speechConfig = SpeechConfig(voice = Voice(resolvedVoice))
            }
        )

        val chunks = AudioPcmUtils.splitNarrationIntoChunks(cleanText, maxChunkChars = 420)
        val combinedPcm = ArrayList<Short>(chunks.size * TTS_OUTPUT_SAMPLE_RATE * 6)

        val paceInstruction = when {
            request.speakingSpeed <= 0.85f -> "slow, deliberate pace"
            request.speakingSpeed >= 1.15f -> "brisk, energetic pace"
            else -> "natural steady pace"
        }

        chunks.forEachIndexed { idx, chunkText ->
            currentCoroutineContext().ensureActive()
            onChunkProgress(idx + 1, chunks.size)

            val prompt = "Read the following ${request.language.displayName} lines aloud in a " +
                "${request.emotion.directionHint} at a $paceInstruction. " +
                "Speak only the provided text cleanly:\n\n$chunkText"

            val response = try {
                withTimeout(TTS_CHUNK_TIMEOUT_MS) {
                    ttsModel.generateContent(prompt)
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                delay(1_200L)
                withTimeout(TTS_CHUNK_TIMEOUT_MS) {
                    ttsModel.generateContent(prompt)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientFailure(e)) throw e
                delay(1_500L)
                withTimeout(TTS_CHUNK_TIMEOUT_MS) {
                    ttsModel.generateContent(prompt)
                }
            }

            val audioPart = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<InlineDataPart>()
                ?.firstOrNull { it.mimeType.startsWith("audio/", ignoreCase = true) }
                ?: error("Gemini TTS did not return an audio stream for chunk ${idx + 1}/${chunks.size}.")

            val pcm = withContext(Dispatchers.IO) {
                AudioPcmUtils.decodeAudioBytesToMonoPcm(
                    bytes = audioPart.inlineData,
                    mimeType = audioPart.mimeType,
                    targetRate = TTS_OUTPUT_SAMPLE_RATE
                )
            }
            if (pcm.isEmpty()) {
                error("Decoded audio chunk ${idx + 1} was empty (mime=${audioPart.mimeType}).")
            }
            for (sample in pcm) {
                combinedPcm.add(sample)
            }
            // Insert subtle 180ms breath pause between joined chunks
            if (idx < chunks.lastIndex) {
                repeat((TTS_OUTPUT_SAMPLE_RATE * 0.18).toInt()) { combinedPcm.add(0) }
            }
        }

        val finalArray = ShortArray(combinedPcm.size) { combinedPcm[it] }
        withContext(Dispatchers.IO) {
            AudioPcmUtils.writeMonoWav(finalArray, TTS_OUTPUT_SAMPLE_RATE, request.outputFile)
        }
        Result.success(request.outputFile)
    } catch (e: CancellationException) {
        throw e
    } catch (e: TimeoutCancellationException) {
        Log.e(TAG, "Gemini TTS timed out", e)
        Result.failure(IllegalStateException("Gemini TTS timed out while synthesizing audio."))
    } catch (e: Exception) {
        Log.e(TAG, "Gemini TTS failed", e)
        Result.failure(e)
    }

    override suspend fun generateSceneImage(
        request: SceneImageRequest
    ): Result<File> = try {
        val sdkAspect = when (request.aspectRatio) {
            AspectRatioOption.PORTRAIT_9_16 -> AspectRatio.PORTRAIT_9x16
            AspectRatioOption.LANDSCAPE_16_9 -> AspectRatio.LANDSCAPE_16x9
        }

        val imageModel = Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(sdkAspect)
                    .setImageSize(ImageSize.SIZE_1K)
                    .build()
            }
        )

        val fullPrompt = buildString {
            append(request.visualPrompt.trim())
            if (request.characterBible.isNotBlank()) {
                append("\nCharacter consistency: ").append(request.characterBible.trim())
            }
            if (request.visualStyle.isNotBlank()) {
                append("\nVisual style: ").append(request.visualStyle.trim())
            }
            append("\nNo text overlays or watermarks inside the artwork.")
        }

        val response = withTimeout(IMAGE_GEN_TIMEOUT_MS) {
            imageModel.generateContent(fullPrompt)
        }

        val parts = response.candidates.firstOrNull()?.content?.parts.orEmpty()
        val bitmap = parts.filterIsInstance<ImagePart>().firstOrNull()?.image
            ?: parts.filterIsInstance<InlineDataPart>()
                .firstOrNull { it.mimeType.startsWith("image/", ignoreCase = true) }
                ?.let { BitmapFactory.decodeByteArray(it.inlineData, 0, it.inlineData.size) }
            ?: error("Image model did not return an image. Check Firebase Blaze plan or quota.")

        val dir = File(context.filesDir, "scenes/${request.projectId}").apply { mkdirs() }
        val outputFile = File(dir, "ai_img_${request.sceneIndex}_${request.sceneId}.png")
        withContext(Dispatchers.IO) {
            FileOutputStream(outputFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 94, out)
            }
        }
        Result.success(outputFile)
    } catch (e: CancellationException) {
        throw e
    } catch (e: TimeoutCancellationException) {
        Log.e(TAG, "Scene image generation timed out", e)
        Result.failure(IllegalStateException("Image generation timed out after 60s. Retry or import your own image."))
    } catch (e: Exception) {
        Log.e(TAG, "Scene image generation failed", e)
        Result.failure(e)
    }
}
