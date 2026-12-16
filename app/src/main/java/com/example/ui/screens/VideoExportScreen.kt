package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.local.VideoProjectEntity
import com.example.data.local.VideoProjectWithScenes
import com.example.domain.model.AspectRatioOption
import com.example.domain.model.AssetStatus
import com.example.domain.model.VideoClipStatus
import com.example.media.Mp4VideoExporter
import com.example.ui.ExportJobState
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBackground
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioPurple
import com.example.ui.theme.StudioRose
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import kotlinx.coroutines.delay
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoExportScreen(
    projectWithScenes: VideoProjectWithScenes,
    exportJob: ExportJobState,
    statusMessage: String?,
    errorMessage: String?,
    onBack: () -> Unit,
    onToggleMotionFallbackConsent: (Boolean) -> Unit,
    onUpdateRenderOptions: (VideoProjectEntity, Boolean, Boolean) -> Unit,
    onImportBgm: (Uri) -> Unit,
    onClearBgm: () -> Unit,
    onImportAmbience: (Uri) -> Unit,
    onClearAmbience: () -> Unit,
    onExportMp4: () -> Unit,
    onCancelExport: () -> Unit,
    onSaveToPhone: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val project = projectWithScenes.project
    val scenes = projectWithScenes.orderedScenes
    val aspect = AspectRatioOption.fromCode(project.aspectRatio)
    val exportedFile = project.exportedVideoPath?.let(::File)?.takeIf { it.exists() && it.length() > 0L }

    val readyAiClips = scenes.count { VideoClipStatus.fromName(it.videoClipStatus).isReady() }
    val readyAudio = scenes.count { AssetStatus.fromName(it.audioStatus).isReady() }
    val eligibilityError = remember(project, scenes) {
        Mp4VideoExporter.validateExportEligibility(project, scenes)
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onImportBgm(uri) }

    val ambiencePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onImportAmbience(uri) }

    Scaffold(
        containerColor = StudioBackground,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = StudioSurface),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("export_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = StudioTextPrimary
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "Preview & Export 720p MP4",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = StudioTextPrimary
                        )
                        Text(
                            text = "${aspect.code} (${aspect.videoWidth}x${aspect.videoHeight}) • AI Clips $readyAiClips/${scenes.size} • Audio $readyAudio/${scenes.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioCyan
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

                if (eligibilityError != null || !exportJob.warningMessage.isNullOrBlank()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = StudioAmber.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, StudioAmber.copy(alpha = 0.45f))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = eligibilityError ?: exportJob.warningMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioTextPrimary
                                )
                                if (eligibilityError != null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Allow Image-Motion Fallback",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = StudioAmber
                                        )
                                        Switch(
                                            checked = project.useMotionFallbackConsent,
                                            onCheckedChange = onToggleMotionFallbackConsent,
                                            modifier = Modifier.testTag("export_consent_switch")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Render Options Card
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
                                text = "Render & Mix Options",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = StudioTextPrimary
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Cinematic Pan, Zoom & Transitions",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = StudioTextPrimary
                                    )
                                    Text(
                                        text = "Motion & crossfades for image scenes",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StudioTextMuted
                                    )
                                }
                                Switch(
                                    checked = project.cinematicMotionEnabled,
                                    onCheckedChange = { enabled ->
                                        onUpdateRenderOptions(project, project.subtitlesEnabled, enabled)
                                    },
                                    modifier = Modifier.testTag("toggle_cinematic_motion")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Subtitles Overlay",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = StudioTextPrimary
                                    )
                                    Text(
                                        text = "Render narration & dialogue captions",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StudioTextMuted
                                    )
                                }
                                Switch(
                                    checked = project.subtitlesEnabled,
                                    onCheckedChange = { enabled ->
                                        onUpdateRenderOptions(project, enabled, project.cinematicMotionEnabled)
                                    },
                                    modifier = Modifier.testTag("toggle_subtitles")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                                    border = BorderStroke(1.dp, StudioBlue.copy(alpha = 0.7f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("pick_bgm_button")
                                ) {
                                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (project.backgroundMusicPath != null) "Change Music" else "Add Background Music",
                                        color = StudioTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (project.backgroundMusicPath != null) {
                                    IconButton(
                                        onClick = onClearBgm,
                                        modifier = Modifier.testTag("clear_bgm_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Clear,
                                            contentDescription = "Remove Background Music",
                                            tint = StudioRose
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { ambiencePickerLauncher.launch(arrayOf("audio/*")) },
                                    border = BorderStroke(1.dp, StudioPurple.copy(alpha = 0.7f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("pick_ambience_button")
                                ) {
                                    Icon(Icons.Rounded.SurroundSound, contentDescription = null, tint = StudioPurple, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (project.ambiencePath != null) "Change Ambience" else "Add Ambience Track",
                                        color = StudioTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (project.ambiencePath != null) {
                                    IconButton(
                                        onClick = onClearAmbience,
                                        modifier = Modifier.testTag("clear_ambience_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Clear,
                                            contentDescription = "Remove Ambience Track",
                                            tint = StudioRose
                                        )
                                    }
                                }
                            }

                            if (exportJob.isExporting && exportJob.projectId == project.id) {
                                val progress = exportJob.progress
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = progress?.let { "${it.phase} (${it.currentScene}/${it.totalScenes})" }
                                            ?: "Rendering 720p MP4...",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = StudioCyan
                                    )
                                    LinearProgressIndicator(
                                        progress = { (progress?.progress ?: 0f).coerceIn(0f, 1f) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(4.dp)),
                                        color = StudioPurple,
                                        trackColor = StudioSurfaceElevated
                                    )
                                    OutlinedButton(
                                        onClick = onCancelExport,
                                        border = BorderStroke(1.dp, StudioRose),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("cancel_export_button")
                                    ) {
                                        Text("Cancel Export", color = StudioRose)
                                    }
                                }
                            } else {
                                StudioGradientButton(
                                    text = if (exportedFile != null) "Re-render 720p MP4" else "Render 720p MP4",
                                    icon = Icons.Rounded.MovieCreation,
                                    enabled = eligibilityError == null,
                                    onClick = onExportMp4,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("export_mp4_button")
                                )
                            }

                            Text(
                                text = stringResource(R.string.free_tier_policy),
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextMuted
                            )
                        }
                    }
                }

                // Real MP4 Video Preview & Save-to-Phone Card
                if (exportedFile != null) {
                    item {
                        key(exportedFile.absolutePath, exportedFile.lastModified()) {
                            Mp4PreviewPlayerCard(
                                videoFile = exportedFile,
                                aspect = aspect,
                                savedGalleryUri = project.exportedGalleryUri,
                                onSaveToPhone = onSaveToPhone,
                                onShare = {
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        exportedFile
                                    )
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "video/mp4"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share 720p MP4 Video"))
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Mp4PreviewPlayerCard(
    videoFile: File,
    aspect: AspectRatioOption,
    savedGalleryUri: String?,
    onSaveToPhone: () -> Unit,
    onShare: () -> Unit
) {
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var durationMs by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableIntStateOf(0) }

    LaunchedEffect(videoFile.absolutePath, isPlaying) {
        while (isPlaying) {
            val view = videoViewRef
            if (view != null) {
                positionMs = runCatching { view.currentPosition }.getOrDefault(positionMs)
                if (!view.isPlaying && durationMs > 0 && positionMs >= durationMs - 250) {
                    isPlaying = false
                }
            }
            delay(250L)
        }
    }

    DisposableEffect(videoFile.absolutePath) {
        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
        }
    }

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
                text = "Video Preview (${aspect.code} 720p MP4)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = StudioTextPrimary
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspect.aspectFloat.coerceIn(0.56f, 1.8f))
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            setVideoPath(videoFile.absolutePath)
                            setOnPreparedListener { mp ->
                                durationMs = mp.duration.coerceAtLeast(1)
                                seekTo(100)
                            }
                            setOnCompletionListener {
                                isPlaying = false
                                positionMs = durationMs
                            }
                            videoViewRef = this
                        }
                    },
                    update = { view ->
                        videoViewRef = view
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            Slider(
                value = if (durationMs > 0) positionMs.toFloat().coerceIn(0f, durationMs.toFloat()) else 0f,
                onValueChange = { pos ->
                    positionMs = pos.toInt()
                    videoViewRef?.seekTo(positionMs)
                },
                valueRange = 0f..durationMs.coerceAtLeast(1).toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = StudioCyan,
                    activeTrackColor = StudioPurple,
                    inactiveTrackColor = StudioOutline
                ),
                modifier = Modifier.testTag("video_preview_seek")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        val view = videoViewRef ?: return@Button
                        if (isPlaying) {
                            view.pause()
                            isPlaying = false
                        } else {
                            if (positionMs >= durationMs - 200) {
                                view.seekTo(0)
                                positionMs = 0
                            }
                            view.start()
                            isPlaying = true
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioPurple),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("video_play_pause_button")
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isPlaying) "Pause" else "Play")
                }

                OutlinedButton(
                    onClick = {
                        val view = videoViewRef ?: return@OutlinedButton
                        view.seekTo(0)
                        positionMs = 0
                        view.start()
                        isPlaying = true
                    },
                    border = BorderStroke(1.dp, StudioOutline),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("video_replay_button")
                ) {
                    Icon(Icons.Rounded.Replay, contentDescription = "Replay", tint = StudioCyan)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onSaveToPhone,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (savedGalleryUri != null) StudioEmerald else StudioBlue
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("save_to_phone_button")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (savedGalleryUri != null) "Saved in Movies" else "Save MP4",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onShare,
                    border = BorderStroke(1.dp, StudioCyan),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("share_mp4_button")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Share MP4", color = StudioTextPrimary, maxLines = 1)
                }
            }
        }
    }
}
