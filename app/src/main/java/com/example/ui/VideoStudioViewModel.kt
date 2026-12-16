package com.example.ui

import android.app.Application
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiVideoRepository
import com.example.data.ai.FirebaseAiVideoRepository
import com.example.data.ai.SceneImageRequest
import com.example.data.ai.StoryGenerationRequest
import com.example.data.ai.TtsSynthesisRequest
import com.example.data.local.AppDatabase
import com.example.data.local.ProjectRepository
import com.example.data.local.SceneEntity
import com.example.data.local.VideoProjectEntity
import com.example.data.local.VideoProjectWithScenes
import com.example.domain.model.AspectRatioOption
import com.example.domain.model.AssetStatus
import com.example.domain.model.GeminiTtsVoiceCatalog
import com.example.domain.model.NarrationEmotion
import com.example.domain.model.ProjectStatus
import com.example.domain.model.VideoDurationOption
import com.example.domain.model.VideoLanguage
import com.example.media.AudioPcmUtils
import com.example.media.Mp4ExportProgress
import com.example.media.Mp4VideoExporter
import com.example.media.StoryboardCardRenderer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private const val TAG = "VideoStudioViewModel"

sealed interface AppScreen {
    data object Home : AppScreen
    data class StoryStudio(val projectId: String) : AppScreen
    data class VoiceSelection(val projectId: String) : AppScreen
    data class VideoCreation(val projectId: String) : AppScreen
}

data class HomePromptState(
    val prompt: String = "",
    val duration: VideoDurationOption = VideoDurationOption.MIN_1,
    val language: VideoLanguage = VideoLanguage.ENGLISH,
    val aspectRatio: AspectRatioOption = AspectRatioOption.PORTRAIT_9_16
)

data class BatchJobState(
    val projectId: String? = null,
    val isRunning: Boolean = false,
    val currentSceneIndex: Int = 0,
    val totalScenes: Int = 0,
    val statusText: String = "",
    val progress: Float = 0f
)

data class ExportJobState(
    val projectId: String? = null,
    val isExporting: Boolean = false,
    val progress: Mp4ExportProgress? = null,
    val warningMessage: String? = null
)

