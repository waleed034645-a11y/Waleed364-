package com.example.media

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.domain.model.TtsVoiceInfo
import com.example.domain.model.VideoLanguage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class TtsNarrationEngine(private val context: Context) {

    private val mutex = Mutex()
    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private val pendingUtterances = ConcurrentHashMap<String, CompletableDeferred<Result<Unit>>>()

    private suspend fun ensureTts(): TextToSpeech = mutex.withLock {
        val existing = tts
        if (existing != null && isInitialized) return existing

        val ready = CompletableDeferred<Int>()
        val created = withContext(Dispatchers.Main) {
            TextToSpeech(context.applicationContext) { status ->
                if (!ready.isCompleted) ready.complete(status)
            }
        }
        val status = withTimeout(10_000L) { ready.await() }
        if (status != TextToSpeech.SUCCESS) {
            created.shutdown()
            error("Android Text-to-Speech engine failed to initialize (status=$status).")
        }

        created.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                if (utteranceId != null) {
                    pendingUtterances.remove(utteranceId)?.complete(Result.success(Unit))
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (utteranceId != null) {
                    pendingUtterances.remove(utteranceId)
                        ?.complete(Result.failure(IllegalStateException("TTS synthesis failed.")))
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId != null) {
                    pendingUtterances.remove(utteranceId)
                        ?.complete(Result.failure(IllegalStateException("TTS error code: $errorCode")))
                }
            }
        })

        tts = created
        isInitialized = true
        return created
    }

    suspend fun getVoicesForLanguage(language: VideoLanguage): List<TtsVoiceInfo> = runCatching {
        val engine = ensureTts()
        val voices: Set<Voice> = engine.voices.orEmpty()
        val targetLocale = Locale.forLanguageTag(language.bcp47Tag)
        val matched = voices.filter { voice ->
            voice.locale.language.equals(targetLocale.language, ignoreCase = true)
        }
        val list = if (matched.isNotEmpty()) matched else voices.toList()
        list.sortedBy { it.name }.take(12).map { voice ->
            TtsVoiceInfo(
                name = voice.name,
                localeTag = voice.locale.toLanguageTag(),
                isNetworkConnectionRequired = voice.isNetworkConnectionRequired
            )
        }
    }.getOrDefault(emptyList())

    suspend fun previewSpeech(
        text: String,
        language: VideoLanguage,
        voiceName: String,
        speechRate: Float,
        speechPitch: Float
    ): Result<Unit> = runCatching {
        val engine = ensureTts()
        configureEngine(engine, language, voiceName, speechRate, speechPitch)
        val utteranceId = "preview_${UUID.randomUUID()}"
        val params = Bundle()
        engine.speak(text.ifBlank { "Sample voice preview from Waleed AI Video Maker." }, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        Unit
    }

    fun stopPreview() {
        tts?.stop()
    }

    suspend fun synthesizeSceneToWav(
        text: String,
        language: VideoLanguage,
        voiceName: String,
        speechRate: Float,
        speechPitch: Float,
        outputFile: File
    ): Result<File> = runCatching {
        val cleanText = text.trim()
        require(cleanText.isNotEmpty()) { "Scene narration text cannot be empty." }

        val engine = ensureTts()
        configureEngine(engine, language, voiceName, speechRate, speechPitch)

        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val utteranceId = "synth_${UUID.randomUUID()}"
        val deferred = CompletableDeferred<Result<Unit>>()
        pendingUtterances[utteranceId] = deferred

        val params = Bundle()
        val enqueueResult = engine.synthesizeToFile(cleanText, params, outputFile, utteranceId)
        if (enqueueResult != TextToSpeech.SUCCESS) {
            pendingUtterances.remove(utteranceId)
            error("Unable to queue TTS audio synthesis (code=$enqueueResult).")
        }

        val outcome = withTimeout(45_000L) { deferred.await() }
        outcome.getOrThrow()

        if (!outputFile.exists() || outputFile.length() < 128L) {
            error("TTS did not produce a valid audio file for ${language.displayName}.")
        }
        outputFile
    }

    fun importAudioFromUri(
        sourceUri: Uri,
        outputFile: File
    ): Result<File> = runCatching {
        outputFile.parentFile?.mkdirs()
        context.contentResolver.openInputStream(sourceUri)?.use { input ->
            FileOutputStream(outputFile).use { output ->
                input.copyTo(output)
            }
        } ?: error("Cannot read selected audio file.")
        if (!outputFile.exists() || outputFile.length() == 0L) {
            error("Imported audio file is empty.")
        }
        outputFile
    }

    private fun configureEngine(
        engine: TextToSpeech,
        language: VideoLanguage,
        voiceName: String,
        speechRate: Float,
        speechPitch: Float
    ) {
        val desiredLocale = Locale.forLanguageTag(language.bcp47Tag)
        val availability = engine.isLanguageAvailable(desiredLocale)
        if (availability >= TextToSpeech.LANG_AVAILABLE) {
            engine.language = desiredLocale
        } else {
            // Roman Urdu or devices missing ur-PK fall back gracefully to en-IN / en-US
            val fallbackLocale = if (language == VideoLanguage.ROMAN_URDU) Locale("en", "IN") else Locale.US
            engine.language = fallbackLocale
        }

        if (voiceName.isNotBlank()) {
            engine.voices?.firstOrNull { it.name == voiceName }?.let { chosen ->
                engine.voice = chosen
            }
        }
        engine.setSpeechRate(speechRate.coerceIn(0.6f, 1.5f))
        engine.setPitch(speechPitch.coerceIn(0.7f, 1.4f))
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        isInitialized = false
    }
}
