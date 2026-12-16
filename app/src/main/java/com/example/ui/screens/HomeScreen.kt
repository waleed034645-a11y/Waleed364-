package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.VideoProjectWithScenes
import com.example.domain.model.AspectRatioOption
import com.example.domain.model.AssetStatus
import com.example.domain.model.ProjectStatus
import com.example.domain.model.VideoDurationOption
import com.example.domain.model.VideoLanguage
import com.example.ui.HomePromptState
import com.example.ui.theme.StudioBackground
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioBlueContainer
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioPurple
import com.example.ui.theme.StudioPurpleContainer
import com.example.ui.theme.StudioRose
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    form: HomePromptState,
    projects: List<VideoProjectWithScenes>,
    isGeneratingStory: Boolean,
    storyStreamStatus: String,
    errorMessage: String?,
    onUpdateForm: ((HomePromptState) -> HomePromptState) -> Unit,
    onGenerateVideo: () -> Unit,
    onResumeProject: (String) -> Unit,
    onOpenExportScreen: (String) -> Unit,
    onDeleteProject: (String) -> Unit
) {
    Scaffold(
        containerColor = StudioBackground,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF0A0C20),
                            StudioBackground,
                            Color(0xFF0E1330)
                        )
                    )
                )
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(StudioSurfaceElevated)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_app_foreground),
                                contentDescription = stringResource(R.string.app_name),
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = StudioTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "AI Story • Gemini Voice • 720p MP4",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioCyan
                            )
                        }
                    }
                }

                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = StudioSurface,
                        border = BorderStroke(1.dp, StudioOutline)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Text(
                                text = "Video Prompt",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = StudioTextPrimary
                            )

                            OutlinedTextField(
                                value = form.prompt,
                                onValueChange = { text ->
                                    onUpdateForm { it.copy(prompt = text) }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("home_prompt_input"),
                                enabled = !isGeneratingStory,
                                minLines = 4,
                                maxLines = 8,
                                label = { Text("Enter story topic, characters, or script idea") },
                                placeholder = {
                                    Text("e.g., A brave young traveler crosses a glowing desert canyon at night to restore an ancient lantern.")
                                },
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = StudioPurple,
                                    unfocusedBorderColor = StudioOutline,
                                    focusedTextColor = StudioTextPrimary,
                                    unfocusedTextColor = StudioTextPrimary,
                                    focusedContainerColor = StudioSurfaceElevated,
                                    unfocusedContainerColor = StudioSurfaceElevated,
                                    focusedLabelColor = StudioCyan,
                                    unfocusedLabelColor = StudioTextSecondary
                                )
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Duration",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = StudioTextSecondary
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    VideoDurationOption.entries.forEach { option ->
                                        val selected = form.duration == option
                                        SelectorOptionChip(
                                            label = option.label,
                                            selected = selected,
                                            enabled = !isGeneratingStory,
                                            onClick = { onUpdateForm { it.copy(duration = option) } },
                                            modifier = Modifier.testTag("duration_chip_${option.minutes}")
                                        )
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Language",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = StudioTextSecondary
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    VideoLanguage.entries.forEach { lang ->
                                        val selected = form.language == lang
                                        SelectorOptionChip(
                                            label = lang.displayName,
                                            selected = selected,
                                            enabled = !isGeneratingStory,
                                            onClick = { onUpdateForm { it.copy(language = lang) } },
                                            modifier = Modifier.testTag("language_chip_${lang.name.lowercase()}")
                                        )
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Aspect Ratio",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = StudioTextSecondary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AspectRatioOption.entries.forEach { ratio ->
                                        val selected = form.aspectRatio == ratio
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (selected) StudioBlueContainer else StudioSurfaceElevated,
                                            border = BorderStroke(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = if (selected) StudioBlue else StudioOutline
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable(enabled = !isGeneratingStory) {
                                                    onUpdateForm { it.copy(aspectRatio = ratio) }
                                                }
                                                .testTag("aspect_ratio_${ratio.code.replace(':', '_')}")
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Text(
                                                    text = ratio.code,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (selected) StudioCyan else StudioTextPrimary
                                                )
                                                Text(
                                                    text = ratio.label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = StudioTextSecondary
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (!errorMessage.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = StudioRose.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, StudioRose.copy(alpha = 0.5f))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ErrorOutline,
                                            contentDescription = "Error",
                                            tint = StudioRose
                                        )
                                        Text(
                                            text = errorMessage,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = StudioTextPrimary
                                        )
                                    }
                                }
                            }

                            if (isGeneratingStory) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = StudioPurpleContainer,
                                    border = BorderStroke(1.dp, StudioPurple)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(24.dp),
                                            strokeWidth = 2.5.dp,
                                            color = StudioCyan
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Generating Story & Scenes...",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = StudioTextPrimary
                                            )
                                            if (storyStreamStatus.isNotBlank()) {
                                                Text(
                                                    text = storyStreamStatus,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = StudioTextSecondary
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            StudioGradientButton(
                                text = stringResource(R.string.cta_generate_video),
                                icon = Icons.Rounded.AutoAwesome,
                                enabled = !isGeneratingStory && form.prompt.isNotBlank(),
                                onClick = onGenerateVideo,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("generate_video_button")
                            )

                            Text(
                                text = stringResource(R.string.free_tier_policy),
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextMuted
                            )
                        }
                    }
                }

                if (projects.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            HorizontalDivider(color = StudioOutline.copy(alpha = 0.5f))
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Saved & Unfinished Projects",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = StudioTextPrimary
                            )
                        }
                    }

                    items(projects, key = { it.project.id }) { item ->
                        SavedProjectResumeCard(
                            item = item,
                            onResume = { onResumeProject(item.project.id) },
                            onOpenExport = { onOpenExportScreen(item.project.id) },
                            onDelete = { onDeleteProject(item.project.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectorOptionChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) StudioPurpleContainer else StudioSurfaceElevated,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) StudioPurple else StudioOutline
        ),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) StudioTextPrimary else StudioTextSecondary,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun SavedProjectResumeCard(
    item: VideoProjectWithScenes,
    onResume: () -> Unit,
    onOpenExport: () -> Unit,
    onDelete: () -> Unit
) {
    val project = item.project
    val scenes = item.orderedScenes
    val readyAudioCount = scenes.count { AssetStatus.fromName(it.audioStatus).isReady() }
    val readyImageCount = scenes.count { AssetStatus.fromName(it.imageStatus).isReady() }
    val status = ProjectStatus.fromName(project.status)
    val language = VideoLanguage.fromName(project.language).displayName

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioOutline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onResume)
            .testTag("saved_project_${project.id}")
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
                        text = project.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = StudioTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${project.durationMinutes} min • $language • ${project.aspectRatio} • ${scenes.size} scenes",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                ProjectStatusBadge(status = status)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Voice $readyAudioCount/${scenes.size} • Visuals $readyImageCount/${scenes.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioTextMuted
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!project.exportedVideoPath.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = StudioBlueContainer,
                            border = BorderStroke(1.dp, StudioBlue.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onOpenExport)
                                .testTag("open_export_${project.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Open MP4",
                                    tint = StudioCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "MP4",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StudioTextPrimary
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("delete_project_${project.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete project",
                            tint = StudioTextMuted
                        )
                    }
                }
            }
        }
    }
}
