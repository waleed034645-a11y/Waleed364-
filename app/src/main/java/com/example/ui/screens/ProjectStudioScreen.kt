package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.SceneEntity
import com.example.data.local.VideoProjectWithScenes
import com.example.domain.model.AspectRatioOption
import com.example.domain.model.AssetStatus
import com.example.domain.model.VideoCategory
import com.example.domain.model.VideoLanguage
import com.example.domain.model.WorkflowMode
import com.example.ui.ExportJobState
import com.example.ui.GenerationJobState
import com.example.ui.theme.StudioBackground
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioPurple
import com.example.ui.theme.StudioPurpleContainer
import com.example.ui.theme.StudioRose
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProjectStudioScreen(
    projectWithScenes: VideoProjectWithScenes,
    generationJob: GenerationJobState,
    exportJob: ExportJobState,
    playingAudioSceneId: String?,
    infoBanner: String?,
    errorMessage: String?,
    onBack: () -> Unit,
    onStartOrResumePipeline: () -> Unit,
    onPausePipeline: () -> Unit,
    onAddManualScene: () -> Unit,
    onDeleteScene: (SceneEntity) -> Unit,
    onEditScene: (SceneEntity, String, String, String, Int) -> Unit,
    onPickImageForScene: (SceneEntity, android.net.Uri) -> Unit,
    onCreateCardForScene: (SceneEntity, Boolean) -> Unit,
    onSynthesizeTtsForScene: (SceneEntity) -> Unit,
    onPickAudioForScene: (SceneEntity, android.net.Uri) -> Unit,
    onToggleAudioPreview: (SceneEntity) -> Unit,
    onExportMp4: () -> Unit,
    onCancelExport: () -> Unit,
    onOpenVideoPreview: () -> Unit
) {
    BackHandler(onBack = onBack)

    val project = projectWithScenes.project
    val scenes = projectWithScenes.orderedScenes
    val aspect = AspectRatioOption.fromCode(project.aspectRatio)
    val category = VideoCategory.fromName(project.category)
    val language = VideoLanguage.fromName(project.language)
    val workflow = WorkflowMode.fromName(project.workflowMode)

    var sceneBeingEdited by remember { mutableStateOf<SceneEntity?>(null) }
    var targetSceneForMedia by remember { mutableStateOf<SceneEntity?>(null) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val scene = targetSceneForMedia
        if (uri != null && scene != null) {
            onPickImageForScene(scene, uri)
        }
        targetSceneForMedia = null
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val scene = targetSceneForMedia
        if (uri != null && scene != null) {
            onPickAudioForScene(scene, uri)
        }
        targetSceneForMedia = null
    }

    val isGeneratingThis = generationJob.isRunning && generationJob.projectId == project.id
    val isExportingThis = exportJob.isExporting && exportJob.projectId == project.id
    val hasExportedVideo = !project.exportedVideoPath.isNullOrBlank() && File(project.exportedVideoPath).exists()

    val readyVisuals = scenes.count { AssetStatus.fromName(it.imageStatus).isReady() }
    val readyAudio = scenes.count { AssetStatus.fromName(it.audioStatus).isReady() }

    Scaffold(
        containerColor = StudioBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = project.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${category.displayName} • ${project.durationMinutes}m • ${aspect.code} • ${language.displayName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioCyan
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = StudioTextPrimary
                        )
                    }
                },
                actions = {
                    if (hasExportedVideo) {
                        TextButton(onClick = onOpenVideoPreview) {
                            Text("Watch MP4", color = StudioEmerald)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = StudioSurface)
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (workflow == WorkflowMode.AI_SAMPLE || scenes.any { it.isSampleNotice }) {
                    item {
                        FirebaseNoticeBanner()
                    }
                }

                if (!infoBanner.isNullOrBlank()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = StudioBlue.copy(alpha = 0.14f)),
                            border = BorderStroke(1.dp, StudioBlue.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = infoBanner,
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextPrimary,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = StudioRose.copy(alpha = 0.14f)),
                            border = BorderStroke(1.dp, StudioRose.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioRose,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                // Pipeline Master Controls
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = StudioSurfaceElevated),
                        border = BorderStroke(1.dp, StudioPurple.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Scene Pipeline (${scenes.size} scenes)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = StudioTextPrimary
                                )
                                Text(
                                    text = "$readyVisuals/${scenes.size} visuals • $readyAudio/${scenes.size} audio",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioCyan
                                )
                            }

                            if (project.characterBible.isNotBlank() || project.visualStyle.isNotBlank()) {
                                Text(
                                    text = "Consistency Lock: ${project.characterBible.ifBlank { project.visualStyle }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioTextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (isGeneratingThis) {
                                Text(
                                    text = generationJob.stepDescription,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioCyan
                                )
                                LinearProgressIndicator(
                                    progress = { generationJob.progress },
                                    color = StudioPurple,
                                    trackColor = StudioOutline,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                                OutlinedButton(
                                    onClick = onPausePipeline,
                                    border = BorderStroke(1.dp, StudioRose),
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.Pause, contentDescription = null, tint = StudioRose)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Pause Generation (Save Checkpoint)", color = StudioRose)
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        onClick = onStartOrResumePipeline,
                                        enabled = !isExportingThis && scenes.isNotEmpty(),
                                        colors = ButtonDefaults.buttonColors(containerColor = StudioPurple),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("generate_all_scenes_button")
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Generate Scenes")
                                    }
                                    OutlinedButton(
                                        onClick = onAddManualScene,
                                        enabled = !isExportingThis,
                                        border = BorderStroke(1.dp, StudioOutline),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Add")
                                    }
                                }
                            }

                            if (isExportingThis) {
                                val prog = exportJob.progress
                                Text(
                                    text = "${prog?.phase ?: "Encoding MP4"} (${prog?.currentScene ?: 0}/${prog?.totalScenes ?: scenes.size})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioEmerald
                                )
                                LinearProgressIndicator(
                                    progress = { prog?.progress ?: 0f },
                                    color = StudioEmerald,
                                    trackColor = StudioOutline,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                                OutlinedButton(
                                    onClick = onCancelExport,
                                    border = BorderStroke(1.dp, StudioRose),
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Text("Cancel MP4 Export", color = StudioRose)
                                }
                            } else {
                                StudioGradientButton(
                                    text = if (hasExportedVideo) "Re-Assemble & Export MP4" else "Assemble & Export MP4",
                                    icon = Icons.Rounded.Movie,
                                    enabled = !isGeneratingThis && scenes.isNotEmpty(),
                                    onClick = onExportMp4,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("export_mp4_button")
                                )
                            }
                        }
                    }
                }

                // Scene List
                items(scenes, key = { it.id }) { scene ->
                    ScenePipelineCard(
                        scene = scene,
                        aspect = aspect,
                        isPlayingAudio = playingAudioSceneId == scene.id,
                        isBusy = isGeneratingThis || isExportingThis,
                        onEdit = { sceneBeingEdited = scene },
                        onDelete = { onDeleteScene(scene) },
                        onPickPhoto = {
                            targetSceneForMedia = scene
                            imagePickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onCreateCard = { onCreateCardForScene(scene, false) },
                        onSamplePreview = { onCreateCardForScene(scene, true) },
                        onSynthesizeTts = { onSynthesizeTtsForScene(scene) },
                        onPickAudio = {
                            targetSceneForMedia = scene
                            audioPickerLauncher.launch(arrayOf("audio/*"))
                        },
                        onToggleAudio = { onToggleAudioPreview(scene) }
                    )
                }
            }
        }
    }

    sceneBeingEdited?.let { editing ->
        SceneEditorDialog(
            scene = editing,
            onDismiss = { sceneBeingEdited = null },
            onSave = { title, narration, visualPrompt, durationSec ->
                onEditScene(editing, title, narration, visualPrompt, durationSec)
                sceneBeingEdited = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScenePipelineCard(
    scene: SceneEntity,
    aspect: AspectRatioOption,
    isPlayingAudio: Boolean,
    isBusy: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onPickPhoto: () -> Unit,
    onCreateCard: () -> Unit,
    onSamplePreview: () -> Unit,
    onSynthesizeTts: () -> Unit,
    onPickAudio: () -> Unit,
    onToggleAudio: () -> Unit
) {
    val scriptStatus = AssetStatus.fromName(scene.scriptStatus)
    val imageStatus = AssetStatus.fromName(scene.imageStatus)
    val audioStatus = AssetStatus.fromName(scene.audioStatus)

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = StudioSurface),
        border = BorderStroke(1.dp, StudioOutline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("scene_card_${scene.sceneIndex}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = scene.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = StudioTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Scene #${scene.sceneIndex + 1} • ${scene.durationSeconds}s",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextMuted
                    )
                }
                Row {
                    IconButton(onClick = onEdit, enabled = !isBusy) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit scene script", tint = StudioCyan)
                    }
                    IconButton(onClick = onDelete, enabled = !isBusy) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete scene", tint = StudioTextMuted)
                    }
                }
            }

            // Status pills
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusChipPill(
                    label = "Script: ${scriptStatus.label}",
                    isPositive = scriptStatus.isReady(),
                    isWarning = scriptStatus == AssetStatus.SAMPLE_READY
                )
                StatusChipPill(
                    label = "Visual: ${imageStatus.label}",
                    isPositive = imageStatus.isReady(),
                    isWarning = imageStatus == AssetStatus.SAMPLE_READY
                )
                StatusChipPill(
                    label = "Audio: ${audioStatus.label}",
                    isPositive = audioStatus.isReady(),
                    isWarning = audioStatus == AssetStatus.ERROR
                )
            }

            // Visual preview + Script excerpt
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .width(96.dp)
                        .aspectRatio(aspect.aspectFloat.coerceIn(0.56f, 1.8f))
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioSurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    if (!scene.imagePath.isNullOrBlank() && File(scene.imagePath).exists()) {
                        AsyncImage(
                            model = File(scene.imagePath),
                            contentDescription = "Scene ${scene.sceneIndex + 1} visual",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = "No visual yet",
                            tint = StudioTextMuted,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = scene.narrationText.ifBlank { "No narration script yet — tap Edit to write." },
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!scene.errorMessage.isNullOrBlank()) {
                        Text(
                            text = scene.errorMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioRose
                        )
                    }
                }
            }

            // Per-scene Visual & Audio actions
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPickPhoto,
                    enabled = !isBusy,
                    border = BorderStroke(1.dp, StudioOutline),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pick Photo")
                }
                OutlinedButton(
                    onClick = onCreateCard,
                    enabled = !isBusy,
                    border = BorderStroke(1.dp, StudioOutline),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Title Card")
                }
                OutlinedButton(
                    onClick = onSamplePreview,
                    enabled = !isBusy,
                    border = BorderStroke(1.dp, StudioPurple.copy(alpha = 0.6f)),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp), tint = StudioPurple)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("AI Sample")
                }
                OutlinedButton(
                    onClick = onSynthesizeTts,
                    enabled = !isBusy,
                    border = BorderStroke(1.dp, StudioBlue.copy(alpha = 0.7f)),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp), tint = StudioCyan)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("TTS Voice")
                }
                OutlinedButton(
                    onClick = onPickAudio,
                    enabled = !isBusy,
                    border = BorderStroke(1.dp, StudioOutline),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pick Audio")
                }
                if (!scene.audioPath.isNullOrBlank() && File(scene.audioPath).exists()) {
                    Button(
                        onClick = onToggleAudio,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isPlayingAudio) StudioRose else StudioPurpleContainer
                        ),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlayingAudio) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isPlayingAudio) "Stop" else "Listen")
                    }
                }
            }
        }
    }
}

