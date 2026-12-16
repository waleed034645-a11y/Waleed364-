package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.security.GoogleAuthManager
import com.example.security.authStateFlow
import com.example.security.configureAppCheck
import com.example.ui.AppScreen
import com.example.ui.VideoStudioViewModel
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.StoryStudioScreen
import com.example.ui.screens.StudioSplashOverlay
import com.example.ui.screens.VideoExportScreen
import com.example.ui.screens.VoiceSelectionScreen
import com.example.ui.theme.WaleedStudioTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            WaleedStudioTheme {
                WaleedVideoMakerApp()
            }
        }
    }
}

@Composable
fun WaleedVideoMakerApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)

    var showSplash by remember { mutableStateOf(true) }
    var isSigningIn by remember { mutableStateOf(false) }
    var authErrorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        delay(650L)
        showSplash = false
    }

    LaunchedEffect(Unit) {
        if (auth.currentUser == null) {
            GoogleAuthManager.attemptSilentAutoSignIn(context)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val user = currentUser
        if (user == null) {
            AuthScreen(
                isSigningIn = isSigningIn,
                errorMessage = authErrorMessage,
                onGoogleSignInClick = {
                    if (isSigningIn) return@AuthScreen
                    scope.launch {
                        isSigningIn = true
                        authErrorMessage = null
                        val res = GoogleAuthManager.signInWithGoogle(context)
                        res.onFailure { err ->
                            authErrorMessage = err.localizedMessage ?: "Google Sign-In failed."
                        }
                        isSigningIn = false
                    }
                }
            )
        } else {
            key(user.uid) {
                val viewModel: VideoStudioViewModel = viewModel(
                    key = user.uid,
                    factory = VideoStudioViewModel.factory(context, user.uid)
                )
                AuthenticatedStudioFlow(
                    viewModel = viewModel,
                    userDisplayName = user.displayName ?: user.email?.substringBefore('@') ?: "Creator",
                    userEmail = user.email.orEmpty(),
                    userPhotoUrl = user.photoUrl?.toString(),
                    onSwitchAccount = {
                        scope.launch {
                            isSigningIn = true
                            authErrorMessage = null
                            GoogleAuthManager.signOut(context)
                            val res = GoogleAuthManager.signInWithGoogle(context)
                            res.onFailure { err ->
                                authErrorMessage = err.localizedMessage ?: "Google Sign-In failed."
                            }
                            isSigningIn = false
                        }
                    },
                    onSignOut = {
                        scope.launch {
                            authErrorMessage = null
                            GoogleAuthManager.signOut(context)
                        }
                    }
                )
            }
        }

        StudioSplashOverlay(visible = showSplash)
    }
}

