package com.example.ui

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ai.AiVideoRepository
import com.example.data.ai.FirebaseAiVideoRepository
import com.example.data.ai.SceneImageRequest
import com.example.data.ai.StoryGenerationRequest
import com.example.data.ai.TtsSynthesisRequest
import com.example.data.ai.VideoBackendClient
import com.example.data.local.AppDatabase
import com.example.data.local.ProjectRepository
import com.example.data.local.SceneEntity
import com.example.data.local.VideoProjectEntity
import com.example.data.local.VideoProjectWithScenes
import com.example.data.remote.CreditWalletRepository
import com.example.domain.model.AspectRatioOption
import com.example.domain.model.AssetStatus
import com.example.domain.model.AudioMixSettings
import com.example.domain.model.CreditPricing
import com.example.domain.model.CreditTransaction
import com.example.domain.model.DiscoveredVideoModelsInfo
import com.example.domain.model.GeminiTtsVoiceCatalog
import com.example.domain.model.GenerationMode
import com.example.domain.model.NarrationEmotion
import com.example.domain.model.ProjectStatus
import com.example.domain.model.UserWallet
import com.example.domain.model.VideoCategory
import com.example.domain.model.VideoClipStatus
import com.example.domain.model.VideoDurationOption
import com.example.domain.model.VideoLanguage
import com.example.media.AudioPcmUtils
import com.example.media.Mp4ExportProgress
import com.example.media.Mp4VideoExporter
import com.example.media.StoryboardCardRenderer
import com.example.util.StudioNotificationHelper
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private const val TAG = "VideoStudioViewModel"
private const val UNAVAILABLE_VIDEO_MSG = "Free video generation is currently unavailable"

sealed interface AppScreen {
    data object Home : AppScreen
    data class StoryStudio(val projectId: String) : AppScreen
    data class VoiceSelection(val projectId: String) : AppScreen
    data class VideoCreation(val projectId: String) : AppScreen
}

sealed interface WalletUiState {
    data object Loading : WalletUiState
    data class Ready(val wallet: UserWallet) : WalletUiState
    data class Error(val message: String) : WalletUiState
}

