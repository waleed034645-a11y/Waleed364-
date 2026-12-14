package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.VideoProjectWithScenes
import com.example.domain.model.AssetStatus
import com.example.domain.model.ProjectStatus
import com.example.domain.model.VideoCategory
import com.example.domain.model.VideoLanguage
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioPurple
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

private enum class ProjectFilter(val label: String) {
    ALL("All"),
    RESUMABLE("Resumable"),
    COMPLETED("Completed")
}

@Composable
fun ProjectsLibraryScreen(
    projects: List<VideoProjectWithScenes>,
    onOpenProject: (String) -> Unit,
    onOpenPreview: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var filter by remember { mutableStateOf(ProjectFilter.ALL) }

    val filtered = remember(projects, filter) {
        when (filter) {
            ProjectFilter.ALL -> projects
            ProjectFilter.RESUMABLE -> projects.filter {
                val st = ProjectStatus.fromName(it.project.status)
                st != ProjectStatus.COMPLETED
            }
            ProjectFilter.COMPLETED -> projects.filter {
                ProjectStatus.fromName(it.project.status) == ProjectStatus.COMPLETED
            }
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "Saved Video Projects",
                    style = MaterialTheme.typography.headlineMedium,
                    color = StudioTextPrimary
                )
                Text(
                    text = "All projects and scene progress are saved locally on-device so interrupted builds can resume.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProjectFilter.entries.forEach { item ->
                        FilterChip(
                            selected = filter == item,
                            onClick = { filter = item },
                            label = { Text(item.label) }
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = StudioSurface),
                        border = BorderStroke(1.dp, StudioOutline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_empty_studio),
                                contentDescription = "No saved projects",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                            Text(
                                text = "No projects in this view",
                                style = MaterialTheme.typography.titleMedium,
                                color = StudioTextPrimary
                            )
                            Text(
                                text = "Create a video from the Studio or Create tab to start saving scenes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextMuted
                            )
                        }
                    }
                }
            } else {
                items(filtered, key = { it.project.id }) { item ->
                    val status = ProjectStatus.fromName(item.project.status)
                    val ordered = item.orderedScenes
                    val readyCount = ordered.count {
                        AssetStatus.fromName(it.imageStatus).isReady() &&
                            AssetStatus.fromName(it.audioStatus).isReady()
                    }
                    val fraction = if (ordered.isNotEmpty()) readyCount.toFloat() / ordered.size else 0f

                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = StudioSurfaceElevated),
                        border = BorderStroke(1.dp, StudioOutline),
                        modifier = Modifier.fillMaxWidth()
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
                                        text = item.project.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = StudioTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${VideoCategory.fromName(item.project.category).displayName} • " +
                                            "${VideoLanguage.fromName(item.project.language).displayName} • " +
                                            "${item.project.durationMinutes}m • ${item.project.aspectRatio}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StudioTextSecondary
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    ProjectStatusBadge(status = status)
                                    IconButton(onClick = { onDeleteProject(item.project.id) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete project",
                                            tint = StudioTextMuted
                                        )
                                    }
                                }
                            }

                            LinearProgressIndicator(
                                progress = { fraction },
                                color = StudioPurple,
                                trackColor = StudioOutline,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                            Text(
                                text = "$readyCount / ${ordered.size} scenes fully prepared",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextMuted
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { onOpenProject(item.project.id) },
                                    colors = ButtonDefaults.buttonColors(containerColor = StudioPurple),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (status == ProjectStatus.PAUSED) "Resume" else "Open Studio")
                                }

                                if (!item.project.exportedVideoPath.isNullOrBlank()) {
                                    OutlinedButton(
                                        onClick = { onOpenPreview(item.project.id) },
                                        border = BorderStroke(1.dp, StudioEmerald),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                    ) {
                                        Text("Preview MP4", color = StudioEmerald)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
