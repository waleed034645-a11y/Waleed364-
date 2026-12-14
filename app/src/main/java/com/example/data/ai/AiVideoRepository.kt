package com.example.data.ai

import com.example.domain.model.AspectRatioOption
import com.example.domain.model.VideoCategory
import com.example.domain.model.VideoDurationOption
import com.example.domain.model.VideoLanguage

data class ScriptGenerationRequest(
    val topic: String,
    val detailedPrompt: String,
    val category: VideoCategory,
    val duration: VideoDurationOption,
    val language: VideoLanguage,
    val characterBible: String,
    val visualStyle: String,
    val sceneCount: Int = duration.defaultSceneCount
)

data class GeneratedSceneDraft(
    val sceneIndex: Int,
    val title: String,
    val narrationText: String,
    val visualPrompt: String,
    val characterNotes: String,
    val durationSeconds: Int,
    val isSampleOutput: Boolean
)

data class VisualGenerationRequest(
    val projectId: String,
    val sceneId: String,
    val sceneIndex: Int,
    val sceneTitle: String,
    val narrationText: String,
    val visualPrompt: String,
    val characterBible: String,
    val visualStyle: String,
    val category: VideoCategory,
    val aspectRatio: AspectRatioOption
)

data class GeneratedVisualResult(
    val imagePath: String,
    val isSampleOutput: Boolean
)

interface AiVideoRepository {
    val isLiveAiConnected: Boolean
    val statusNotice: String

    suspend fun generateSceneScripts(
        request: ScriptGenerationRequest
    ): Result<List<GeneratedSceneDraft>>

    suspend fun generateSceneVisual(
        request: VisualGenerationRequest
    ): Result<GeneratedVisualResult>
}
