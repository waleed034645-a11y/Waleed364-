package com.example.ui.screens

import android.net.Uri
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.SceneEntity
import com.example.data.local.VideoProjectEntity
import com.example.data.local.VideoProjectWithScenes
import com.example.domain.model.AspectRatioOption
import com.example.domain.model.AssetStatus
import com.example.domain.model.VideoLanguage
import com.example.ui.BatchJobState
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBackground
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioBlueContainer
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryStudioScreen(
    projectWithScenes: VideoProjectWithScenes,
    batchJob: BatchJobState,
    activeSceneTaskId: String?,
    playingSceneAudioId: String?,
    statusMessage: String?,
    errorMessage: String?,
    onBack: () -> Unit,
    onOpenVoices: () -> Unit,
    onOpenVideoCreation: () -> Unit,
    onEditScene: (SceneEntity, String, String, String, String, String, String, Int) -> Unit,
    onGenerateSceneVoice: (SceneEntity) -> Unit,
    onGenerateSceneImage: (SceneEntity) -> Unit,
    onImportSceneImage: (SceneEntity, Uri) -> Unit,
    onToggleAudioPlayback: (SceneEntity) -> Unit,
    onStartBatchAll: (Boolean) -> Unit,
    onPauseBatch: () -> Unit
) {
    BackHandler(onBack = onBack)

    val project = projectWithScenes.project
    val scenes = projectWithScenes.orderedScenes
    val aspect = AspectRatioOption.fromCode(project.aspectRatio)
    val language = VideoLanguage.fromName(project.language)

    var editingScene by remember { mutableStateOf<SceneEntity?>(null) }
    var pendingPhotoTargetScene by remember { mutableStateOf<SceneEntity?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val target = pendingPhotoTargetScene
        pendingPhotoTargetScene = null
        if (uri != null && target != null) {
            onImportSceneImage(target, uri)
        }
    }

    Scaffold(
        containerColor = StudioBackground,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = StudioSurface),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("story_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Home",
                            tint = StudioTextPrimary
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = project.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = StudioTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${project.durationMinutes} min • ${language.displayName} • ${aspect.code} • ${scenes.size} scenes",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioCyan
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenVoices,
                        modifier = Modifier.testTag("open_voices_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RecordVoiceOver,
                            contentDescription = "Voice Studio",
                            tint = StudioCyan
                        )
                    }
                }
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
                    .widthIn(max = 760.dp),
                contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (!statusMessage.isNullOrBlank()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = StudioEmerald.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, StudioEmerald.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextPrimary,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = StudioRose.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, StudioRose.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextPrimary,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                // Character Consistency & Pipeline Summary Card
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = StudioSurface,
                        border = BorderStroke(1.dp, StudioOutline)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Character Consistency & Visual Bible",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = StudioTextPrimary
                            )
                            Text(
                                text = project.characterBible.ifBlank { "No character bible provided." },
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary
                            )
                            if (project.visualStyle.isNotBlank()) {
                                Text(
                                    text = "Visual Style: ${project.visualStyle}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StudioCyan
                                )
                            }

                            if (batchJob.isRunning && batchJob.projectId == project.id) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = batchJob.statusText,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = StudioCyan
                                    )
                                    LinearProgressIndicator(
                                        progress = { batchJob.progress.coerceIn(0f, 1f) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(4.dp)),
                                        color = StudioPurple,
                                        trackColor = StudioSurfaceElevated
                                    )
                                    OutlinedButton(
                                        onClick = onPauseBatch,
                                        border = BorderStroke(1.dp, StudioAmber),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("pause_batch_button")
                                    ) {
                                        Icon(Icons.Rounded.Pause, contentDescription = null, tint = StudioAmber)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Pause & Save Progress", color = StudioAmber)
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        onClick = { onStartBatchAll(true) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = StudioPurple,
                                            contentColor = StudioTextPrimary
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("generate_all_assets_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("AI Voice + Visuals", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }

                                    OutlinedButton(
                                        onClick = { onStartBatchAll(false) },
                                        border = BorderStroke(1.dp, StudioBlue),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("generate_all_voices_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.GraphicEq,
                                            contentDescription = null,
                                            tint = StudioCyan,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("All Voices Only", color = StudioTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onOpenVoices,
                                    border = BorderStroke(1.dp, StudioOutline),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("story_voice_studio_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.RecordVoiceOver,
                                        contentDescription = null,
                                        tint = StudioCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Voices & Speed", color = StudioTextPrimary, maxLines = 1)
                                }

                                StudioGradientButton(
                                    text = "Create Video (MP4)",
                                    icon = Icons.Rounded.MovieCreation,
                                    onClick = onOpenVideoCreation,
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .height(48.dp)
                                        .testTag("open_video_creation_button")
                                )
                            }
                        }
                    }
                }

                items(scenes, key = { it.id }) { scene ->
                    SceneStudioCard(
                        project = project,
                        scene = scene,
                        aspect = aspect,
                        isTaskBusy = activeSceneTaskId == scene.id,
                        isPlayingAudio = playingSceneAudioId == scene.id,
                        onEdit = { editingScene = scene },
                        onGenerateVoice = { onGenerateSceneVoice(scene) },
                        onGenerateImage = { onGenerateSceneImage(scene) },
                        onPickPhoto = {
                            pendingPhotoTargetScene = scene
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onToggleAudio = { onToggleAudioPlayback(scene) }
                    )
                }
            }
        }
    }

    editingScene?.let { scene ->
        EditSceneDialog(
            scene = scene,
            onDismiss = { editingScene = null },
            onSave = { title, desc, narration, dialogue, visualPrompt, characterName, durationSec ->
                onEditScene(scene, title, desc, narration, dialogue, visualPrompt, characterName, durationSec)
                editingScene = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SceneStudioCard(
    project: VideoProjectEntity,
    scene: SceneEntity,
    aspect: AspectRatioOption,
    isTaskBusy: Boolean,
    isPlayingAudio: Boolean,
    onEdit: () -> Unit,
    onGenerateVoice: () -> Unit,
    onGenerateImage: () -> Unit,
    onPickPhoto: () -> Unit,
    onToggleAudio: () -> Unit
) {
    val imageStatus = AssetStatus.fromName(scene.imageStatus)
    val audioStatus = AssetStatus.fromName(scene.audioStatus)
    val hasImageFile = scene.imagePath?.let { File(it).exists() } == true
    val hasAudioFile = scene.audioPath?.let { File(it).exists() } == true

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioOutline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("scene_card_${scene.sceneIndex}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Scene ${scene.sceneIndex + 1}: ${scene.title}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = StudioTextPrimary
                    )
                    Text(
                        text = "${scene.characterName} (${scene.characterVoice.ifBlank { project.narratorVoice }}) • ${scene.durationSeconds}s",
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioCyan
                    )
                }

                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("edit_scene_${scene.sceneIndex}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit Scene ${scene.sceneIndex + 1}",
                        tint = StudioTextSecondary
                    )
                }
            }

            if (hasImageFile) {
                AsyncImage(
                    model = File(scene.imagePath!!),
                    contentDescription = "Scene ${scene.sceneIndex + 1} Visual",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspect.aspectFloat.coerceIn(0.65f, 1.8f))
                        .clip(RoundedCornerShape(12.dp))
                        .background(StudioSurfaceElevated)
                )
            }

            if (scene.sceneDescription.isNotBlank()) {
                Text(
                    text = scene.sceneDescription,
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextMuted
                )
            }

            if (scene.narrationText.isNotBlank()) {
                Text(
                    text = "Narration: ${scene.narrationText}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudioTextPrimary
                )
            }

            if (scene.dialogueText.isNotBlank()) {
                Text(
                    text = "Dialogue: ${scene.dialogueText}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudioCyan
                )
            }

            if (scene.visualPrompt.isNotBlank()) {
                Text(
                    text = "Visual Prompt: ${scene.visualPrompt}",
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioTextSecondary
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChipPill(
                    label = "Visual: ${imageStatus.label}",
                    isPositive = imageStatus.isReady() && hasImageFile,
                    isError = imageStatus == AssetStatus.ERROR
                )
                StatusChipPill(
                    label = "Voice: ${audioStatus.label}",
                    isPositive = audioStatus.isReady() && hasAudioFile,
                    isError = audioStatus == AssetStatus.ERROR
                )
            }

            if (!scene.errorMessage.isNullOrBlank()) {
                Text(
                    text = scene.errorMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioRose
                )
            }

            if (isTaskBusy) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = StudioCyan)
                    Text(
                        text = "Processing Gemini request...",
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioCyan
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onGenerateImage,
                    enabled = !isTaskBusy,
                    border = BorderStroke(1.dp, StudioPurple.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("scene_ai_image_${scene.sceneIndex}")
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, tint = StudioPurple, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("AI Image", color = StudioTextPrimary)
                }

                OutlinedButton(
                    onClick = onPickPhoto,
                    enabled = !isTaskBusy,
                    border = BorderStroke(1.dp, StudioOutline),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("scene_import_photo_${scene.sceneIndex}")
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import Photo", color = StudioTextPrimary)
                }

                OutlinedButton(
                    onClick = onGenerateVoice,
                    enabled = !isTaskBusy,
                    border = BorderStroke(1.dp, StudioBlue.copy(alpha = 0.75f)),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("scene_ai_voice_${scene.sceneIndex}")
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("AI Voice", color = StudioTextPrimary)
                }

                if (hasAudioFile) {
                    Button(
                        onClick = onToggleAudio,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isPlayingAudio) StudioRose else StudioBlueContainer,
                            contentColor = StudioTextPrimary
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("scene_play_audio_${scene.sceneIndex}")
                    ) {
                        Icon(
                            imageVector = if (isPlayingAudio) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlayingAudio) "Stop Audio" else "Play Audio",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isPlayingAudio) "Stop" else "Play Audio")
                    }
                }
            }
        }
    }
}

