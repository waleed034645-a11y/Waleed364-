package com.example.data.ai

import com.example.domain.model.AspectRatioOption
import com.example.domain.model.NarrationEmotion
import com.example.domain.model.VideoCategory
import com.example.domain.model.VideoDurationOption
import com.example.domain.model.VideoLanguage
import java.io.File

data class StoryGenerationRequest(
    val topic: String,
    val category: VideoCategory = VideoCategory.STORY,
    val duration: VideoDurationOption = VideoDurationOption.MIN_1,
    val language: VideoLanguage = VideoLanguage.ENGLISH,
    val isInstantTenSecond: Boolean = false
)

data class GeneratedStoryResult(
    val title: String,
    val characterBible: String,
    val visualStyle: String,
    val scenes: List<GeneratedSceneItem>
)

data class GeneratedSceneItem(
    val sceneIndex: Int,
    val title: String,
    val sceneDescription: String,
    val narrationText: String,
    val dialogueText: String,
    val visualPrompt: String,
    val characterName: String,
    val emotion: NarrationEmotion,
    val durationSeconds: Int
)

data class TtsSynthesisRequest(
    val text: String,
    val voiceName: String,
    val language: VideoLanguage,
    val emotion: NarrationEmotion,
    val speakingSpeed: Float,
    val outputFile: File
)

data class SceneImageRequest(
    val projectId: String,
    val sceneId: String,
    val sceneIndex: Int,
    val visualPrompt: String,
    val characterBible: String,
    val visualStyle: String,
    val aspectRatio: AspectRatioOption
)

interface AiVideoRepository {
    suspend fun generateStoryAndScenes(
        request: StoryGenerationRequest,
        onStreamProgress: (String) -> Unit = {}
    ): Result<GeneratedStoryResult>

    suspend fun synthesizeGeminiSpeech(
        request: TtsSynthesisRequest,
        onChunkProgress: (currentChunk: Int, totalChunks: Int) -> Unit = { _, _ -> }
    ): Result<File>

    suspend fun generateSceneImage(
        request: SceneImageRequest
    ): Result<File>
}