data class StudioUiState(
    val screen: AppScreen = AppScreen.Home,
    val homeForm: HomePromptState = HomePromptState(),
    val isGeneratingStory: Boolean = false,
    val storyStreamStatus: String = "",
    val batchJob: BatchJobState = BatchJobState(),
    val exportJob: ExportJobState = ExportJobState(),
    val previewingVoiceName: String? = null,
    val playingSceneAudioId: String? = null,
    val activeSceneTaskId: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class VideoStudioViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val projectRepository = ProjectRepository(AppDatabase.getInstance(appContext).videoProjectDao())
    private val aiRepository: AiVideoRepository = FirebaseAiVideoRepository(appContext)

    val projects: StateFlow<List<VideoProjectWithScenes>> =
        projectRepository.observeAllProjects()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList()
            )

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private var batchCoroutineJob: Job? = null
    private var exportCoroutineJob: Job? = null
    private var audioPlayer: MediaPlayer? = null

    fun updateHomeForm(transform: (HomePromptState) -> HomePromptState) {
        _uiState.update { it.copy(homeForm = transform(it.homeForm), errorMessage = null) }
    }

    fun openStoryStudio(projectId: String) {
        stopAudioPlayback()
        _uiState.update {
            it.copy(
                screen = AppScreen.StoryStudio(projectId),
                statusMessage = null,
                errorMessage = null
            )
        }
    }

    fun openVoiceSelection(projectId: String) {
        stopAudioPlayback()
        _uiState.update {
            it.copy(
                screen = AppScreen.VoiceSelection(projectId),
                statusMessage = null,
                errorMessage = null
            )
        }
    }

    fun openVideoCreation(projectId: String) {
        stopAudioPlayback()
        _uiState.update {
            it.copy(
                screen = AppScreen.VideoCreation(projectId),
                statusMessage = null,
                errorMessage = null
            )
        }
    }

    fun navigateBack() {
        stopAudioPlayback()
        _uiState.update { state ->
            when (val current = state.screen) {
                is AppScreen.VoiceSelection ->
                    state.copy(screen = AppScreen.StoryStudio(current.projectId), errorMessage = null)
                is AppScreen.VideoCreation ->
                    state.copy(screen = AppScreen.StoryStudio(current.projectId), errorMessage = null)
                is AppScreen.StoryStudio ->
                    state.copy(screen = AppScreen.Home, errorMessage = null)
                AppScreen.Home -> state
            }
        }
    }

    fun generateStoryFromHome() {
        val form = _uiState.value.homeForm
        if (form.prompt.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Please enter your video topic or prompt.") }
            return
        }
        if (_uiState.value.isGeneratingStory) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGeneratingStory = true,
                    storyStreamStatus = "Contacting Gemini...",
                    errorMessage = null,
                    statusMessage = null
                )
            }

            val result = aiRepository.generateStoryAndScenes(
                request = StoryGenerationRequest(
                    topic = form.prompt.trim(),
                    duration = form.duration,
                    language = form.language
                ),
                onStreamProgress = { status ->
                    _uiState.update { it.copy(storyStreamStatus = status) }
                }
            )

            result.fold(
                onSuccess = { generated ->
                    val projectId = UUID.randomUUID().toString()
                    val defaultNarrator = GeminiTtsVoiceCatalog.builtInVoices.first().name
                    val project = VideoProjectEntity(
                        id = projectId,
                        title = generated.title,
                        topic = form.prompt.trim(),
                        durationMinutes = form.duration.minutes,
                        language = form.language.name,
                        aspectRatio = form.aspectRatio.code,
                        narratorVoice = defaultNarrator,
                        speakingSpeed = 1.0f,
                        emotion = NarrationEmotion.STORYTELLING.name,
                        characterBible = generated.characterBible,
                        visualStyle = generated.visualStyle,
                        status = ProjectStatus.DRAFT.name
                    )

                    val characterDefaults = mutableMapOf<String, String>()
                    var voiceCursor = 0
                    val scenes = generated.scenes.map { item ->
                        val assignedVoice = characterDefaults.getOrPut(item.characterName) {
                            val v = GeminiTtsVoiceCatalog.builtInVoices[
                                voiceCursor % GeminiTtsVoiceCatalog.builtInVoices.size
                            ].name
                            voiceCursor++
                            v
                        }
                        SceneEntity(
                            id = UUID.randomUUID().toString(),
                            projectId = projectId,
                            sceneIndex = item.sceneIndex,
                            title = item.title,
                            sceneDescription = item.sceneDescription,
                            narrationText = item.narrationText,
                            dialogueText = item.dialogueText,
                            visualPrompt = item.visualPrompt,
                            characterName = item.characterName,
                            characterVoice = assignedVoice,
                            emotion = item.emotion.name,
                            durationSeconds = item.durationSeconds,
                            scriptStatus = AssetStatus.AI_READY.name,
                            imageStatus = AssetStatus.PENDING.name,
                            audioStatus = AssetStatus.PENDING.name
                        )
                    }

                    projectRepository.createProjectWithScenes(project, scenes)
                    _uiState.update {
                        it.copy(
                            isGeneratingStory = false,
                            storyStreamStatus = "",
                            screen = AppScreen.StoryStudio(projectId)
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isGeneratingStory = false,
                            storyStreamStatus = "",
                            errorMessage = err.localizedMessage ?: "Gemini story generation failed."
                        )
                    }
                }
            )
        }
    }

    fun updateSceneScript(
        scene: SceneEntity,
        title: String,
        description: String,
        narration: String,
        dialogue: String,
        visualPrompt: String,
        characterName: String,
        durationSeconds: Int
    ) {
        viewModelScope.launch {
            val updated = scene.copy(
                title = title.trim().ifBlank { scene.title },
                sceneDescription = description.trim(),
                narrationText = narration.trim(),
                dialogueText = dialogue.trim(),
                visualPrompt = visualPrompt.trim(),
                characterName = characterName.trim().ifBlank { "Narrator" },
                durationSeconds = durationSeconds.coerceIn(4, 180),
                scriptStatus = AssetStatus.MANUAL_READY.name
            )
            projectRepository.upsertScene(updated, scene.projectId)
        }
    }

    fun previewGeminiVoice(project: VideoProjectEntity, voiceName: String) {
        if (_uiState.value.previewingVoiceName == voiceName) {
            stopAudioPlayback()
            return
        }
        viewModelScope.launch {
            stopAudioPlayback()
            _uiState.update {
                it.copy(previewingVoiceName = voiceName, errorMessage = null, statusMessage = null)
            }

            val language = VideoLanguage.fromName(project.language)
            val emotion = NarrationEmotion.fromName(project.emotion)
            val sampleLine = when (language) {
                VideoLanguage.ENGLISH -> "Hello, I am $voiceName. This is how your story narration will sound."
                VideoLanguage.ROMAN_URDU -> "Assalam-o-Alaikum, main $voiceName hoon. Aap ki kahani is awaaz mein sunayi jaye gi."
                VideoLanguage.URDU -> "السلام علیکم، میں $voiceName ہوں۔ آپ کی کہانی اس آواز میں سنائی جائے گی۔"
                VideoLanguage.HINDI -> "नमस्ते, मैं $voiceName हूँ। आपकी कहानी इस आवाज़ में सुनाई जाएगी।"
            }

            val cacheFile = File(appContext.cacheDir, "voice_preview_${voiceName}.wav")
            val result = aiRepository.synthesizeGeminiSpeech(
                TtsSynthesisRequest(
                    text = sampleLine,
                    voiceName = voiceName,
                    language = language,
                    emotion = emotion,
                    speakingSpeed = project.speakingSpeed,
                    outputFile = cacheFile
                )
            )

            result.fold(
                onSuccess = { file ->
                    playAudioFile(file = file, sceneId = null, previewVoice = voiceName)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            previewingVoiceName = null,
                            errorMessage = err.localizedMessage ?: "Gemini TTS preview failed."
                        )
                    }
                }
            )
        }
    }

    fun updateProjectVoiceSettings(
        project: VideoProjectEntity,
        language: VideoLanguage,
        narratorVoice: String,
        speakingSpeed: Float,
        emotion: NarrationEmotion
    ) {
        viewModelScope.launch {
            projectRepository.updateProject(
                project.copy(
                    language = language.name,
                    narratorVoice = narratorVoice,
                    speakingSpeed = speakingSpeed.coerceIn(0.75f, 1.35f),
                    emotion = emotion.name
                )
            )
        }
    }

    fun assignVoiceToCharacter(projectId: String, characterName: String, voiceName: String) {
        viewModelScope.launch {
            val loaded = projectRepository.getProject(projectId) ?: return@launch
            loaded.orderedScenes
                .filter { it.characterName.equals(characterName, ignoreCase = true) }
                .forEach { scene ->
                    projectRepository.upsertScene(
                        scene.copy(characterVoice = voiceName),
                        projectId
                    )
                }
            if (characterName.equals("Narrator", ignoreCase = true)) {
                projectRepository.updateProject(loaded.project.copy(narratorVoice = voiceName))
            }
        }
    }

    fun generateVoiceForScene(project: VideoProjectEntity, scene: SceneEntity) {
        val spokenText = listOf(scene.narrationText, scene.dialogueText)
            .filter { it.isNotBlank() }
            .joinToString("\n")
            .trim()
        if (spokenText.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Scene ${scene.sceneIndex + 1} has no narration or dialogue.") }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeSceneTaskId = scene.id,
                    statusMessage = "Synthesizing Gemini TTS for Scene ${scene.sceneIndex + 1}...",
                    errorMessage = null
                )
            }

            val dir = File(appContext.filesDir, "scenes/${project.id}").apply { mkdirs() }
            val outFile = File(dir, "tts_${scene.sceneIndex}_${scene.id}.wav")
            val language = VideoLanguage.fromName(project.language)
            val emotion = NarrationEmotion.fromName(scene.emotion)
            val voice = scene.characterVoice.ifBlank { project.narratorVoice }

            val result = aiRepository.synthesizeGeminiSpeech(
                request = TtsSynthesisRequest(
                    text = spokenText,
                    voiceName = voice,
                    language = language,
                    emotion = emotion,
                    speakingSpeed = project.speakingSpeed,
                    outputFile = outFile
                ),
                onChunkProgress = { chunk, total ->
                    if (total > 1) {
                        _uiState.update {
                            it.copy(statusMessage = "Scene ${scene.sceneIndex + 1}: Gemini TTS chunk $chunk/$total...")
                        }
                    }
                }
            )

            result.fold(
                onSuccess = { file ->
                    projectRepository.upsertScene(
                        scene.copy(
                            audioPath = file.absolutePath,
                            audioStatus = AssetStatus.AI_READY.name,
                            errorMessage = null
                        ),
                        project.id
                    )
                    _uiState.update {
                        it.copy(
                            activeSceneTaskId = null,
                            statusMessage = "Audio ready for Scene ${scene.sceneIndex + 1}."
                        )
                    }
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Gemini TTS failed."
                    projectRepository.upsertScene(
                        scene.copy(audioStatus = AssetStatus.ERROR.name, errorMessage = msg),
                        project.id
                    )
                    _uiState.update { it.copy(activeSceneTaskId = null, errorMessage = msg) }
                }
            )
        }
    }

    fun generateImageForScene(project: VideoProjectEntity, scene: SceneEntity) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeSceneTaskId = scene.id,
                    statusMessage = "Generating image for Scene ${scene.sceneIndex + 1}...",
                    errorMessage = null
                )
            }

            val result = aiRepository.generateSceneImage(
                SceneImageRequest(
                    projectId = project.id,
                    sceneId = scene.id,
                    sceneIndex = scene.sceneIndex,
                    visualPrompt = scene.visualPrompt.ifBlank { scene.sceneDescription },
                    characterBible = project.characterBible,
                    visualStyle = project.visualStyle,
                    aspectRatio = AspectRatioOption.fromCode(project.aspectRatio)
                )
            )

            result.fold(
                onSuccess = { file ->
                    projectRepository.upsertScene(
                        scene.copy(
                            imagePath = file.absolutePath,
                            imageStatus = AssetStatus.AI_READY.name,
                            errorMessage = null
                        ),
                        project.id
                    )
                    _uiState.update {
                        it.copy(
                            activeSceneTaskId = null,
                            statusMessage = "Image ready for Scene ${scene.sceneIndex + 1}."
                        )
                    }
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "AI image generation failed."
                    projectRepository.upsertScene(
                        scene.copy(imageStatus = AssetStatus.ERROR.name, errorMessage = msg),
                        project.id
                    )
                    _uiState.update { it.copy(activeSceneTaskId = null, errorMessage = msg) }
                }
            )
        }
    }

    fun importImageForScene(project: VideoProjectEntity, scene: SceneEntity, uri: Uri) {
        viewModelScope.launch {
            val aspect = AspectRatioOption.fromCode(project.aspectRatio)
            val dir = File(appContext.filesDir, "scenes/${project.id}").apply { mkdirs() }
            val outFile = File(dir, "picked_${scene.sceneIndex}_${scene.id}.png")
            val result = withContext(Dispatchers.IO) {
                StoryboardCardRenderer.importImageFromUri(appContext, uri, outFile, aspect)
            }
            result.fold(
                onSuccess = { path ->
                    projectRepository.upsertScene(
                        scene.copy(
                            imagePath = path,
                            imageStatus = AssetStatus.MANUAL_READY.name,
                            errorMessage = null
                        ),
                        project.id
                    )
                    _uiState.update { it.copy(statusMessage = "Imported image for Scene ${scene.sceneIndex + 1}.") }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Image import failed.") }
                }
            )
        }
    }

    fun generateAllPendingAssets(projectId: String, includeImages: Boolean) {
        if (_uiState.value.batchJob.isRunning) return

        batchCoroutineJob = viewModelScope.launch {
            val loaded = projectRepository.getProject(projectId) ?: return@launch
            val project = loaded.project
            val ordered = loaded.orderedScenes
            if (ordered.isEmpty()) return@launch

            val language = VideoLanguage.fromName(project.language)
            val aspect = AspectRatioOption.fromCode(project.aspectRatio)
            projectRepository.updateProject(project.copy(status = ProjectStatus.GENERATING.name))

            try {
                ordered.forEachIndexed { idx, current ->
                    var scene = current
                    _uiState.update {
                        it.copy(
                            batchJob = BatchJobState(
                                projectId = projectId,
                                isRunning = true,
                                currentSceneIndex = idx,
                                totalScenes = ordered.size,
                                statusText = "Scene ${idx + 1}/${ordered.size}",
                                progress = idx.toFloat() / ordered.size.toFloat()
                            ),
                            errorMessage = null
                        )
                    }

                    // 1. Voice synthesis via Gemini TTS if missing
                    val spoken = listOf(scene.narrationText, scene.dialogueText)
                        .filter { it.isNotBlank() }
                        .joinToString("\n")
                        .trim()
                    if (spoken.isNotEmpty() && (scene.audioPath == null || scene.audioStatus != AssetStatus.AI_READY.name)) {
                        _uiState.update {
                            it.copy(batchJob = it.batchJob.copy(statusText = "Scene ${idx + 1}/${ordered.size}: Gemini TTS"))
                        }
                        val outFile = File(
                            File(appContext.filesDir, "scenes/$projectId").apply { mkdirs() },
                            "tts_${idx}_${scene.id}.wav"
                        )
                        val ttsRes = aiRepository.synthesizeGeminiSpeech(
                            TtsSynthesisRequest(
                                text = spoken,
                                voiceName = scene.characterVoice.ifBlank { project.narratorVoice },
                                language = language,
                                emotion = NarrationEmotion.fromName(scene.emotion),
                                speakingSpeed = project.speakingSpeed,
                                outputFile = outFile
                            )
                        )
                        ttsRes.fold(
                            onSuccess = { file ->
                                scene = scene.copy(
                                    audioPath = file.absolutePath,
                                    audioStatus = AssetStatus.AI_READY.name,
                                    errorMessage = null
                                )
                            },
                            onFailure = { err ->
                                val msg = err.localizedMessage ?: "Gemini TTS failed."
                                scene = scene.copy(audioStatus = AssetStatus.ERROR.name, errorMessage = msg)
                                projectRepository.upsertScene(scene, projectId)
                                projectRepository.updateProject(
                                    project.copy(status = ProjectStatus.PAUSED.name, lastErrorMessage = msg)
                                )
                                _uiState.update { it.copy(batchJob = BatchJobState(), errorMessage = msg) }
                                return@launch
                            }
                        )
                        projectRepository.upsertScene(scene, projectId)
                    }

                    // 2. Scene image generation via Gemini Nano Banana if requested & missing
                    if (includeImages && (scene.imagePath == null || !AssetStatus.fromName(scene.imageStatus).isReady())) {
                        _uiState.update {
                            it.copy(batchJob = it.batchJob.copy(statusText = "Scene ${idx + 1}/${ordered.size}: Generating visual"))
                        }
                        val imgRes = aiRepository.generateSceneImage(
                            SceneImageRequest(
                                projectId = projectId,
                                sceneId = scene.id,
                                sceneIndex = idx,
                                visualPrompt = scene.visualPrompt.ifBlank { scene.sceneDescription },
                                characterBible = project.characterBible,
                                visualStyle = project.visualStyle,
                                aspectRatio = aspect
                            )
                        )
                        imgRes.fold(
                            onSuccess = { file ->
                                scene = scene.copy(
                                    imagePath = file.absolutePath,
                                    imageStatus = AssetStatus.AI_READY.name,
                                    errorMessage = null
                                )
                            },
                            onFailure = { err ->
                                val msg = err.localizedMessage ?: "Image generation failed."
                                scene = scene.copy(imageStatus = AssetStatus.ERROR.name, errorMessage = msg)
                                projectRepository.upsertScene(scene, projectId)
                                projectRepository.updateProject(
                                    project.copy(status = ProjectStatus.PAUSED.name, lastErrorMessage = msg)
                                )
                                _uiState.update { it.copy(batchJob = BatchJobState(), errorMessage = msg) }
                                return@launch
                            }
                        )
                        projectRepository.upsertScene(scene, projectId)
                    }

                    projectRepository.getProject(projectId)?.project?.let { latest ->
                        projectRepository.updateProject(latest.copy(lastCompletedSceneIndex = idx))
                    }
                }

                projectRepository.getProject(projectId)?.project?.let { latest ->
                    projectRepository.updateProject(
                        latest.copy(
                            status = ProjectStatus.PAUSED.name,
                            lastCompletedSceneIndex = ordered.lastIndex,
                            lastErrorMessage = null
                        )
                    )
                }
                _uiState.update {
                    it.copy(
                        batchJob = BatchJobState(),
                        statusMessage = "Scene assets updated. Ready for MP4 video export."
                    )
                }
            } catch (e: CancellationException) {
                projectRepository.getProject(projectId)?.project?.let { latest ->
                    projectRepository.updateProject(latest.copy(status = ProjectStatus.PAUSED.name))
                }
                _uiState.update {
                    it.copy(batchJob = BatchJobState(), statusMessage = "Paused. Resume anytime from this project.")
                }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Batch generation error", e)
                _uiState.update {
                    it.copy(
                        batchJob = BatchJobState(),
                        errorMessage = e.localizedMessage ?: "Generation failed."
                    )
                }
            }
        }
    }

    fun pauseBatchGeneration() {
        batchCoroutineJob?.cancel()
        batchCoroutineJob = null
    }

    fun toggleSceneAudioPlayback(scene: SceneEntity) {
        if (_uiState.value.playingSceneAudioId == scene.id) {
            stopAudioPlayback()
            return
        }
        val path = scene.audioPath ?: return
        val file = File(path)
        if (!file.exists()) {
            _uiState.update { it.copy(errorMessage = "Audio file missing on disk.") }
            return
        }
        playAudioFile(file = file, sceneId = scene.id, previewVoice = null)
    }

    private fun playAudioFile(file: File, sceneId: String?, previewVoice: String?) {
        stopAudioPlayback()
        try {
            val player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener { stopAudioPlayback() }
                setOnErrorListener { _, _, _ ->
                    stopAudioPlayback()
                    true
                }
                prepare()
                start()
            }
            audioPlayer = player
            _uiState.update {
                it.copy(playingSceneAudioId = sceneId, previewingVoiceName = previewVoice)
            }
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    playingSceneAudioId = null,
                    previewingVoiceName = null,
                    errorMessage = "Audio playback failed: ${e.localizedMessage}"
                )
            }
        }
    }

    fun stopAudioPlayback() {
        runCatching { audioPlayer?.stop() }
        runCatching { audioPlayer?.release() }
        audioPlayer = null
        _uiState.update { it.copy(playingSceneAudioId = null, previewingVoiceName = null) }
    }

    fun updateVideoRenderOptions(
        project: VideoProjectEntity,
        subtitlesEnabled: Boolean,
        cinematicMotionEnabled: Boolean
    ) {
        viewModelScope.launch {
            projectRepository.updateProject(
                project.copy(
                    subtitlesEnabled = subtitlesEnabled,
                    cinematicMotionEnabled = cinematicMotionEnabled
                )
            )
        }
    }

    fun importBackgroundMusic(project: VideoProjectEntity, uri: Uri) {
        viewModelScope.launch {
            val dir = File(appContext.filesDir, "scenes/${project.id}").apply { mkdirs() }
            val dest = File(dir, "bgm_${System.currentTimeMillis()}.audio")
            val res = withContext(Dispatchers.IO) {
                AudioPcmUtils.copyUriToFile(appContext, uri, dest)
            }
            res.fold(
                onSuccess = { file ->
                    projectRepository.updateProject(project.copy(backgroundMusicPath = file.absolutePath))
                    _uiState.update { it.copy(statusMessage = "Background music attached.") }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Unable to import music.") }
                }
            )
        }
    }

    fun clearBackgroundMusic(project: VideoProjectEntity) {
        viewModelScope.launch {
            project.backgroundMusicPath?.let { File(it).delete() }
            projectRepository.updateProject(project.copy(backgroundMusicPath = null))
        }
    }

    fun exportProjectMp4(projectId: String) {
        if (_uiState.value.exportJob.isExporting) return

        exportCoroutineJob = viewModelScope.launch {
            val loaded = projectRepository.getProject(projectId) ?: return@launch
            val project = loaded.project
            val ordered = loaded.orderedScenes

            _uiState.update {
                it.copy(
                    exportJob = ExportJobState(
                        projectId = projectId,
                        isExporting = true,
                        progress = Mp4ExportProgress("Preparing 720p MP4 pipeline", 0, ordered.size, 0f)
                    ),
                    errorMessage = null,
                    statusMessage = null
                )
            }

            val result = Mp4VideoExporter.exportProjectToMp4(
                context = appContext,
                project = project,
                scenes = ordered,
                onProgress = { progress ->
                    _uiState.update { it.copy(exportJob = it.exportJob.copy(progress = progress)) }
                }
            )

            result.fold(
                onSuccess = { exported ->
                    projectRepository.updateProject(
                        project.copy(
                            status = ProjectStatus.COMPLETED.name,
                            exportedVideoPath = exported.file.absolutePath
                        )
                    )
                    _uiState.update {
                        it.copy(
                            exportJob = ExportJobState(
                                projectId = projectId,
                                isExporting = false,
                                warningMessage = exported.warning
                            ),
                            statusMessage = "720p MP4 exported (${exported.width}x${exported.height}, ${exported.durationSeconds}s)."
                        )
                    }
                },
                onFailure = { err ->
                    if (err is CancellationException) throw err
                    Log.e(TAG, "MP4 export failed", err)
                    _uiState.update {
                        it.copy(
                            exportJob = ExportJobState(),
                            errorMessage = err.localizedMessage ?: "MP4 export failed."
                        )
                    }
                }
            )
        }
    }

    fun cancelMp4Export() {
        exportCoroutineJob?.cancel()
        exportCoroutineJob = null
        _uiState.update { it.copy(exportJob = ExportJobState(), statusMessage = "MP4 export cancelled.") }
    }

    fun saveExportedMp4ToPhone(project: VideoProjectEntity) {
        val path = project.exportedVideoPath ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                Mp4VideoExporter.saveMp4ToMoviesGallery(appContext, File(path), project.title)
            }
            res.fold(
                onSuccess = { uri ->
                    projectRepository.updateProject(project.copy(exportedGalleryUri = uri.toString()))
                    _uiState.update { it.copy(statusMessage = "Saved to Movies/WaleedAIVideoMaker on phone.") }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Save to phone failed.") }
                }
            )
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            if (_uiState.value.screen !is AppScreen.Home) {
                _uiState.update { it.copy(screen = AppScreen.Home) }
            }
            projectRepository.deleteProject(projectId)
            withContext(Dispatchers.IO) {
                File(appContext.filesDir, "scenes/$projectId").deleteRecursively()
                File(appContext.filesDir, "exports/waleed_$projectId.mp4").delete()
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopAudioPlayback()
    }
}