@Composable
private fun EditSceneDialog(
    scene: SceneEntity,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String, Int) -> Unit
) {
    var title by remember(scene.id) { mutableStateOf(scene.title) }
    var description by remember(scene.id) { mutableStateOf(scene.sceneDescription) }
    var narration by remember(scene.id) { mutableStateOf(scene.narrationText) }
    var dialogue by remember(scene.id) { mutableStateOf(scene.dialogueText) }
    var visualPrompt by remember(scene.id) { mutableStateOf(scene.visualPrompt) }
    var characterName by remember(scene.id) { mutableStateOf(scene.characterName) }
    var durationText by remember(scene.id) { mutableStateOf(scene.durationSeconds.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSurface,
        title = {
            Text(
                text = "Edit Scene ${scene.sceneIndex + 1}",
                color = StudioTextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Scene Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = characterName,
                    onValueChange = { characterName = it },
                    label = { Text("Character Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Scene Description") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = narration,
                    onValueChange = { narration = it },
                    label = { Text("Narration") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = dialogue,
                    onValueChange = { dialogue = it },
                    label = { Text("Dialogue") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = visualPrompt,
                    onValueChange = { visualPrompt = it },
                    label = { Text("Visual Prompt") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = durationText,
                    onValueChange = { value -> durationText = value.filter { it.isDigit() } },
                    label = { Text("Duration (seconds)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val dur = durationText.toIntOrNull() ?: scene.durationSeconds
                    onSave(title, description, narration, dialogue, visualPrompt, characterName, dur)
                }
            ) {
                Text("Save", color = StudioCyan)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = StudioTextSecondary)
            }
        }
    )
}
