package com.example.ui

import android.app.Application
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiVideoRepository
import com.example.data.ai.PlaceholderAiVideoRepository
import com.example.data.ai.ScriptGenerationRequest
import com.example.data.ai.VisualGenerationRequest
import com.example.data.local.AppDatabase
import com.example.data.local.ProjectRepository
import com.example.data.local.SceneEntity
import com.example.data.local.VideoProjectEntity
import com.example.data.local.VideoProjectWithScenes
import com.example.domain.model.AspectRatioOption
import com.example.domain.model.AssetStatus
import com.example.domain.model.ProjectStatus
import com.example.domain.model.ServiceQuotaSummary
import com.example.domain.model.TtsVoiceInfo
import com.example.domain.model.VideoCategory
import com.example.domain.model.VideoDurationOption
import com.example.domain.model.VideoLanguage
import com.example.domain.model.WorkflowMode
import com.example.media.Mp4ExportProgress
import com.example.media.Mp4VideoExporter
import com.example.media.StoryboardCardRenderer
import com.example.media.TtsNarrationEngine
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

enum class StudioTab {
    DASHBOARD,
    CREATE,
    PROJECTS,
    QUOTAS
}

sealed interface StudioDestination {
    data object RootTabs : StudioDestination
    data class ProjectStudio(val projectId: String) : StudioDestination
    data class VideoPreview(val projectId: String) : StudioDestination
}

data class CreateFormState(
    val title: String = "",
    val topic: String = "",
    val detailedPrompt: String = "",
    val category: VideoCategory = VideoCategory.STORY,
    val duration: VideoDurationOption = VideoDurationOption.MIN_5,
    val language: VideoLanguage = VideoLanguage.ENGLISH,
    val voiceName: String = "",
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val aspectRatio: AspectRatioOption = AspectRatioOption.PORTRAIT_9_16,
    val characterBible: String = "",
    val visualStyle: String = VideoCategory.STORY.defaultVisualTone,
    val workflowMode: WorkflowMode = WorkflowMode.AI_SAMPLE,
    val customSceneCount: Int = VideoDurationOption.MIN_5.defaultSceneCount
)

data class GenerationJobState(
    val projectId: String? = null,
    val isRunning: Boolean = false,
    val currentSceneIndex: Int = 0,
    val totalScenes: Int = 0,
    val stepDescription: String = "",
    val progress: Float = 0f
)

data class ExportJobState(
    val projectId: String? = null,
    val isExporting: Boolean = false,
    val progress: Mp4ExportProgress? = null,
    val warningMessage: String? = null
)

data class StudioUiState(
    val selectedTab: StudioTab = StudioTab.DASHBOARD,
    val destination: StudioDestination = StudioDestination.RootTabs,
    val form: CreateFormState = CreateFormState(),
    val availableVoices: List<TtsVoiceInfo> = emptyList(),
    val isCreatingProject: Boolean = false,
    val generationJob: GenerationJobState = GenerationJobState(),
    val exportJob: ExportJobState = ExportJobState(),
    val playingAudioSceneId: String? = null,
    val infoBanner: String? = null,
    val errorMessage: String? = null
)

class VideoStudioViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val projectRepository: ProjectRepository =
        ProjectRepository(AppDatabase.getInstance(appContext).videoProjectDao())
    private val aiRepository: AiVideoRepository = PlaceholderAiVideoRepository(appContext)
    private val ttsEngine = TtsNarrationEngine(appContext)

    val projects: StateFlow<List<VideoProjectWithScenes>> =
        projectRepository.observeAllProjects()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList()
            )

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private var pipelineJob: Job? = null
    private var exportCoroutineJob: Job? = null
    private var audioPreviewPlayer: MediaPlayer? = null

    val isLiveAiConnected: Boolean
        get() = aiRepository.isLiveAiConnected

    val aiNoticeText: String
        get() = aiRepository.statusNotice

    val serviceQuotas: List<ServiceQuotaSummary> = listOf(
        ServiceQuotaSummary(
            serviceName = "Gemini Script Generation (Firebase AI Logic)",
            availability = "Requires Firebase Enablement",
            quotaDetails = "Free Spark tier & rate limits apply (requests/min & daily token caps). Not unlimited.",
            billingPolicy = "Never auto-charges users. Currently returning labeled sample scripts."
        ),
        ServiceQuotaSummary(
            serviceName = "AI Scene Image Generation (Nano Banana)",
            availability = "Requires Firebase Blaze + AI Logic",
            quotaDetails = "Strict per-minute & daily image caps; requires Firebase Blaze for runtime generation.",
            billingPolicy = "Never auto-charges users. Uses manual Photo Picker or local title-cards as free fallback."
        ),
        ServiceQuotaSummary(
            serviceName = "Device Text-to-Speech (Android TTS)",
            availability = "Active On-Device (Free)",
            quotaDetails = "Unlimited offline synthesis for installed language packs (English, Hindi, Urdu/Roman Urdu).",
            billingPolicy = "100% Free & open-source Android system service."
        ),
        ServiceQuotaSummary(
            serviceName = "MP4 Video Assembler (MediaCodec + MediaMuxer)",
            availability = "Active On-Device (Free)",
            quotaDetails = "Hardware/software H.264 + AAC encoding locally on your phone (up to 30-minute scenes).",
            billingPolicy = "100% Free on-device rendering. Zero server cost."
        )
    )

    init {
        refreshVoicesForLanguage(_uiState.value.form.language)
    }

    fun selectTab(tab: StudioTab) {
        _uiState.update {
            it.copy(
                selectedTab = tab,
                destination = StudioDestination.RootTabs,
                errorMessage = null
            )
        }
    }

    fun startCreateWithCategory(category: VideoCategory) {
        _uiState.update { state ->
            state.copy(
                selectedTab = StudioTab.CREATE,
                destination = StudioDestination.RootTabs,
                form = state.form.copy(
                    category = category,
                    visualStyle = category.defaultVisualTone
                )
            )
        }
    }

    fun openProjectStudio(projectId: String) {
        _uiState.update {
            it.copy(
                destination = StudioDestination.ProjectStudio(projectId),
                errorMessage = null
            )
        }
    }

    fun openVideoPreview(projectId: String) {
        stopSceneAudioPlayback()
        _uiState.update {
            it.copy(
                destination = StudioDestination.VideoPreview(projectId),
                errorMessage = null
            )
        }
    }

    fun navigateBack() {
        stopSceneAudioPlayback()
        _uiState.update { state ->
            when (val dest = state.destination) {
                is StudioDestination.VideoPreview ->
                    state.copy(destination = StudioDestination.ProjectStudio(dest.projectId))
                is StudioDestination.ProjectStudio ->
                    state.copy(destination = StudioDestination.RootTabs)
                StudioDestination.RootTabs -> state
            }
        }
    }

    fun clearBanner() {
        _uiState.update { it.copy(infoBanner = null, errorMessage = null) }
    }

    fun updateForm(transform: (CreateFormState) -> CreateFormState) {
        val oldLanguage = _uiState.value.form.language
        _uiState.update { state ->
            val updated = transform(state.form)
            state.copy(form = updated, errorMessage = null)
        }
        val newLanguage = _uiState.value.form.language
        if (newLanguage != oldLanguage) {
            refreshVoicesForLanguage(newLanguage)
        }
    }

    fun refreshVoicesForLanguage(language: VideoLanguage) {
        viewModelScope.launch {
            val voices = ttsEngine.getVoicesForLanguage(language)
            _uiState.update { state ->
                val currentVoiceValid = voices.any { it.name == state.form.voiceName }
                state.copy(
                    availableVoices = voices,
                    form = state.form.copy(
                        voiceName = if (currentVoiceValid) state.form.voiceName
                        else voices.firstOrNull()?.name.orEmpty()
                    )
                )
            }
        }
    }

    fun testSelectedVoice() {
        val form = _uiState.value.form
        val sampleText = when (form.language) {
            VideoLanguage.ENGLISH -> "Welcome to Waleed AI Video Maker. This is your selected narrator voice."
            VideoLanguage.ROMAN_URDU -> "Waleed AI Video Maker mein khush aamdeed. Yeh aap ki muntakhab karda awaaz hai."
            VideoLanguage.URDU -> "ولید اے آئی ویڈیو میکر میں خوش آمدید۔ یہ آپ کی منتخب کردہ آواز ہے۔"
            VideoLanguage.HINDI -> "वलीद एआई वीडियो मेकर में आपका स्वागत है। यह आपकी चुनी हुई आवाज़ है।"
        }
        viewModelScope.launch {
            ttsEngine.previewSpeech(
                text = sampleText,
                language = form.language,
                voiceName = form.voiceName,
                speechRate = form.speechRate,
                speechPitch = form.speechPitch
            ).onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.localizedMessage ?: "Unable to play TTS preview.") }
            }
        }
    }

    fun createProjectAndOpenStudio() {
        val form = _uiState.value.form
        if (form.topic.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Please enter a video topic first.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingProject = true, errorMessage = null) }
            try {
                val projectId = UUID.randomUUID().toString()
                val title = form.title.trim().ifBlank { form.topic.trim().take(60) }
                val sceneCount = form.customSceneCount.coerceIn(1, 40)
                val totalSeconds = form.duration.minutes * 60
                val baseSec = (totalSeconds / sceneCount).coerceAtLeast(8)
                val remainder = totalSeconds - (baseSec * sceneCount)

                val project = VideoProjectEntity(
                    id = projectId,
                    title = title,
                    topic = form.topic.trim(),
                    detailedPrompt = form.detailedPrompt.trim(),
                    category = form.category.name,
                    durationMinutes = form.duration.minutes,
                    language = form.language.name,
                    voiceName = form.voiceName,
                    speechRate = form.speechRate,
                    speechPitch = form.speechPitch,
                    aspectRatio = form.aspectRatio.code,
                    characterBible = form.characterBible.trim(),
                    visualStyle = form.visualStyle.trim().ifBlank { form.category.defaultVisualTone },
                    workflowMode = form.workflowMode.name,
                    status = ProjectStatus.DRAFT.name
                )

                val scenes = if (form.workflowMode == WorkflowMode.AI_SAMPLE) {
                    val drafts = aiRepository.generateSceneScripts(
                        ScriptGenerationRequest(
                            topic = project.topic,
                            detailedPrompt = project.detailedPrompt,
                            category = form.category,
                            duration = form.duration,
                            language = form.language,
                            characterBible = project.characterBible,
                            visualStyle = project.visualStyle,
                            sceneCount = sceneCount
                        )
                    ).getOrThrow()

                    drafts.map { draft ->
                        SceneEntity(
                            id = UUID.randomUUID().toString(),
                            projectId = projectId,
                            sceneIndex = draft.sceneIndex,
                            title = draft.title,
                            narrationText = draft.narrationText,
                            visualPrompt = draft.visualPrompt,
                            characterNotes = draft.characterNotes,
                            durationSeconds = draft.durationSeconds,
                            scriptStatus = AssetStatus.SAMPLE_READY.name,
                            imageStatus = AssetStatus.PENDING.name,
                            audioStatus = AssetStatus.PENDING.name,
                            isSampleNotice = draft.isSampleOutput
                        )
                    }
                } else {
                    List(sceneCount) { idx ->
                        val sec = baseSec + if (idx < remainder) 1 else 0
                        SceneEntity(
                            id = UUID.randomUUID().toString(),
                            projectId = projectId,
                            sceneIndex = idx,
                            title = "Scene ${idx + 1}",
                            narrationText = "",
                            visualPrompt = "${project.topic} — Scene ${idx + 1}. Style: ${project.visualStyle}",
                            characterNotes = project.characterBible,
                            durationSeconds = sec,
                            scriptStatus = AssetStatus.PENDING.name,
                            imageStatus = AssetStatus.PENDING.name,
                            audioStatus = AssetStatus.PENDING.name,
                            isSampleNotice = false
                        )
                    }
                }

                projectRepository.createProjectWithScenes(project, scenes)
                _uiState.update {
                    it.copy(
                        isCreatingProject = false,
                        destination = StudioDestination.ProjectStudio(projectId),
                        infoBanner = if (form.workflowMode == WorkflowMode.AI_SAMPLE) {
                            "Sample scene scripts created. Remember: Firebase AI Logic is needed for live Gemini generation."
                        } else {
                            "Manual project created with ${scenes.size} scenes. Edit scripts, pick visuals, and synthesize TTS."
                        }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to create project", e)
                _uiState.update {
                    it.copy(
                        isCreatingProject = false,
                        errorMessage = e.localizedMessage ?: "Failed to create project."
                    )
                }
            }
        }
    }

    fun startOrResumeScenePipeline(projectId: String) {
        if (_uiState.value.generationJob.isRunning) return

        pipelineJob = viewModelScope.launch {
            val loaded = projectRepository.getProject(projectId) ?: return@launch
            val project = loaded.project
            val ordered = loaded.orderedScenes
            if (ordered.isEmpty()) return@launch

            val category = VideoCategory.fromName(project.category)
            val language = VideoLanguage.fromName(project.language)
            val aspect = AspectRatioOption.fromCode(project.aspectRatio)
            val workflow = WorkflowMode.fromName(project.workflowMode)

            projectRepository.updateProject(project.copy(status = ProjectStatus.GENERATING.name))

            try {
                ordered.forEachIndexed { idx, initialScene ->
                    var scene = initialScene
                    _uiState.update {
                        it.copy(
                            generationJob = GenerationJobState(
                                projectId = projectId,
                                isRunning = true,
                                currentSceneIndex = idx,
                                totalScenes = ordered.size,
                                stepDescription = "Processing Scene ${idx + 1}/${ordered.size}",
                                progress = idx.toFloat() / ordered.size.toFloat()
                            )
                        )
                    }

                    // 1. Script check (if still pending in manual mode, give clean structured template or skip empty)
                    if (scene.scriptStatus == AssetStatus.PENDING.name && scene.narrationText.isBlank()) {
                        val fallbackText = "${project.topic} — Scene ${idx + 1}: ${scene.title}"
                        scene = scene.copy(
                            narrationText = fallbackText,
                            scriptStatus = AssetStatus.MANUAL_READY.name
                        )
                        projectRepository.upsertScene(scene, projectId)
                    }

                    // 2. Visual generation / storyboard card
                    if (scene.imagePath == null || scene.imageStatus == AssetStatus.PENDING.name || scene.imageStatus == AssetStatus.ERROR.name) {
                        _uiState.update {
                            it.copy(
                                generationJob = it.generationJob.copy(
                                    stepDescription = "Scene ${idx + 1}/${ordered.size}: Creating visual frame"
                                )
                            )
                        }
                        if (workflow == WorkflowMode.AI_SAMPLE) {
                            val visualRes = aiRepository.generateSceneVisual(
                                VisualGenerationRequest(
                                    projectId = projectId,
                                    sceneId = scene.id,
                                    sceneIndex = idx,
                                    sceneTitle = scene.title,
                                    narrationText = scene.narrationText,
                                    visualPrompt = scene.visualPrompt,
                                    characterBible = project.characterBible,
                                    visualStyle = project.visualStyle,
                                    category = category,
                                    aspectRatio = aspect
                                )
                            )
                            scene = visualRes.fold(
                                onSuccess = {
                                    scene.copy(
                                        imagePath = it.imagePath,
                                        imageStatus = AssetStatus.SAMPLE_READY.name,
                                        isSampleNotice = it.isSampleOutput,
                                        errorMessage = null
                                    )
                                },
                                onFailure = { err ->
                                    scene.copy(
                                        imageStatus = AssetStatus.ERROR.name,
                                        errorMessage = err.localizedMessage
                                    )
                                }
                            )
                        } else {
                            val outFile = File(
                                File(appContext.filesDir, "scenes/$projectId").apply { mkdirs() },
                                "manual_${idx}_${scene.id}.png"
                            )
                            withContext(Dispatchers.IO) {
                                StoryboardCardRenderer.renderSceneCard(
                                    outputFile = outFile,
                                    sceneNumber = idx + 1,
                                    title = scene.title,
                                    narrationExcerpt = scene.narrationText,
                                    characterNotes = project.characterBible.ifBlank { scene.characterNotes },
                                    visualStyle = project.visualStyle,
                                    category = category,
                                    aspectRatio = aspect,
                                    isSampleWatermark = false
                                )
                            }
                            scene = scene.copy(
                                imagePath = outFile.absolutePath,
                                imageStatus = AssetStatus.MANUAL_READY.name,
                                errorMessage = null
                            )
                        }
                        projectRepository.upsertScene(scene, projectId)
                    }

                    // 3. TTS Audio synthesis if pending
                    if ((scene.audioPath == null || scene.audioStatus == AssetStatus.PENDING.name) &&
                        scene.narrationText.isNotBlank()
                    ) {
                        _uiState.update {
                            it.copy(
                                generationJob = it.generationJob.copy(
                                    stepDescription = "Scene ${idx + 1}/${ordered.size}: Synthesizing ${language.displayName} narration"
                                )
                            )
                        }
                        val audioFile = File(
                            File(appContext.filesDir, "scenes/$projectId").apply { mkdirs() },
                            "audio_${idx}_${scene.id}.wav"
                        )
                        val audioRes = ttsEngine.synthesizeSceneToWav(
                            text = scene.narrationText,
                            language = language,
                            voiceName = project.voiceName,
                            speechRate = project.speechRate,
                            speechPitch = project.speechPitch,
                            outputFile = audioFile
                        )
                        scene = audioRes.fold(
                            onSuccess = { file ->
                                scene.copy(
                                    audioPath = file.absolutePath,
                                    audioStatus = AssetStatus.DEVICE_READY.name,
                                    errorMessage = null
                                )
                            },
                            onFailure = { err ->
                                scene.copy(
                                    audioStatus = AssetStatus.ERROR.name,
                                    errorMessage = err.localizedMessage ?: "TTS failed"
                                )
                            }
                        )
                        projectRepository.upsertScene(scene, projectId)
                    }

                    // Save resumable checkpoint
                    projectRepository.updateProject(
                        projectRepository.getProject(projectId)?.project?.copy(
                            lastCompletedSceneIndex = idx
                        ) ?: project.copy(lastCompletedSceneIndex = idx)
                    )
                }

                val latestProject = projectRepository.getProject(projectId)?.project ?: project
                projectRepository.updateProject(
                    latestProject.copy(
                        status = ProjectStatus.PAUSED.name,
                        lastCompletedSceneIndex = ordered.lastIndex
                    )
                )
                _uiState.update {
                    it.copy(
                        generationJob = GenerationJobState(),
                        infoBanner = "All ${ordered.size} scenes prepared. Tap 'Assemble & Export MP4' when ready."
                    )
                }
            } catch (e: CancellationException) {
                val latest = projectRepository.getProject(projectId)?.project
                if (latest != null) {
                    projectRepository.updateProject(latest.copy(status = ProjectStatus.PAUSED.name))
                }
                _uiState.update {
                    it.copy(
                        generationJob = GenerationJobState(),
                        infoBanner = "Generation paused. Progress is saved and can be resumed anytime."
                    )
                }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Pipeline execution error", e)
                val latest = projectRepository.getProject(projectId)?.project
                if (latest != null) {
                    projectRepository.updateProject(latest.copy(status = ProjectStatus.ERROR.name))
                }
                _uiState.update {
                    it.copy(
                        generationJob = GenerationJobState(),
                        errorMessage = e.localizedMessage ?: "Scene generation failed."
                    )
                }
            }
        }
    }

    fun pauseGeneration() {
        pipelineJob?.cancel()
        pipelineJob = null
    }

    fun updateSceneContent(
        scene: SceneEntity,
        newTitle: String,
        newNarration: String,
        newVisualPrompt: String,
        newDurationSec: Int
    ) {
        viewModelScope.launch {
            val updated = scene.copy(
                title = newTitle.trim().ifBlank { scene.title },
                narrationText = newNarration.trim(),
                visualPrompt = newVisualPrompt.trim(),
                durationSeconds = newDurationSec.coerceIn(3, 180),
                scriptStatus = AssetStatus.MANUAL_READY.name,
                isSampleNotice = false
            )
            projectRepository.upsertScene(updated, scene.projectId)
            _uiState.update { it.copy(infoBanner = "Scene ${scene.sceneIndex + 1} updated.") }
        }
    }

    fun addManualScene(projectId: String) {
        viewModelScope.launch {
            val loaded = projectRepository.getProject(projectId) ?: return@launch
            val nextIdx = (loaded.orderedScenes.maxOfOrNull { it.sceneIndex } ?: -1) + 1
            val scene = SceneEntity(
                id = UUID.randomUUID().toString(),
                projectId = projectId,
                sceneIndex = nextIdx,
                title = "Scene ${nextIdx + 1}",
                narrationText = "",
                visualPrompt = "${loaded.project.topic} — Scene ${nextIdx + 1}",
                characterNotes = loaded.project.characterBible,
                durationSeconds = 20,
                scriptStatus = AssetStatus.PENDING.name,
                imageStatus = AssetStatus.PENDING.name,
                audioStatus = AssetStatus.PENDING.name
            )
            projectRepository.upsertScene(scene, projectId)
        }
    }

    fun deleteScene(scene: SceneEntity) {
        viewModelScope.launch {
            projectRepository.deleteScene(scene.id)
        }
    }

    fun importSceneImage(project: VideoProjectEntity, scene: SceneEntity, uri: Uri) {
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
                            isSampleNotice = false,
                            errorMessage = null
                        ),
                        project.id
                    )
                    _uiState.update { it.copy(infoBanner = "Custom image attached to Scene ${scene.sceneIndex + 1}.") }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(errorMessage = e.localizedMessage ?: "Image import failed.") }
                }
            )
        }
    }

    fun generateManualCardForScene(project: VideoProjectEntity, scene: SceneEntity, asSampleAi: Boolean) {
        viewModelScope.launch {
            val category = VideoCategory.fromName(project.category)
            val aspect = AspectRatioOption.fromCode(project.aspectRatio)
            val dir = File(appContext.filesDir, "scenes/${project.id}").apply { mkdirs() }
            val outFile = File(dir, "card_${scene.sceneIndex}_${scene.id}.png")

            withContext(Dispatchers.IO) {
                StoryboardCardRenderer.renderSceneCard(
                    outputFile = outFile,
                    sceneNumber = scene.sceneIndex + 1,
                    title = scene.title,
                    narrationExcerpt = scene.narrationText,
                    characterNotes = project.characterBible.ifBlank { scene.characterNotes },
                    visualStyle = project.visualStyle,
                    category = category,
                    aspectRatio = aspect,
                    isSampleWatermark = asSampleAi
                )
            }

            projectRepository.upsertScene(
                scene.copy(
                    imagePath = outFile.absolutePath,
                    imageStatus = if (asSampleAi) AssetStatus.SAMPLE_READY.name else AssetStatus.MANUAL_READY.name,
                    isSampleNotice = asSampleAi,
                    errorMessage = null
                ),
                project.id
            )
        }
    }

    fun synthesizeTtsForScene(project: VideoProjectEntity, scene: SceneEntity) {
        if (scene.narrationText.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Enter narration text in Scene ${scene.sceneIndex + 1} before generating voice.") }
            return
        }
        viewModelScope.launch {
            val language = VideoLanguage.fromName(project.language)
            val dir = File(appContext.filesDir, "scenes/${project.id}").apply { mkdirs() }
            val audioFile = File(dir, "audio_${scene.sceneIndex}_${scene.id}.wav")
            val result = ttsEngine.synthesizeSceneToWav(
                text = scene.narrationText,
                language = language,
                voiceName = project.voiceName,
                speechRate = project.speechRate,
                speechPitch = project.speechPitch,
                outputFile = audioFile
            )
            result.fold(
                onSuccess = { file ->
                    projectRepository.upsertScene(
                        scene.copy(
                            audioPath = file.absolutePath,
                            audioStatus = AssetStatus.DEVICE_READY.name,
                            errorMessage = null
                        ),
                        project.id
                    )
                    _uiState.update { it.copy(infoBanner = "Voice audio generated for Scene ${scene.sceneIndex + 1}.") }
                },
                onFailure = { e ->
                    projectRepository.upsertScene(
                        scene.copy(
                            audioStatus = AssetStatus.ERROR.name,
                            errorMessage = e.localizedMessage
                        ),
                        project.id
                    )
                    _uiState.update { it.copy(errorMessage = e.localizedMessage ?: "TTS failed.") }
                }
            )
        }
    }

    fun importSceneAudio(project: VideoProjectEntity, scene: SceneEntity, uri: Uri) {
        viewModelScope.launch {
            val dir = File(appContext.filesDir, "scenes/${project.id}").apply { mkdirs() }
            val outFile = File(dir, "picked_audio_${scene.sceneIndex}_${scene.id}.audio")
            val result = withContext(Dispatchers.IO) {
                ttsEngine.importAudioFromUri(uri, outFile)
            }
            result.fold(
                onSuccess = { file ->
                    projectRepository.upsertScene(
                        scene.copy(
                            audioPath = file.absolutePath,
                            audioStatus = AssetStatus.MANUAL_READY.name,
                            errorMessage = null
                        ),
                        project.id
                    )
                    _uiState.update { it.copy(infoBanner = "Custom audio attached to Scene ${scene.sceneIndex + 1}.") }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(errorMessage = e.localizedMessage ?: "Audio import failed.") }
                }
            )
        }
    }

    fun toggleSceneAudioPlayback(scene: SceneEntity) {
        val currentPlaying = _uiState.value.playingAudioSceneId
        if (currentPlaying == scene.id) {
            stopSceneAudioPlayback()
            return
        }
        val path = scene.audioPath ?: return
        val file = File(path)
        if (!file.exists()) {
            _uiState.update { it.copy(errorMessage = "Audio file missing on disk.") }
            return
        }

        stopSceneAudioPlayback()
        try {
            val player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    stopSceneAudioPlayback()
                }
                setOnErrorListener { _, _, _ ->
                    stopSceneAudioPlayback()
                    true
                }
                prepare()
                start()
            }
            audioPreviewPlayer = player
            _uiState.update { it.copy(playingAudioSceneId = scene.id) }
        } catch (e: Exception) {
            _uiState.update { it.copy(errorMessage = "Unable to play scene audio: ${e.localizedMessage}") }
        }
    }

    fun stopSceneAudioPlayback() {
        runCatching { audioPreviewPlayer?.stop() }
        runCatching { audioPreviewPlayer?.release() }
        audioPreviewPlayer = null
        _uiState.update { it.copy(playingAudioSceneId = null) }
    }

    fun exportProjectToMp4(projectId: String) {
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
                        progress = Mp4ExportProgress("Starting MP4 encoder", 0, ordered.size, 0f)
                    ),
                    errorMessage = null
                )
            }

            val result = Mp4VideoExporter.exportProjectToMp4(
                context = appContext,
                project = project,
                scenes = ordered,
                onProgress = { progress ->
                    _uiState.update {
                        it.copy(exportJob = it.exportJob.copy(progress = progress))
                    }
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
                            destination = StudioDestination.VideoPreview(projectId),
                            infoBanner = "MP4 rendered (${exported.width}x${exported.height}, ${exported.durationSeconds}s)."
                        )
                    }
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    Log.e(TAG, "MP4 export failed", e)
                    _uiState.update {
                        it.copy(
                            exportJob = ExportJobState(),
                            errorMessage = e.localizedMessage ?: "MP4 export failed."
                        )
                    }
                }
            )
        }
    }

    fun cancelMp4Export() {
        exportCoroutineJob?.cancel()
        exportCoroutineJob = null
        _uiState.update { it.copy(exportJob = ExportJobState(), infoBanner = "MP4 export cancelled.") }
    }

    fun saveExportedMp4ToGallery(project: VideoProjectEntity) {
        val path = project.exportedVideoPath ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                Mp4VideoExporter.saveMp4ToMoviesGallery(appContext, File(path), project.title)
            }
            result.fold(
                onSuccess = { uri ->
                    projectRepository.updateProject(project.copy(exportedGalleryUri = uri.toString()))
                    _uiState.update {
                        it.copy(infoBanner = "Saved to Movies/WaleedAIVideoMaker on your device.")
                    }
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(errorMessage = e.localizedMessage ?: "Failed to save MP4 to gallery.")
                    }
                }
            )
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            if (_uiState.value.destination is StudioDestination.ProjectStudio ||
                _uiState.value.destination is StudioDestination.VideoPreview
            ) {
                _uiState.update { it.copy(destination = StudioDestination.RootTabs) }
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
        stopSceneAudioPlayback()
        ttsEngine.shutdown()
    }
}
