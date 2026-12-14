package com.example.data.ai

import android.content.Context
import com.example.domain.model.VideoLanguage
import com.example.media.StoryboardCardRenderer
import kotlinx.coroutines.delay
import java.io.File

/**
 * Sample-only fallback repository used when Firebase AI Logic is not enabled.
 * All outputs are explicitly labeled as sample previews and never masquerade as live Gemini responses.
 */
class PlaceholderAiVideoRepository(
    private val context: Context
) : AiVideoRepository {

    override val isLiveAiConnected: Boolean = false

    override val statusNotice: String =
        "Firebase AI Logic is not enabled. AI outputs below are clearly labeled sample previews. " +
            "You can edit every scene manually, pick custom images/audio, or enable Firebase to connect Gemini."

    override suspend fun generateSceneScripts(
        request: ScriptGenerationRequest
    ): Result<List<GeneratedSceneDraft>> = runCatching {
        delay(250)
        val totalSeconds = request.duration.minutes * 60
        val count = request.sceneCount.coerceIn(1, 40)
        val baseDuration = (totalSeconds / count).coerceAtLeast(8)
        val remainder = totalSeconds - (baseDuration * count)

        val consistencyBible = request.characterBible.ifBlank {
            "Main narrator/protagonist consistent across all scenes in ${request.category.displayName} setting"
        }
        val styleLock = request.visualStyle.ifBlank { request.category.defaultVisualTone }

        List(count) { index ->
            val sceneNum = index + 1
            val duration = baseDuration + if (index < remainder) 1 else 0
            val phaseLabel = when {
                index == 0 -> "Opening Hook"
                index == count - 1 -> "Closing Reflection"
                index < count / 3 -> "Context & Setup"
                index < (count * 2) / 3 -> "Core Story Development"
                else -> "Climax & Key Takeaway"
            }

            val narration = buildSampleNarration(
                language = request.language,
                topic = request.topic,
                categoryName = request.category.displayName,
                sceneNumber = sceneNum,
                totalScenes = count,
                phaseLabel = phaseLabel,
                detailHint = request.detailedPrompt
            )

            GeneratedSceneDraft(
                sceneIndex = index,
                title = "[Sample] Scene $sceneNum: $phaseLabel",
                narrationText = narration,
                visualPrompt = "[Sample Visual Prompt] ${request.topic} — $phaseLabel. " +
                    "Character Lock: $consistencyBible. Style Lock: $styleLock.",
                characterNotes = consistencyBible,
                durationSeconds = duration,
                isSampleOutput = true
            )
        }
    }

    override suspend fun generateSceneVisual(
        request: VisualGenerationRequest
    ): Result<GeneratedVisualResult> = runCatching {
        delay(180)
        val dir = File(context.filesDir, "scenes/${request.projectId}").apply { mkdirs() }
        val outputFile = File(dir, "scene_${request.sceneIndex}_${request.sceneId}.png")

        StoryboardCardRenderer.renderSceneCard(
            outputFile = outputFile,
            sceneNumber = request.sceneIndex + 1,
            title = request.sceneTitle,
            narrationExcerpt = request.narrationText,
            characterNotes = request.characterBible.ifBlank { "Consistent Cast" },
            visualStyle = request.visualStyle.ifBlank { request.category.defaultVisualTone },
            category = request.category,
            aspectRatio = request.aspectRatio,
            isSampleWatermark = true
        )

        GeneratedVisualResult(
            imagePath = outputFile.absolutePath,
            isSampleOutput = true
        )
    }

    private fun buildSampleNarration(
        language: VideoLanguage,
        topic: String,
        categoryName: String,
        sceneNumber: Int,
        totalScenes: Int,
        phaseLabel: String,
        detailHint: String
    ): String {
        val hintClause = if (detailHint.isNotBlank()) " (${detailHint.take(90)})" else ""
        return when (language) {
            VideoLanguage.ENGLISH ->
                "[Sample Script — Firebase Needed] Scene $sceneNumber of $totalScenes ($phaseLabel): " +
                    "Welcome to this $categoryName segment on $topic$hintClause. Edit this narration or connect Firebase Gemini for full AI scripting."

            VideoLanguage.ROMAN_URDU ->
                "[Sample Script — Firebase Needed] Scene $sceneNumber/$totalScenes ($phaseLabel): " +
                    "Aaj hum $topic ke baare mein baat kar rahe hain$hintClause. Mukammal AI script ke liye Firebase Gemini enable karein ya yahan khud edit karein."

            VideoLanguage.URDU ->
                "[Sample Script — Firebase Needed] منظر $sceneNumber از $totalScenes: " +
                    "آج ہم $topic کے موضوع پر گفتگو کر رہے ہیں۔ مکمل اے آئی اسکرپٹ کے لیے فائربیس جیمنائی فعال کریں یا دستی طور پر ترمیم کریں۔"

            VideoLanguage.HINDI ->
                "[Sample Script — Firebase Needed] दृश्य $sceneNumber / $totalScenes: " +
                    "आज हम $topic के विषय पर चर्चा कर रहे हैं। पूर्ण AI स्क्रिप्ट के लिए Firebase Gemini सक्रिय करें या इसे मैन्युअल रूप से संपादित करें।"
        }
    }
}