data class HomePromptState(
    val prompt: String = "",
    val category: VideoCategory = VideoCategory.STORY,
    val duration: VideoDurationOption = VideoDurationOption.MIN_1,
    val language: VideoLanguage = VideoLanguage.ENGLISH,
    val aspectRatio: AspectRatioOption = AspectRatioOption.PORTRAIT_9_16,
    val generationMode: GenerationMode = GenerationMode.TEXT_TO_VIDEO,
    val motionEffectsEnabled: Boolean = true,
    val subtitlesEnabled: Boolean = true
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
    val videoModelsInfo: DiscoveredVideoModelsInfo = DiscoveredVideoModelsInfo(isChecking = true),
    val isGeneratingStory: Boolean = false,
    val isRunningInstant10s: Boolean = false,
    val isSyncingWallet: Boolean = false,
    val storyStreamStatus: String = "",
    val batchJob: BatchJobState = BatchJobState(),
    val exportJob: ExportJobState = ExportJobState(),
    val previewingVoiceName: String? = null,
    val playingSceneAudioId: String? = null,
    val activeSceneTaskId: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class VideoStudioViewModel(
    private val appContext: Context,
    private val projectRepository: ProjectRepository,
    private val creditWalletRepository: CreditWalletRepository,
    private val aiRepository: AiVideoRepository,
    private val videoBackendClient: VideoBackendClient,
    private val currentUserId: String
) : ViewModel() {

    val projects: StateFlow<List<VideoProjectWithScenes>> =
        projectRepository.observeProjectsForOwner(currentUserId)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = emptyList()
            )

    val walletState: StateFlow<WalletUiState> =
        creditWalletRepository.observeWallet(currentUserId)
            .map<UserWallet?, WalletUiState> { wallet ->
                if (wallet != null) {
                    WalletUiState.Ready(wallet)
                } else {
                    WalletUiState.Loading
                }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing credit wallet", root)
                emit(WalletUiState.Error(root.localizedMessage ?: "Unable to load daily credits."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = WalletUiState.Loading
            )

    val creditTransactions: StateFlow<List<CreditTransaction>> =
        creditWalletRepository.observeTransactions(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing credit ledger", firestoreError ?: error)
                emit(emptyList())
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = emptyList()
            )

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private var batchCoroutineJob: Job? = null
    private var exportCoroutineJob: Job? = null
    private var previewVoiceJob: Job? = null
    private var audioPlayer: MediaPlayer? = null

    init {
        syncDailyWallet()
        refreshVideoModelDiscovery()
    }

    fun syncDailyWallet() {
        val user = Firebase.auth.currentUser ?: return
        if (user.uid != currentUserId) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingWallet = true) }
            creditWalletRepository.ensureDailyWalletInitialized(user)
                .onFailure { err ->
                    _uiState.update {
                        it.copy(errorMessage = err.localizedMessage ?: "Unable to sync daily credits.")
                    }
                }
            _uiState.update { it.copy(isSyncingWallet = false) }
        }
    }

    fun refreshVideoModelDiscovery() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(videoModelsInfo = it.videoModelsInfo.copy(isChecking = true))
            }
            val info = videoBackendClient.discoverVideoModels()
            _uiState.update { it.copy(videoModelsInfo = info) }
        }
    }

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
        createStoryProject(isInstantTenSecond = false)
    }

    fun startInstantTenSecondVideo() {
        createStoryProject(isInstantTenSecond = true)
    }

    private fun createStoryProject(isInstantTenSecond: Boolean) {
        val form = _uiState.value.homeForm
        if (form.prompt.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Please enter your video topic or prompt.") }
            return
        }
        if (_uiState.value.isGeneratingStory || _uiState.value.isRunningInstant10s) return

        val creditCost = if (isInstantTenSecond) {
            CreditPricing.TEN_SEC_CREDIT_COST
        } else {
            CreditPricing.costForDuration(form.duration)
        }
        val durationLabel = if (isInstantTenSecond) "10 sec" else form.duration.label

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGeneratingStory = true,
                    isRunningInstant10s = isInstantTenSecond,
                    storyStreamStatus = "Checking $creditCost free daily credits...",
                    errorMessage = null,
                    statusMessage = null
                )
            }

            val spendResult = creditWalletRepository.spendCreditsForVideo(
                userId = currentUserId,
                title = "${form.category.displayName}: ${form.prompt.trim().take(60)}",
                creditCost = creditCost,
                durationLabel = durationLabel
            )

            spendResult.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isGeneratingStory = false,
                        isRunningInstant10s = false,
                        storyStreamStatus = "",
                        errorMessage = err.localizedMessage ?: "Insufficient credits for this generation."
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    storyStreamStatus = if (isInstantTenSecond) {
                        "Checking free video model & drafting 10-second script..."
                    } else {
                        "Contacting Gemini..."
                    }
                )
            }

            val discovered = videoBackendClient.discoverVideoModels()
            _uiState.update { it.copy(videoModelsInfo = discovered) }

            val result = try {
                aiRepository.generateStoryAndScenes(
                    request = StoryGenerationRequest(
                        topic = form.prompt.trim(),
                        category = form.category,
                        duration = form.duration,
                        language = form.language,
                        isInstantTenSecond = isInstantTenSecond
                    ),
                    onStreamProgress = { status ->
                        _uiState.update { it.copy(storyStreamStatus = status) }
                    }
                )
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    creditWalletRepository.refundCreditsForFailure(
                        userId = currentUserId,
                        title = form.prompt.trim().take(60),
                        creditAmount = creditCost,
                        durationLabel = durationLabel
                    )
                }
                throw e
            }

            result.fold(
                onSuccess = { generated ->
                    val projectId = UUID.randomUUID().toString()
                    val defaultNarrator = GeminiTtsVoiceCatalog.builtInVoices.first().name
                    val project = VideoProjectEntity(
                        id = projectId,
                        ownerUid = currentUserId,
                        title = generated.title,
                        topic = form.prompt.trim(),
                        category = form.category.name,
                        isInstantTenSecond = isInstantTenSecond,
                        durationMinutes = if (isInstantTenSecond) 1 else form.duration.minutes,
                        language = form.language.name,
                        aspectRatio = form.aspectRatio.code,
                        narratorVoice = defaultNarrator,
                        speakingSpeed = 1.0f,
                        emotion = NarrationEmotion.STORYTELLING.name,
                        characterBible = generated.characterBible,
                        visualStyle = generated.visualStyle,
                        videoModelId = discovered.recommendedModel,
                        freeVideoEligible = discovered.freeEligible,
                        freeVideoMessage = discovered.statusMessage,
                        subtitlesEnabled = form.subtitlesEnabled,
                        cinematicMotionEnabled = form.motionEffectsEnabled,
                        status = ProjectStatus.DRAFT.name
                    )

                    val characterDefaults = mutableMapOf<String, String>()
                    var voiceCursor = 0
                    val scenes = generated.scenes.mapIndexed { idx, item ->
                        val assignedVoice = characterDefaults.getOrPut(item.characterName) {
                            val v = GeminiTtsVoiceCatalog.builtInVoices[
                                voiceCursor % GeminiTtsVoiceCatalog.builtInVoices.size
                            ].name
                            voiceCursor++
                            v
                        }
                        val normalizedSec = if (isInstantTenSecond) 5 else item.durationSeconds
                        val mode = if (idx == 0) form.generationMode else GenerationMode.IMAGE_TO_VIDEO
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
                            durationSeconds = normalizedSec,
                            scriptStatus = AssetStatus.AI_READY.name,
                            imageStatus = AssetStatus.PENDING.name,
                            audioStatus = AssetStatus.PENDING.name,
                            dialogueAudioStatus = if (item.dialogueText.isBlank()) AssetStatus.AI_READY.name else AssetStatus.PENDING.name,
                            videoClipStatus = if (discovered.freeEligible) {
                                VideoClipStatus.NOT_STARTED.name
                            } else {
                                VideoClipStatus.UNAVAILABLE.name
                            },
                            videoGenerationMode = mode.name
                        )
                    }

                    projectRepository.createProjectWithScenes(project, scenes)

                    if (isInstantTenSecond) {
                        if (!discovered.freeEligible) {
                            _uiState.update {
                                it.copy(
                                    isGeneratingStory = false,
                                    isRunningInstant10s = false,
                                    storyStreamStatus = "",
                                    screen = AppScreen.StoryStudio(projectId),
                                    statusMessage = "Deducted $creditCost credit for script & scenes.",
                                    errorMessage = discovered.statusMessage.ifBlank { UNAVAILABLE_VIDEO_MSG }
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    isGeneratingStory = false,
                                    isRunningInstant10s = false,
                                    storyStreamStatus = "",
                                    screen = AppScreen.StoryStudio(projectId),
                                    statusMessage = "Used $creditCost credit ($durationLabel)."
                                )
                            }
                            runAiVideoClipQueue(projectId = projectId, autoExportAndNotify = true)
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isGeneratingStory = false,
                                isRunningInstant10s = false,
                                storyStreamStatus = "",
                                screen = AppScreen.StoryStudio(projectId),
                                statusMessage = "Used $creditCost Free Credits ($durationLabel)."
                            )
                        }
                    }
                },
                onFailure = { err ->
                    withContext(NonCancellable) {
                        creditWalletRepository.refundCreditsForFailure(
                            userId = currentUserId,
                            title = form.prompt.trim().take(60),
                            creditAmount = creditCost,
                            durationLabel = durationLabel
                        )
                    }
                    _uiState.update {
                        it.copy(
                            isGeneratingStory = false,
                            isRunningInstant10s = false,
                            storyStreamStatus = "",
                            errorMessage = "${err.localizedMessage ?: "Gemini story generation failed."} ($creditCost credits refunded)"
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

    fun updateSceneVideoMode(scene: SceneEntity, mode: GenerationMode) {
        viewModelScope.launch {
            projectRepository.upsertScene(
                scene.copy(videoGenerationMode = mode.name),
                scene.projectId
            )
        }
    }

    fun setMotionFallbackConsent(project: VideoProjectEntity, consent: Boolean) {
        viewModelScope.launch {
            projectRepository.updateProject(project.copy(useMotionFallbackConsent = consent))
            _uiState.update {
                it.copy(
                    statusMessage = if (consent) {
                        "Image-Motion Fallback consent enabled for missing AI video clips."
                    } else {
                        "Image-Motion Fallback disabled."
                    },
                    errorMessage = null
                )
            }
        }
    }

    fun generateAiClipForScene(project: VideoProjectEntity, scene: SceneEntity) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeSceneTaskId = scene.id,
                    statusMessage = "Checking free AI video eligibility for Scene ${scene.sceneIndex + 1}...",
                    errorMessage = null
                )
            }

            val discovered = videoBackendClient.discoverVideoModels()
            _uiState.update { it.copy(videoModelsInfo = discovered) }

            if (!discovered.freeEligible) {
                val msg = discovered.statusMessage.ifBlank { UNAVAILABLE_VIDEO_MSG }
                projectRepository.upsertScene(
                    scene.copy(
                        videoClipStatus = VideoClipStatus.UNAVAILABLE.name,
                        videoErrorMessage = msg
                    ),
                    project.id
                )
                projectRepository.updateProject(
                    project.copy(
                        freeVideoEligible = false,
                        freeVideoMessage = msg,
                        videoModelId = discovered.recommendedModel
                    )
                )
                _uiState.update {
                    it.copy(activeSceneTaskId = null, errorMessage = msg)
                }
                return@launch
            }

            val loaded = projectRepository.getProject(project.id)
            val prevScene = loaded?.orderedScenes?.getOrNull(scene.sceneIndex - 1)
            val res = executeSingleAiClipPipeline(
                project = project,
                scene = scene,
                previousScene = prevScene,
                modelId = discovered.recommendedModel
            ) { phase ->
                _uiState.update { it.copy(statusMessage = "Scene ${scene.sceneIndex + 1}: $phase") }
            }

            res.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            activeSceneTaskId = null,
                            statusMessage = "AI video clip ready for Scene ${scene.sceneIndex + 1}."
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            activeSceneTaskId = null,
                            errorMessage = err.localizedMessage ?: "AI video clip failed."
                        )
                    }
                }
            )
        }
    }

    private suspend fun executeSingleAiClipPipeline(
        project: VideoProjectEntity,
        scene: SceneEntity,
        previousScene: SceneEntity?,
        modelId: String?,
        onStatus: (String) -> Unit
    ): Result<File> = runCatching {
        val aspect = AspectRatioOption.fromCode(project.aspectRatio)
        val mode = GenerationMode.fromName(scene.videoGenerationMode)

        val continuityFrameBase64 = if (mode == GenerationMode.IMAGE_TO_VIDEO) {
            scene.imagePath?.let(::File)?.let { videoBackendClient.encodeImageFileToBase64(it) }
                ?: previousScene?.videoClipPath?.let(::File)?.let { Mp4VideoExporter.extractLastFramePngBase64(it) }
                ?: previousScene?.imagePath?.let(::File)?.let { videoBackendClient.encodeImageFileToBase64(it) }
        } else null

        val refImages = listOfNotNull(
            scene.imagePath?.let(::File)?.let { videoBackendClient.encodeImageFileToBase64(it) }
        )

        val fullPrompt = buildString {
            append(scene.visualPrompt.ifBlank { scene.sceneDescription })
            if (project.characterBible.isNotBlank()) {
                append(". Characters: ").append(project.characterBible)
            }
            if (project.visualStyle.isNotBlank()) {
                append(". Style: ").append(project.visualStyle)
            }
        }

        projectRepository.upsertScene(
            scene.copy(videoClipStatus = VideoClipStatus.QUEUED.name, videoErrorMessage = null),
            project.id
        )
        onStatus("Submitting AI video job...")

        val started = videoBackendClient.startVideoGenerationJob(
            projectId = project.id,
            sceneIndex = scene.sceneIndex,
            prompt = fullPrompt,
            aspectRatio = aspect,
            durationSeconds = scene.durationSeconds.coerceIn(4, 10),
            model = modelId,
            imageBase64 = continuityFrameBase64,
            referenceImagesBase64 = refImages
        ).getOrElse { err ->
            val msg = err.localizedMessage ?: UNAVAILABLE_VIDEO_MSG
            projectRepository.upsertScene(
                scene.copy(
                    videoClipStatus = if (msg.contains("unavailable", ignoreCase = true)) {
                        VideoClipStatus.UNAVAILABLE.name
                    } else {
                        VideoClipStatus.FAILED.name
                    },
                    videoErrorMessage = msg
                ),
                project.id
            )
            throw err
        }

        projectRepository.upsertScene(
            scene.copy(
                videoOperationId = started.operationName,
                videoJobId = started.jobId,
                videoClipStatus = VideoClipStatus.POLLING.name,
                videoErrorMessage = null
            ),
            project.id
        )

        var attempts = 0
        while (attempts < 45) {
            currentCoroutineContext().ensureActive()
            delay(4_000L)
            attempts++
            onStatus("Rendering AI clip (${attempts * 4}s)...")
            val poll = videoBackendClient.pollVideoGenerationJob(started.operationName, started.jobId)
                .getOrThrow()
            if (poll.done) {
                if (poll.status == "COMPLETED") break
                val errMsg = poll.error ?: "Video generation operation failed."
                projectRepository.upsertScene(
                    scene.copy(
                        videoOperationId = started.operationName,
                        videoJobId = started.jobId,
                        videoClipStatus = VideoClipStatus.FAILED.name,
                        videoErrorMessage = errMsg
                    ),
                    project.id
                )
                error(errMsg)
            }
        }

        onStatus("Downloading AI video MP4 clip...")
        projectRepository.upsertScene(
            scene.copy(
                videoOperationId = started.operationName,
                videoJobId = started.jobId,
                videoClipStatus = VideoClipStatus.DOWNLOADING.name
            ),
            project.id
        )

        val dir = File(appContext.filesDir, "scenes/${project.id}").apply { mkdirs() }
        val clipFile = File(dir, "clip_${scene.sceneIndex}_${scene.id}.mp4")
        videoBackendClient.downloadVideoAsset(started.operationName, clipFile).getOrThrow()

        projectRepository.upsertScene(
            scene.copy(
                videoClipPath = clipFile.absolutePath,
                videoClipStatus = VideoClipStatus.CLIP_READY.name,
                videoOperationId = started.operationName,
                videoJobId = started.jobId,
                videoErrorMessage = null
            ),
            project.id
        )
        clipFile
    }

    fun runAiVideoClipQueue(projectId: String, autoExportAndNotify: Boolean = false) {
        if (_uiState.value.batchJob.isRunning) return

        batchCoroutineJob = viewModelScope.launch {
            val loaded = projectRepository.getProject(projectId) ?: return@launch
            val project = loaded.project
            val ordered = loaded.orderedScenes
            if (ordered.isEmpty()) return@launch

            val discovered = videoBackendClient.discoverVideoModels()
            _uiState.update { it.copy(videoModelsInfo = discovered) }

            if (!discovered.freeEligible) {
                val msg = discovered.statusMessage.ifBlank { UNAVAILABLE_VIDEO_MSG }
                projectRepository.updateProject(
                    project.copy(freeVideoEligible = false, freeVideoMessage = msg)
                )
                _uiState.update { it.copy(errorMessage = msg) }
                return@launch
            }

            projectRepository.updateProject(
                project.copy(
                    status = ProjectStatus.GENERATING.name,
                    freeVideoEligible = true,
                    videoModelId = discovered.recommendedModel
                )
            )

            try {
                var prevScene: SceneEntity? = null
                ordered.forEachIndexed { idx, current ->
                    var scene = current
                    _uiState.update {
                        it.copy(
                            batchJob = BatchJobState(
                                projectId = projectId,
                                isRunning = true,
                                currentSceneIndex = idx,
                                totalScenes = ordered.size,
                                statusText = "Scene ${idx + 1}/${ordered.size}: AI Video Clip",
                                progress = idx.toFloat() / ordered.size.toFloat()
                            ),
                            errorMessage = null
                        )
                    }

                    val clipExists = scene.videoClipPath?.let { File(it).exists() && File(it).length() > 0L } == true
                    if (!clipExists) {
                        executeSingleAiClipPipeline(
                            project = project,
                            scene = scene,
                            previousScene = prevScene,
                            modelId = discovered.recommendedModel
                        ) { phase ->
                            _uiState.update {
                                it.copy(
                                    batchJob = it.batchJob.copy(
                                        statusText = "Scene ${idx + 1}/${ordered.size}: $phase"
                                    )
                                )
                            }
                        }.getOrElse { err ->
                            val msg = err.localizedMessage ?: UNAVAILABLE_VIDEO_MSG
                            _uiState.update { it.copy(batchJob = BatchJobState(), errorMessage = msg) }
                            return@launch
                        }
                        scene = projectRepository.getProject(projectId)
                            ?.orderedScenes?.firstOrNull { it.id == scene.id } ?: scene
                    }

                    synthesizeNarrationAndDialogueForScene(project, scene) { label ->
                        _uiState.update {
                            it.copy(batchJob = it.batchJob.copy(statusText = "Scene ${idx + 1}/${ordered.size}: $label"))
                        }
                    }

                    prevScene = projectRepository.getProject(projectId)
                        ?.orderedScenes?.firstOrNull { it.id == scene.id } ?: scene
                }

                _uiState.update {
                    it.copy(
                        batchJob = BatchJobState(),
                        statusMessage = "AI video clips & multi-track voices ready!"
                    )
                }

                if (autoExportAndNotify) {
                    val refreshed = projectRepository.getProject(projectId) ?: return@launch
                    val exported = Mp4VideoExporter.exportProjectToMp4(
                        context = appContext,
                        project = refreshed.project,
                        scenes = refreshed.orderedScenes,
                        onProgress = { progress ->
                            _uiState.update {
                                it.copy(
                                    exportJob = ExportJobState(
                                        projectId = projectId,
                                        isExporting = true,
                                        progress = progress
                                    )
                                )
                            }
                        }
                    )
                    exported.fold(
                        onSuccess = { out ->
                            val savedUri = withContext(Dispatchers.IO) {
                                Mp4VideoExporter.saveMp4ToMoviesGallery(
                                    appContext,
                                    out.file,
                                    refreshed.project.title
                                ).getOrNull()?.toString()
                            }
                            projectRepository.updateProject(
                                refreshed.project.copy(
                                    status = ProjectStatus.COMPLETED.name,
                                    exportedVideoPath = out.file.absolutePath,
                                    exportedGalleryUri = savedUri
                                )
                            )
                            StudioNotificationHelper.notifyVideoReady(
                                context = appContext,
                                title = "10-Second AI Video Ready",
                                subtitle = "\"${refreshed.project.title}\" saved to Movies/WaleedAIVideoMaker."
                            )
                            _uiState.update {
                                it.copy(
                                    exportJob = ExportJobState(projectId = projectId, isExporting = false),
                                    screen = AppScreen.VideoCreation(projectId),
                                    statusMessage = "10-second AI video exported and saved to your phone!"
                                )
                            }
                        },
                        onFailure = { err ->
                            _uiState.update {
                                it.copy(
                                    exportJob = ExportJobState(),
                                    errorMessage = err.localizedMessage ?: "Final MP4 export failed."
                                )
                            }
                        }
                    )
                }
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    projectRepository.getProject(projectId)?.project?.let { latest ->
                        projectRepository.updateProject(latest.copy(status = ProjectStatus.PAUSED.name))
                    }
                }
                _uiState.update {
                    it.copy(batchJob = BatchJobState(), statusMessage = "Queue paused. Resume anytime.")
                }
                throw e
            }
        }
    }

    private suspend fun synthesizeNarrationAndDialogueForScene(
        project: VideoProjectEntity,
        initialScene: SceneEntity,
        onStatus: (String) -> Unit
    ) {
        var scene = initialScene
        val language = VideoLanguage.fromName(project.language)
        val emotion = NarrationEmotion.fromName(scene.emotion)
        val dir = File(appContext.filesDir, "scenes/${project.id}").apply { mkdirs() }

        if (scene.narrationText.isNotBlank() && scene.audioPath?.let { File(it).exists() } != true) {
            onStatus("Narrator Gemini TTS")
            val narrFile = File(dir, "narr_${scene.sceneIndex}_${scene.id}.wav")
            aiRepository.synthesizeGeminiSpeech(
                TtsSynthesisRequest(
                    text = scene.narrationText,
                    voiceName = project.narratorVoice,
                    language = language,
                    emotion = emotion,
                    speakingSpeed = project.speakingSpeed,
                    outputFile = narrFile
                )
            ).onSuccess { f ->
                scene = scene.copy(audioPath = f.absolutePath, audioStatus = AssetStatus.AI_READY.name)
                projectRepository.upsertScene(scene, project.id)
            }
        }

        if (scene.dialogueText.isNotBlank() && scene.dialogueAudioPath?.let { File(it).exists() } != true) {
            onStatus("${scene.characterName} Dialogue TTS")
            val dialFile = File(dir, "dial_${scene.sceneIndex}_${scene.id}.wav")
            aiRepository.synthesizeGeminiSpeech(
                TtsSynthesisRequest(
                    text = scene.dialogueText,
                    voiceName = scene.characterVoice.ifBlank { project.narratorVoice },
                    language = language,
                    emotion = emotion,
                    speakingSpeed = project.speakingSpeed,
                    outputFile = dialFile
                )
            ).onSuccess { f ->
                scene = scene.copy(
                    dialogueAudioPath = f.absolutePath,
                    dialogueAudioStatus = AssetStatus.AI_READY.name
                )
                projectRepository.upsertScene(scene, project.id)
            }
        }
    }

    fun previewGeminiVoice(project: VideoProjectEntity, voiceName: String) {
        if (_uiState.value.previewingVoiceName == voiceName) {
            stopAudioPlayback()
            return
        }
        stopAudioPlayback()
        previewVoiceJob = viewModelScope.launch {
            _uiState.update {
                it.copy(previewingVoiceName = voiceName, errorMessage = null, statusMessage = null)
            }

            val language = VideoLanguage.fromName(project.language)
            val emotion = NarrationEmotion.fromName(project.emotion)
            val sampleLine = when (language) {
                VideoLanguage.ENGLISH -> "Hello, I am $voiceName. This is how your character voice will sound."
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

    fun updateAudioMixSettings(project: VideoProjectEntity, mix: AudioMixSettings) {
        viewModelScope.launch {
            projectRepository.updateProject(
                project.copy(
                    dialogueVolume = mix.dialogueVolume.coerceIn(0f, 1.5f),
                    dialogueMuted = mix.dialogueMuted,
                    narrationVolume = mix.narrationVolume.coerceIn(0f, 1.5f),
                    narrationMuted = mix.narrationMuted,
                    musicVolume = mix.musicVolume.coerceIn(0f, 1.5f),
                    musicMuted = mix.musicMuted,
                    ambienceSfxVolume = mix.ambienceSfxVolume.coerceIn(0f, 1.5f),
                    ambienceSfxMuted = mix.ambienceSfxMuted
                )
            )
        }
    }

    fun updateProjectCharacterAndStyle(
        project: VideoProjectEntity,
        characterBible: String,
        visualStyle: String
    ) {
        viewModelScope.launch {
            projectRepository.updateProject(
                project.copy(
                    characterBible = characterBible.trim(),
                    visualStyle = visualStyle.trim()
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
                    val changed = !scene.characterVoice.equals(voiceName, ignoreCase = true)
                    projectRepository.upsertScene(
                        scene.copy(
                            characterVoice = voiceName,
                            dialogueAudioStatus = if (changed && scene.dialogueText.isNotBlank()) {
                                AssetStatus.PENDING.name
                            } else {
                                scene.dialogueAudioStatus
                            }
                        ),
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
            val language = VideoLanguage.fromName(project.language)
            val emotion = NarrationEmotion.fromName(scene.emotion)
            var updated = scene

            if (scene.narrationText.isNotBlank()) {
                val narrFile = File(dir, "narr_${scene.sceneIndex}_${scene.id}.wav")
                val res = aiRepository.synthesizeGeminiSpeech(
                    request = TtsSynthesisRequest(
                        text = scene.narrationText,
                        voiceName = project.narratorVoice,
                        language = language,
                        emotion = emotion,
                        speakingSpeed = project.speakingSpeed,
                        outputFile = narrFile
                    ),
                    onChunkProgress = { chunk, total ->
                        if (total > 1) {
                            _uiState.update {
                                it.copy(statusMessage = "Scene ${scene.sceneIndex + 1} Narration: chunk $chunk/$total...")
                            }
                        }
                    }
                )
                res.onSuccess { file ->
                    updated = updated.copy(
                        audioPath = file.absolutePath,
                        audioStatus = AssetStatus.AI_READY.name,
                        errorMessage = null
                    )
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Gemini Narration TTS failed."
                    projectRepository.upsertScene(
                        updated.copy(audioStatus = AssetStatus.ERROR.name, errorMessage = msg),
                        project.id
                    )
                    _uiState.update { it.copy(activeSceneTaskId = null, errorMessage = msg) }
                    return@launch
                }
            }

            if (scene.dialogueText.isNotBlank()) {
                val dialFile = File(dir, "dial_${scene.sceneIndex}_${scene.id}.wav")
                val charVoice = scene.characterVoice.ifBlank { project.narratorVoice }
                val res = aiRepository.synthesizeGeminiSpeech(
                    request = TtsSynthesisRequest(
                        text = scene.dialogueText,
                        voiceName = charVoice,
                        language = language,
                        emotion = emotion,
                        speakingSpeed = project.speakingSpeed,
                        outputFile = dialFile
                    )
                )
                res.onSuccess { file ->
                    updated = updated.copy(
                        dialogueAudioPath = file.absolutePath,
                        dialogueAudioStatus = AssetStatus.AI_READY.name,
                        errorMessage = null
                    )
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Gemini Dialogue TTS failed."
                    projectRepository.upsertScene(
                        updated.copy(dialogueAudioStatus = AssetStatus.ERROR.name, errorMessage = msg),
                        project.id
                    )
                    _uiState.update { it.copy(activeSceneTaskId = null, errorMessage = msg) }
                    return@launch
                }
            }

            projectRepository.upsertScene(updated, project.id)
            _uiState.update {
                it.copy(
                    activeSceneTaskId = null,
                    statusMessage = "Narration & character dialogue ready for Scene ${scene.sceneIndex + 1}."
                )
            }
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
                            statusMessage = "Reference image ready for Scene ${scene.sceneIndex + 1}."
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

    fun importSceneSfx(project: VideoProjectEntity, scene: SceneEntity, uri: Uri) {
        viewModelScope.launch {
            val dir = File(appContext.filesDir, "scenes/${project.id}").apply { mkdirs() }
            val dest = File(dir, "sfx_${scene.sceneIndex}_${System.currentTimeMillis()}.audio")
            val res = withContext(Dispatchers.IO) {
                AudioPcmUtils.copyUriToFile(appContext, uri, dest)
            }
            res.fold(
                onSuccess = { file ->
                    projectRepository.upsertScene(scene.copy(sfxAudioPath = file.absolutePath), project.id)
                    _uiState.update { it.copy(statusMessage = "Sound effect attached to Scene ${scene.sceneIndex + 1}.") }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "SFX import failed.") }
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

                    synthesizeNarrationAndDialogueForScene(project, scene) { label ->
                        _uiState.update {
                            it.copy(batchJob = it.batchJob.copy(statusText = "Scene ${idx + 1}/${ordered.size}: $label"))
                        }
                    }
                    scene = projectRepository.getProject(projectId)
                        ?.orderedScenes?.firstOrNull { it.id == scene.id } ?: scene

                    val imageExists = scene.imagePath?.let { File(it).exists() } == true
                    if (includeImages && (!imageExists || !AssetStatus.fromName(scene.imageStatus).isReady())) {
                        _uiState.update {
                            it.copy(batchJob = it.batchJob.copy(statusText = "Scene ${idx + 1}/${ordered.size}: Generating reference visual"))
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
                        statusMessage = "Voice & visual assets updated."
                    )
                }
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    projectRepository.getProject(projectId)?.project?.let { latest ->
                        projectRepository.updateProject(latest.copy(status = ProjectStatus.PAUSED.name))
                    }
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

    fun toggleSceneAudioPlayback(scene: SceneEntity, preferDialogue: Boolean = false) {
        val targetTag = if (preferDialogue) "${scene.id}_dial" else scene.id
        if (_uiState.value.playingSceneAudioId == targetTag) {
            stopAudioPlayback()
            return
        }
        val path = if (preferDialogue) {
            scene.dialogueAudioPath ?: scene.audioPath
        } else {
            scene.audioPath ?: scene.dialogueAudioPath
        } ?: return

        val file = File(path)
        if (!file.exists()) {
            _uiState.update { it.copy(errorMessage = "Audio file missing on disk.") }
            return
        }
        playAudioFile(file = file, sceneId = targetTag, previewVoice = null)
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
        previewVoiceJob?.cancel()
        previewVoiceJob = null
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

    fun importAmbience(project: VideoProjectEntity, uri: Uri) {
        viewModelScope.launch {
            val dir = File(appContext.filesDir, "scenes/${project.id}").apply { mkdirs() }
            val dest = File(dir, "ambience_${System.currentTimeMillis()}.audio")
            val res = withContext(Dispatchers.IO) {
                AudioPcmUtils.copyUriToFile(appContext, uri, dest)
            }
            res.fold(
                onSuccess = { file ->
                    projectRepository.updateProject(project.copy(ambiencePath = file.absolutePath))
                    _uiState.update { it.copy(statusMessage = "Background ambience attached.") }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Unable to import ambience.") }
                }
            )
        }
    }

    fun clearAmbience(project: VideoProjectEntity) {
        viewModelScope.launch {
            project.ambiencePath?.let { File(it).delete() }
            projectRepository.updateProject(project.copy(ambiencePath = null))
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
                    StudioNotificationHelper.notifyVideoReady(
                        context = appContext,
                        title = "MP4 Export Ready",
                        subtitle = "\"${project.title}\" (${exported.width}x${exported.height}, ${exported.durationSeconds}s) is ready."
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
            if (_uiState.value.batchJob.projectId == projectId) {
                batchCoroutineJob?.cancel()
                batchCoroutineJob = null
                _uiState.update { it.copy(batchJob = BatchJobState()) }
            }
            if (_uiState.value.exportJob.projectId == projectId) {
                exportCoroutineJob?.cancel()
                exportCoroutineJob = null
                _uiState.update { it.copy(exportJob = ExportJobState()) }
            }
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

    companion object {
        fun factory(context: Context, currentUserId: String): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val appContext = context.applicationContext
                    val projectDao = AppDatabase.getInstance(appContext).videoProjectDao()
                    VideoStudioViewModel(
                        appContext = appContext,
                        projectRepository = ProjectRepository(projectDao),
                        creditWalletRepository = CreditWalletRepository(appContext),
                        aiRepository = FirebaseAiVideoRepository(appContext),
                        videoBackendClient = VideoBackendClient(),
                        currentUserId = currentUserId
                    )
                }
            }
    }
}