@Composable
private fun AuthenticatedStudioFlow(
    viewModel: VideoStudioViewModel,
    userDisplayName: String,
    userEmail: String,
    userPhotoUrl: String?,
    onSwitchAccount: () -> Unit,
    onSignOut: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val walletState by viewModel.walletState.collectAsStateWithLifecycle()
    val transactions by viewModel.creditTransactions.collectAsStateWithLifecycle()

    when (val screen = uiState.screen) {
        AppScreen.Home -> {
            HomeScreen(
                form = uiState.homeForm,
                projects = projects,
                videoModelsInfo = uiState.videoModelsInfo,
                isGeneratingStory = uiState.isGeneratingStory,
                isRunningInstant10s = uiState.isRunningInstant10s,
                storyStreamStatus = uiState.storyStreamStatus,
                errorMessage = uiState.errorMessage,
                onUpdateForm = viewModel::updateHomeForm,
                onRefreshModels = viewModel::refreshVideoModelDiscovery,
                onGenerateVideo = viewModel::generateStoryFromHome,
                onGenerate10SecondVideo = viewModel::startInstantTenSecondVideo,
                onResumeProject = viewModel::openStoryStudio,
                onOpenExportScreen = viewModel::openVideoCreation,
                onDeleteProject = viewModel::deleteProject,
                walletState = walletState,
                transactions = transactions,
                userDisplayName = userDisplayName,
                userEmail = userEmail,
                userPhotoUrl = userPhotoUrl,
                isSyncingWallet = uiState.isSyncingWallet,
                onRefreshWallet = viewModel::syncDailyWallet,
                onSwitchAccount = onSwitchAccount,
                onSignOut = onSignOut
            )
        }

        is AppScreen.StoryStudio -> {
            val activeProject = projects.firstOrNull { it.project.id == screen.projectId }
            if (activeProject != null) {
                StoryStudioScreen(
                    projectWithScenes = activeProject,
                    videoModelsInfo = uiState.videoModelsInfo,
                    batchJob = uiState.batchJob,
                    activeSceneTaskId = uiState.activeSceneTaskId,
                    playingSceneAudioId = uiState.playingSceneAudioId,
                    statusMessage = uiState.statusMessage,
                    errorMessage = uiState.errorMessage,
                    onBack = viewModel::navigateBack,
                    onOpenVoices = { viewModel.openVoiceSelection(activeProject.project.id) },
                    onOpenVideoCreation = { viewModel.openVideoCreation(activeProject.project.id) },
                    onToggleMotionFallbackConsent = { consent ->
                        viewModel.setMotionFallbackConsent(activeProject.project, consent)
                    },
                    onEditCharacterBible = { bible, style ->
                        viewModel.updateProjectCharacterAndStyle(activeProject.project, bible, style)
                    },
                    onEditScene = viewModel::updateSceneScript,
                    onChangeSceneVideoMode = viewModel::updateSceneVideoMode,
                    onGenerateSceneAiClip = { scene ->
                        viewModel.generateAiClipForScene(activeProject.project, scene)
                    },
                    onGenerateSceneVoice = { scene ->
                        viewModel.generateVoiceForScene(activeProject.project, scene)
                    },
                    onGenerateSceneImage = { scene ->
                        viewModel.generateImageForScene(activeProject.project, scene)
                    },
                    onImportSceneImage = { scene, uri ->
                        viewModel.importImageForScene(activeProject.project, scene, uri)
                    },
                    onImportSceneSfx = { scene, uri ->
                        viewModel.importSceneSfx(activeProject.project, scene, uri)
                    },
                    onToggleAudioPlayback = viewModel::toggleSceneAudioPlayback,
                    onStartAiClipsQueue = {
                        viewModel.runAiVideoClipQueue(activeProject.project.id, autoExportAndNotify = false)
                    },
                    onStartBatchAll = { includeImages ->
                        viewModel.generateAllPendingAssets(activeProject.project.id, includeImages)
                    },
                    onPauseBatch = viewModel::pauseBatchGeneration
                )
            } else {
                LaunchedEffect(screen.projectId) {
                    viewModel.navigateBack()
                }
            }
        }

        is AppScreen.VoiceSelection -> {
            val activeProject = projects.firstOrNull { it.project.id == screen.projectId }
            if (activeProject != null) {
                VoiceSelectionScreen(
                    projectWithScenes = activeProject,
                    previewingVoiceName = uiState.previewingVoiceName,
                    errorMessage = uiState.errorMessage,
                    onBack = viewModel::navigateBack,
                    onPreviewVoice = { voiceName ->
                        viewModel.previewGeminiVoice(activeProject.project, voiceName)
                    },
                    onUpdateVoiceSettings = viewModel::updateProjectVoiceSettings,
                    onUpdateAudioMix = { mix ->
                        viewModel.updateAudioMixSettings(activeProject.project, mix)
                    },
                    onImportBgm = { uri ->
                        viewModel.importBackgroundMusic(activeProject.project, uri)
                    },
                    onClearBgm = {
                        viewModel.clearBackgroundMusic(activeProject.project)
                    },
                    onImportAmbience = { uri ->
                        viewModel.importAmbience(activeProject.project, uri)
                    },
                    onClearAmbience = {
                        viewModel.clearAmbience(activeProject.project)
                    },
                    onAssignVoiceToCharacter = { characterName, voiceName ->
                        viewModel.assignVoiceToCharacter(activeProject.project.id, characterName, voiceName)
                    }
                )
            } else {
                LaunchedEffect(screen.projectId) {
                    viewModel.navigateBack()
                }
            }
        }

        is AppScreen.VideoCreation -> {
            val activeProject = projects.firstOrNull { it.project.id == screen.projectId }
            if (activeProject != null) {
                VideoExportScreen(
                    projectWithScenes = activeProject,
                    exportJob = uiState.exportJob,
                    statusMessage = uiState.statusMessage,
                    errorMessage = uiState.errorMessage,
                    onBack = viewModel::navigateBack,
                    onToggleMotionFallbackConsent = { consent ->
                        viewModel.setMotionFallbackConsent(activeProject.project, consent)
                    },
                    onUpdateRenderOptions = viewModel::updateVideoRenderOptions,
                    onImportBgm = { uri ->
                        viewModel.importBackgroundMusic(activeProject.project, uri)
                    },
                    onClearBgm = {
                        viewModel.clearBackgroundMusic(activeProject.project)
                    },
                    onImportAmbience = { uri ->
                        viewModel.importAmbience(activeProject.project, uri)
                    },
                    onClearAmbience = {
                        viewModel.clearAmbience(activeProject.project)
                    },
                    onExportMp4 = {
                        viewModel.exportProjectMp4(activeProject.project.id)
                    },
                    onCancelExport = viewModel::cancelMp4Export,
                    onSaveToPhone = {
                        viewModel.saveExportedMp4ToPhone(activeProject.project)
                    }
                )
            } else {
                LaunchedEffect(screen.projectId) {
                    viewModel.navigateBack()
                }
            }
        }
    }
}
