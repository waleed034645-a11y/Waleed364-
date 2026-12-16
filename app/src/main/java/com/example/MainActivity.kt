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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.security.configureAppCheck
import com.example.ui.AppScreen
import com.example.ui.VideoStudioViewModel
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.StoryStudioScreen
import com.example.ui.screens.StudioSplashOverlay
import com.example.ui.screens.VideoExportScreen
import com.example.ui.screens.VoiceSelectionScreen
import com.example.ui.theme.WaleedStudioTheme
import kotlinx.coroutines.delay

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
fun WaleedVideoMakerApp(
    viewModel: VideoStudioViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()

    var showSplash by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(800L)
        showSplash = false
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (val screen = uiState.screen) {
            AppScreen.Home -> {
                HomeScreen(
                    form = uiState.homeForm,
                    projects = projects,
                    isGeneratingStory = uiState.isGeneratingStory,
                    storyStreamStatus = uiState.storyStreamStatus,
                    errorMessage = uiState.errorMessage,
                    onUpdateForm = viewModel::updateHomeForm,
                    onGenerateVideo = viewModel::generateStoryFromHome,
                    onResumeProject = viewModel::openStoryStudio,
                    onOpenExportScreen = viewModel::openVideoCreation,
                    onDeleteProject = viewModel::deleteProject
                )
            }

            is AppScreen.StoryStudio -> {
                val activeProject = projects.firstOrNull { it.project.id == screen.projectId }
                if (activeProject != null) {
                    StoryStudioScreen(
                        projectWithScenes = activeProject,
                        batchJob = uiState.batchJob,
                        activeSceneTaskId = uiState.activeSceneTaskId,
                        playingSceneAudioId = uiState.playingSceneAudioId,
                        statusMessage = uiState.statusMessage,
                        errorMessage = uiState.errorMessage,
                        onBack = viewModel::navigateBack,
                        onOpenVoices = { viewModel.openVoiceSelection(activeProject.project.id) },
                        onOpenVideoCreation = { viewModel.openVideoCreation(activeProject.project.id) },
                        onEditScene = viewModel::updateSceneScript,
                        onGenerateSceneVoice = { scene ->
                            viewModel.generateVoiceForScene(activeProject.project, scene)
                        },
                        onGenerateSceneImage = { scene ->
                            viewModel.generateImageForScene(activeProject.project, scene)
                        },
                        onImportSceneImage = { scene, uri ->
                            viewModel.importImageForScene(activeProject.project, scene, uri)
                        },
                        onToggleAudioPlayback = viewModel::toggleSceneAudioPlayback,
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
                        onUpdateRenderOptions = viewModel::updateVideoRenderOptions,
                        onImportBgm = { uri ->
                            viewModel.importBackgroundMusic(activeProject.project, uri)
                        },
                        onClearBgm = {
                            viewModel.clearBackgroundMusic(activeProject.project)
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

        StudioSplashOverlay(visible = showSplash)
    }
}
