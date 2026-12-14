package com.example.ui.screens

import android.content.Intent
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.example.data.local.VideoProjectWithScenes
import com.example.domain.model.AspectRatioOption
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBackground
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioPurple
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import kotlinx.coroutines.delay
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoPreviewScreen(
    projectWithScenes: VideoProjectWithScenes,
    warningMessage: String?,
    infoBanner: String?,
    errorMessage: String?,
    onBack: () -> Unit,
    onSaveToGallery: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val project = projectWithScenes.project
    val aspect = AspectRatioOption.fromCode(project.aspectRatio)
    val mp4File = project.exportedVideoPath?.let { File(it) }?.takeIf { it.exists() }

    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var durationMs by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableIntStateOf(0) }

    LaunchedEffect(isPlaying, videoViewRef) {
        while (isPlaying) {
            videoViewRef?.let { view ->
                positionMs = view.currentPosition
                if (!view.isPlaying && positionMs >= (durationMs - 250).coerceAtLeast(0)) {
                    isPlaying = false
                }
            }
            delay(250)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
        }
    }

    Scaffold(
        containerColor = StudioBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "MP4 Preview & Export",
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioTextPrimary
                        )
                        Text(
                            text = project.title,
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioCyan
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Studio",
                            tint = StudioTextPrimary
                        )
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
                    .widthIn(max = 700.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (!warningMessage.isNullOrBlank()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = StudioAmber.copy(alpha = 0.14f)),
                            border = BorderStroke(1.dp, StudioAmber.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = warningMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioAmber,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                if (!infoBanner.isNullOrBlank()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = StudioEmerald.copy(alpha = 0.14f)),
                            border = BorderStroke(1.dp, StudioEmerald.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = infoBanner,
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioEmerald,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    item {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                if (mp4File == null) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = StudioSurfaceElevated),
                            border = BorderStroke(1.dp, StudioOutline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No exported MP4 found yet. Return to the Studio screen and tap 'Assemble & Export MP4'.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioTextSecondary,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = Color.Black),
                            border = BorderStroke(1.dp, StudioPurple.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color.Black),
                                contentAlignment = Alignment.Center
                            ) {
                                AndroidView(
                                    factory = { ctx ->
                                        VideoView(ctx).apply {
                                            setVideoPath(mp4File.absolutePath)
                                            setOnPreparedListener { mp ->
                                                durationMs = mp.duration
                                                mp.isLooping = false
                                                seekTo(100)
                                            }
                                            setOnCompletionListener {
                                                isPlaying = false
                                                positionMs = durationMs
                                            }
                                            videoViewRef = this
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(aspect.aspectFloat)
                                        .clip(RoundedCornerShape(16.dp))
                                )
                            }
                        }
                    }

                    // Custom Playback Controls
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = StudioSurfaceElevated),
                            border = BorderStroke(1.dp, StudioOutline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Slider(
                                    value = if (durationMs > 0) positionMs.toFloat() / durationMs.toFloat() else 0f,
                                    onValueChange = { frac ->
                                        val seekMs = (frac * durationMs).toInt()
                                        positionMs = seekMs
                                        videoViewRef?.seekTo(seekMs)
                                    },
                                    colors = SliderDefaults.colors(
                                        thumbColor = StudioCyan,
                                        activeTrackColor = StudioPurple
                                    )
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${formatMs(positionMs)} / ${formatMs(durationMs)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = StudioTextSecondary
                                    )
                                    Text(
                                        text = "${aspect.videoWidth}x${aspect.videoHeight} • ${mp4File.length() / 1024} KB",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioCyan
                                    )
                                }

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
                                                view.start()
                                                isPlaying = true
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = StudioPurple),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("preview_play_pause_button")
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
                                            view.start()
                                            positionMs = 0
                                            isPlaying = true
                                        },
                                        border = BorderStroke(1.dp, StudioOutline),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(Icons.Rounded.Replay, contentDescription = "Replay")
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Replay")
                                    }
                                }
                            }
                        }
                    }

                    // Download & Share Actions
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            StudioGradientButton(
                                text = "Download MP4 to Movies Gallery",
                                icon = Icons.Rounded.Download,
                                onClick = onSaveToGallery,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("download_mp4_button")
                            )

                            OutlinedButton(
                                onClick = {
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        mp4File
                                    )
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "video/mp4"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        putExtra(Intent.EXTRA_SUBJECT, project.title)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share MP4 Video"))
                                },
                                border = BorderStroke(1.dp, StudioBlue),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("share_mp4_button")
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Share MP4 File", color = StudioTextPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatMs(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%02d:%02d".format(min, sec)
}
