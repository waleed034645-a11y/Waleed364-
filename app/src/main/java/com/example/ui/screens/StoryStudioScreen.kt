package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.domain.model.DiscoveredVideoModelsInfo
import com.example.domain.model.GenerationMode
import com.example.domain.model.VideoCategory
import com.example.domain.model.VideoClipStatus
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
    videoModelsInfo: DiscoveredVideoModelsInfo,
    batchJob: BatchJobState,
    activeSceneTaskId: String?,
    playingSceneAudioId: String?,
    statusMessage: String?,
    errorMessage: String?,
    onBack: () -> Unit,
    onOpenVoices: () -> Unit,
    onOpenVideoCreation: () -> Unit,
    onToggleMotionFallbackConsent: (Boolean) -> Unit,
    onEditCharacterBible: (String, String) -> Unit,
    onEditScene: (SceneEntity, String, String, String, String, String, String, Int) -> Unit,
    onChangeSceneVideoMode: (SceneEntity, GenerationMode) -> Unit,
    onGenerateSceneAiClip: (SceneEntity) -> Unit,
    onGenerateSceneVoice: (SceneEntity) -> Unit,
    onGenerateSceneImage: (SceneEntity) -> Unit,
    onImportSceneImage: (SceneEntity, Uri) -> Unit,
    onImportSceneSfx: (SceneEntity, Uri) -> Unit,
    onToggleAudioPlayback: (SceneEntity, Boolean) -> Unit,
    onStartAiClipsQueue: () -> Unit,
    onStartBatchAll: (Boolean) -> Unit,
    onPauseBatch: () -> Unit
) {
    BackHandler(onBack = onBack)

    val project = projectWithScenes.project
    val scenes = projectWithScenes.orderedScenes
    val aspect = AspectRatioOption.fromCode(project.aspectRatio)
    val language = VideoLanguage.fromName(project.language)
    val category = VideoCategory.fromName(project.category)

    var editingScene by remember { mutableStateOf<SceneEntity?>(null) }
    var editingBible by remember { mutableStateOf(false) }
    var pendingPhotoTargetScene by remember { mutableStateOf<SceneEntity?>(null) }
    var pendingSfxTargetScene by remember { mutableStateOf<SceneEntity?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val target = pendingPhotoTargetScene
        pendingPhotoTargetScene = null
        if (uri != null && target != null) {
            onImportSceneImage(target, uri)
        }
    }

    val sfxPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val target = pendingSfxTargetScene
        pendingSfxTargetScene = null
        if (uri != null && target != null) {
            onImportSceneSfx(target, uri)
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
                        val durLabel = if (project.isInstantTenSecond) "10 sec" else "${project.durationMinutes} min"
                        Text(
                            text = "${category.displayName} • $durLabel • ${language.displayName} • ${aspect.code}",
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

                // Video Model Discovery + Image-Motion Fallback Consent Banner
                item {
                    val accent = if (videoModelsInfo.freeEligible) StudioEmerald else StudioAmber
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = accent.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (videoModelsInfo.freeEligible) {
                                    "Free AI Video Engine Ready (${videoModelsInfo.recommendedModel ?: "Active"})"
                                } else {
                                    "Free video generation is currently unavailable"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = accent
                            )
                            Text(
                                text = videoModelsInfo.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Consent to Image-Motion Fallback",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = StudioTextPrimary
                                    )
                                    Text(
                                        text = "Allow exporting with reference images + pan/zoom motion when free AI video clips aren't available.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StudioTextMuted
                                    )
                                }
                                Switch(
                                    checked = project.useMotionFallbackConsent,
                                    onCheckedChange = onToggleMotionFallbackConsent,
                                    modifier = Modifier.testTag("consent_motion_fallback_switch")
                                )
                            }
                        }
                    }
                }

                // Character Consistency & Pipeline Controls Card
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Character Consistency & Visual Bible",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = StudioTextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { editingBible = true },
                                    modifier = Modifier.testTag("edit_character_bible_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit Character Bible",
                                        tint = StudioTextSecondary
                                    )
                                }
                            }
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
                                Button(
                                    onClick = onStartAiClipsQueue,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = StudioBlueContainer,
                                        contentColor = StudioTextPrimary
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("generate_all_clips_button")
                                ) {
                                    Icon(Icons.Rounded.Videocam, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Generate All AI Video Clips (Scene Queue)")
                                }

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
                                        Text("Voices + Ref Images", maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                                    Text("Voices & Mixer", color = StudioTextPrimary, maxLines = 1)
                                }

                                StudioGradientButton(
                                    text = "Preview & Export MP4",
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
                        playingSceneAudioId = playingSceneAudioId,
                        onEdit = { editingScene = scene },
                        onChangeVideoMode = { mode -> onChangeSceneVideoMode(scene, mode) },
                        onGenerateAiClip = { onGenerateSceneAiClip(scene) },
                        onGenerateVoice = { onGenerateSceneVoice(scene) },
                        onGenerateImage = { onGenerateSceneImage(scene) },
                        onPickPhoto = {
                            pendingPhotoTargetScene = scene
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onPickSfx = {
                            pendingSfxTargetScene = scene
                            sfxPickerLauncher.launch(arrayOf("audio/*"))
                        },
                        onToggleAudio = { preferDialogue -> onToggleAudioPlayback(scene, preferDialogue) }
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

    if (editingBible) {
        EditCharacterBibleDialog(
            initialCharacterBible = project.characterBible,
            initialVisualStyle = project.visualStyle,
            onDismiss = { editingBible = false },
            onSave = { bible, style ->
                onEditCharacterBible(bible, style)
                editingBible = false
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
    playingSceneAudioId: String?,
    onEdit: () -> Unit,
    onChangeVideoMode: (GenerationMode) -> Unit,
    onGenerateAiClip: () -> Unit,
    onGenerateVoice: () -> Unit,
    onGenerateImage: () -> Unit,
    onPickPhoto: () -> Unit,
    onPickSfx: () -> Unit,
    onToggleAudio: (Boolean) -> Unit
) {
    val clipStatus = VideoClipStatus.fromName(scene.videoClipStatus)
    val imageStatus = AssetStatus.fromName(scene.imageStatus)
    val narrationStatus = AssetStatus.fromName(scene.audioStatus)
    val dialogueStatus = AssetStatus.fromName(scene.dialogueAudioStatus)
    val mode = GenerationMode.fromName(scene.videoGenerationMode)

    val hasClipFile = scene.videoClipPath?.let { File(it).exists() && File(it).length() > 0L } == true
    val hasImageFile = scene.imagePath?.let { File(it).exists() } == true
    val hasNarrationFile = scene.audioPath?.let { File(it).exists() } == true
    val hasDialogueFile = scene.dialogueAudioPath?.let { File(it).exists() } == true
    val hasSfxFile = scene.sfxAudioPath?.let { File(it).exists() } == true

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
                    contentDescription = "Scene ${scene.sceneIndex + 1} Reference Visual",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspect.aspectFloat.coerceIn(0.65f, 1.8f))
                        .clip(RoundedCornerShape(12.dp))
                        .background(StudioSurfaceElevated)
                )
            }

            // Video Generation Mode Selector (Text-to-Video vs Image-to-Video)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GenerationMode.entries.forEach { option ->
                    val selected = mode == option
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) StudioPurpleContainer else StudioSurfaceElevated,
                        border = BorderStroke(1.dp, if (selected) StudioPurple else StudioOutline),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !isTaskBusy) { onChangeVideoMode(option) }
                            .testTag(
                                if (option == GenerationMode.TEXT_TO_VIDEO) {
                                    "scene_mode_t2v_${scene.sceneIndex}"
                                } else {
                                    "scene_mode_i2v_${scene.sceneIndex}"
                                }
                            )
                    ) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) StudioTextPrimary else StudioTextSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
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

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusChipPill(
                    label = "AI Clip: ${clipStatus.label}",
                    isPositive = clipStatus.isReady() && hasClipFile,
                    isError = clipStatus == VideoClipStatus.FAILED || clipStatus == VideoClipStatus.UNAVAILABLE
                )
                StatusChipPill(
                    label = "Ref Image: ${imageStatus.label}",
                    isPositive = imageStatus.isReady() && hasImageFile,
                    isError = imageStatus == AssetStatus.ERROR
                )
                StatusChipPill(
                    label = "Narration: ${narrationStatus.label}",
                    isPositive = narrationStatus.isReady() && hasNarrationFile,
                    isError = narrationStatus == AssetStatus.ERROR
                )
                if (scene.dialogueText.isNotBlank()) {
                    StatusChipPill(
                        label = "Dialogue: ${dialogueStatus.label}",
                        isPositive = dialogueStatus.isReady() && hasDialogueFile,
                        isError = dialogueStatus == AssetStatus.ERROR
                    )
                }
                if (hasSfxFile) {
                    StatusChipPill(label = "SFX Ready", isPositive = true)
                }
            }

            val combinedError = scene.videoErrorMessage ?: scene.errorMessage
            if (!combinedError.isNullOrBlank()) {
                Text(
                    text = combinedError,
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
                        text = "Processing AI request...",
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
                    onClick = onGenerateAiClip,
                    enabled = !isTaskBusy,
                    border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.75f)),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("scene_ai_clip_${scene.sceneIndex}")
                ) {
                    Icon(Icons.Rounded.Videocam, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (clipStatus == VideoClipStatus.FAILED) "Retry AI Clip" else "Generate AI Clip",
                        color = StudioTextPrimary
                    )
                }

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
                    Text("AI Voices", color = StudioTextPrimary)
                }

                OutlinedButton(
                    onClick = onPickSfx,
                    enabled = !isTaskBusy,
                    border = BorderStroke(1.dp, StudioOutline),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("scene_import_sfx_${scene.sceneIndex}")
                ) {
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = StudioAmber, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (hasSfxFile) "Replace SFX" else "Add SFX", color = StudioTextPrimary)
                }

                if (hasNarrationFile) {
                    val isPlaying = playingSceneAudioId == scene.id
                    Button(
                        onClick = { onToggleAudio(false) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isPlaying) StudioRose else StudioBlueContainer,
                            contentColor = StudioTextPrimary
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("scene_play_audio_${scene.sceneIndex}")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Stop Narration" else "Play Narration",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isPlaying) "Stop" else "Narration")
                    }
                }

                if (hasDialogueFile) {
                    val isPlaying = playingSceneAudioId == "${scene.id}_dial"
                    Button(
                        onClick = { onToggleAudio(true) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isPlaying) StudioRose else StudioPurpleContainer,
                            contentColor = StudioTextPrimary
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("scene_play_dialogue_${scene.sceneIndex}")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Stop Dialogue" else "Play Dialogue",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isPlaying) "Stop" else "Dialogue")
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

@Composable
private fun EditCharacterBibleDialog(
    initialCharacterBible: String,
    initialVisualStyle: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var characterBible by remember(initialCharacterBible) { mutableStateOf(initialCharacterBible) }
    var visualStyle by remember(initialVisualStyle) { mutableStateOf(initialVisualStyle) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSurface,
        title = {
            Text("Edit Character & Style Bible", color = StudioTextPrimary)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = characterBible,
                    onValueChange = { characterBible = it },
                    label = { Text("Character Appearance Lock") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = visualStyle,
                    onValueChange = { visualStyle = it },
                    label = { Text("Visual Art Style") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(characterBible, visualStyle) }) {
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