@Composable
private fun SceneEditorDialog(
    scene: SceneEntity,
    onDismiss: () -> Unit,
    onSave: (String, String, String, Int) -> Unit
) {
    var title by remember(scene.id) { mutableStateOf(scene.title) }
    var narration by remember(scene.id) { mutableStateOf(scene.narrationText) }
    var visualPrompt by remember(scene.id) { mutableStateOf(scene.visualPrompt) }
    var durationText by remember(scene.id) { mutableStateOf(scene.durationSeconds.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSurfaceElevated,
        title = {
            Text(
                text = "Edit Scene #${scene.sceneIndex + 1}",
                color = StudioTextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Scene Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = narration,
                    onValueChange = { narration = it },
                    label = { Text("Narration Script") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = visualPrompt,
                    onValueChange = { visualPrompt = it },
                    label = { Text("Visual / Camera Notes") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = durationText,
                    onValueChange = { value -> durationText = value.filter { it.isDigit() } },
                    label = { Text("Duration (Seconds)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val sec = durationText.toIntOrNull()?.coerceIn(3, 180) ?: scene.durationSeconds
                    onSave(title, narration, visualPrompt, sec)
                },
                colors = ButtonDefaults.buttonColors(containerColor = StudioPurple)
            ) {
                Text("Save Scene")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = StudioTextSecondary)
            }
        }
    )
}
