package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MovieCreation
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.StudioDestination
import com.example.ui.StudioTab
import com.example.ui.VideoStudioViewModel
import com.example.ui.screens.CreateVideoScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ProjectStudioScreen
import com.example.ui.screens.ProjectsLibraryScreen
import com.example.ui.screens.QuotasAndGuideScreen
import com.example.ui.screens.StudioSplashOverlay
import com.example.ui.screens.VideoPreviewScreen
import com.example.ui.theme.StudioBackground
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioPurpleContainer
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.WaleedStudioTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        delay(850L)
        showSplash = false
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (val destination = uiState.destination) {
            is StudioDestination.ProjectStudio -> {
                val activeProject = projects.firstOrNull { it.project.id == destination.projectId }
                if (activeProject != null) {
                    ProjectStudioScreen(
                        projectWithScenes = activeProject,
                        generationJob = uiState.generationJob,
                        exportJob = uiState.exportJob,
                        playingAudioSceneId = uiState.playingAudioSceneId,
                        infoBanner = uiState.infoBanner,
                        errorMessage = uiState.errorMessage,
                        onBack = viewModel::navigateBack,
                        onStartOrResumePipeline = { viewModel.startOrResumeScenePipeline(activeProject.project.id) },
                        onPausePipeline = viewModel::pauseGeneration,
                        onAddManualScene = { viewModel.addManualScene(activeProject.project.id) },
                        onDeleteScene = viewModel::deleteScene,
                        onEditScene = viewModel::updateSceneContent,
                        onPickImageForScene = { scene, uri ->
                            viewModel.importSceneImage(activeProject.project, scene, uri)
                        },
                        onCreateCardForScene = { scene, asSample ->
                            viewModel.generateManualCardForScene(activeProject.project, scene, asSample)
                        },
                        onSynthesizeTtsForScene = { scene ->
                            viewModel.synthesizeTtsForScene(activeProject.project, scene)
                        },
                        onPickAudioForScene = { scene, uri ->
                            viewModel.importSceneAudio(activeProject.project, scene, uri)
                        },
                        onToggleAudioPreview = viewModel::toggleSceneAudioPlayback,
                        onExportMp4 = { viewModel.exportProjectToMp4(activeProject.project.id) },
                        onCancelExport = viewModel::cancelMp4Export,
                        onOpenVideoPreview = { viewModel.openVideoPreview(activeProject.project.id) }
                    )
                } else {
                    LaunchedEffect(Unit) { viewModel.navigateBack() }
                }
            }

            is StudioDestination.VideoPreview -> {
                val activeProject = projects.firstOrNull { it.project.id == destination.projectId }
                if (activeProject != null) {
                    VideoPreviewScreen(
                        projectWithScenes = activeProject,
                        warningMessage = uiState.exportJob.warningMessage,
                        infoBanner = uiState.infoBanner,
                        errorMessage = uiState.errorMessage,
                        onBack = viewModel::navigateBack,
                        onSaveToGallery = { viewModel.saveExportedMp4ToGallery(activeProject.project) }
                    )
                } else {
                    LaunchedEffect(Unit) { viewModel.navigateBack() }
                }
            }

            StudioDestination.RootTabs -> {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useRail = maxWidth >= 600.dp

                    if (useRail) {
                        Scaffold(
                            containerColor = StudioBackground,
                            contentWindowInsets = WindowInsets.safeDrawing
                        ) { innerPadding ->
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                StudioNavigationRail(
                                    selectedTab = uiState.selectedTab,
                                    onSelectTab = viewModel::selectTab
                                )
                                TabHostContent(
                                    selectedTab = uiState.selectedTab,
                                    uiState = uiState,
                                    projects = projects,
                                    viewModel = viewModel,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    } else {
                        Scaffold(
                            containerColor = StudioBackground,
                            contentWindowInsets = WindowInsets.safeDrawing,
                            bottomBar = {
                                StudioBottomBar(
                                    selectedTab = uiState.selectedTab,
                                    onSelectTab = viewModel::selectTab
                                )
                            }
                        ) { innerPadding ->
                            TabHostContent(
                                selectedTab = uiState.selectedTab,
                                uiState = uiState,
                                projects = projects,
                                viewModel = viewModel,
                                modifier = Modifier.padding(innerPadding)
                            )
                        }
                    }
                }
            }
        }

        StudioSplashOverlay(visible = showSplash)
    }
}

@Composable
private fun TabHostContent(
    selectedTab: StudioTab,
    uiState: com.example.ui.StudioUiState,
    projects: List<com.example.data.local.VideoProjectWithScenes>,
    viewModel: VideoStudioViewModel,
    modifier: Modifier = Modifier
) {
    when (selectedTab) {
        StudioTab.DASHBOARD -> DashboardScreen(
            projects = projects,
            onGenerateVideoClick = { viewModel.selectTab(StudioTab.CREATE) },
            onCategorySelected = viewModel::startCreateWithCategory,
            onOpenProject = viewModel::openProjectStudio,
            onOpenPreview = viewModel::openVideoPreview,
            onOpenQuotas = { viewModel.selectTab(StudioTab.QUOTAS) },
            modifier = modifier
        )

        StudioTab.CREATE -> CreateVideoScreen(
            form = uiState.form,
            availableVoices = uiState.availableVoices,
            isCreating = uiState.isCreatingProject,
            errorMessage = uiState.errorMessage,
            onUpdateForm = viewModel::updateForm,
            onTestVoice = viewModel::testSelectedVoice,
            onCreatePipeline = viewModel::createProjectAndOpenStudio,
            modifier = modifier
        )

        StudioTab.PROJECTS -> ProjectsLibraryScreen(
            projects = projects,
            onOpenProject = viewModel::openProjectStudio,
            onOpenPreview = viewModel::openVideoPreview,
            onDeleteProject = viewModel::deleteProject,
            modifier = modifier
        )

        StudioTab.QUOTAS -> QuotasAndGuideScreen(
            quotas = viewModel.serviceQuotas,
            modifier = modifier
        )
    }
}

@Composable
private fun StudioBottomBar(
    selectedTab: StudioTab,
    onSelectTab: (StudioTab) -> Unit
) {
    NavigationBar(containerColor = StudioSurface) {
        StudioTab.entries.forEach { tab ->
            val selected = selectedTab == tab
            NavigationBarItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                icon = {
                    Icon(
                        imageVector = tabIcon(tab, selected),
                        contentDescription = tabLabel(tab)
                    )
                },
                label = { Text(tabLabel(tab)) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = StudioCyan,
                    selectedTextColor = StudioTextPrimary,
                    indicatorColor = StudioPurpleContainer,
                    unselectedIconColor = StudioTextMuted,
                    unselectedTextColor = StudioTextMuted
                ),
                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun StudioNavigationRail(
    selectedTab: StudioTab,
    onSelectTab: (StudioTab) -> Unit
) {
    NavigationRail(
        containerColor = StudioSurface,
        modifier = Modifier.fillMaxHeight()
    ) {
        StudioTab.entries.forEach { tab ->
            val selected = selectedTab == tab
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                icon = {
                    Icon(
                        imageVector = tabIcon(tab, selected),
                        contentDescription = tabLabel(tab)
                    )
                },
                label = { Text(tabLabel(tab)) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = StudioCyan,
                    selectedTextColor = StudioTextPrimary,
                    indicatorColor = StudioPurpleContainer,
                    unselectedIconColor = StudioTextMuted,
                    unselectedTextColor = StudioTextMuted
                ),
                modifier = Modifier.testTag("rail_${tab.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun tabLabel(tab: StudioTab): String = when (tab) {
    StudioTab.DASHBOARD -> stringResource(R.string.nav_home)
    StudioTab.CREATE -> stringResource(R.string.nav_create)
    StudioTab.PROJECTS -> stringResource(R.string.nav_projects)
    StudioTab.QUOTAS -> stringResource(R.string.nav_quotas)
}

private fun tabIcon(tab: StudioTab, selected: Boolean) = when (tab) {
    StudioTab.DASHBOARD -> if (selected) Icons.Rounded.Home else Icons.Outlined.Home
    StudioTab.CREATE -> if (selected) Icons.Rounded.MovieCreation else Icons.Outlined.MovieCreation
    StudioTab.PROJECTS -> if (selected) Icons.Rounded.FolderCopy else Icons.Outlined.FolderCopy
    StudioTab.QUOTAS -> if (selected) Icons.Rounded.Info else Icons.Outlined.Info
}
