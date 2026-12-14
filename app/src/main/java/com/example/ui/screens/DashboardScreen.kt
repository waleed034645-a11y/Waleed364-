package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.VideoProjectWithScenes
import com.example.domain.model.AssetStatus
import com.example.domain.model.ProjectStatus
import com.example.domain.model.VideoCategory
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBackground
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioPurple
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@Composable
fun DashboardScreen(
    projects: List<VideoProjectWithScenes>,
    onGenerateVideoClick: () -> Unit,
    onCategorySelected: (VideoCategory) -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenPreview: (String) -> Unit,
    onOpenQuotas: () -> Unit,
    modifier: Modifier = Modifier
) {
    val resumableProjects = projects.filter { item ->
        val status = ProjectStatus.fromName(item.project.status)
        status == ProjectStatus.PAUSED || status == ProjectStatus.GENERATING ||
            (status == ProjectStatus.DRAFT && item.scenes.isNotEmpty())
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Studio Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            color = StudioTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.studio_tagline),
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioCyan
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = StudioSurfaceElevated,
                        border = BorderStroke(1.dp, StudioOutline),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onOpenQuotas)
                    ) {
                        Text(
                            text = "Free Limits",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioTextSecondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // Hero Generate Card
            item {
                Card(
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = StudioSurface),
                    border = BorderStroke(1.dp, StudioPurple.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Image(
                            painter = painterResource(id = R.drawable.img_studio_hero),
                            contentDescription = "AI Video Studio Atmosphere",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(236.dp)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(236.dp)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            StudioBackground.copy(alpha = 0.25f),
                                            StudioBackground.copy(alpha = 0.85f),
                                            StudioBackground.copy(alpha = 0.98f)
                                        )
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp)
                                .align(Alignment.BottomStart),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = StudioPurple.copy(alpha = 0.28f),
                                border = BorderStroke(1.dp, StudioPurple.copy(alpha = 0.65f))
                            ) {
                                Text(
                                    text = "9:16 • 16:9 • 1:1 | 1–30 Min MP4",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Text(
                                text = "Scene-Based Long Video Studio",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White
                            )
                            Text(
                                text = "Create multi-scene stories in Urdu, Roman Urdu, Hindi & English with character lock, TTS voice & MP4 export.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            StudioGradientButton(
                                text = stringResource(R.string.cta_generate_video),
                                icon = Icons.Rounded.MovieCreation,
                                onClick = onGenerateVideoClick,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("dashboard_generate_video_button")
                            )
                        }
                    }
                }
            }

            // Firebase AI availability notice
            item {
                FirebaseNoticeBanner()
            }

            // Resume Interrupted Jobs
            if (resumableProjects.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Resume Interrupted Jobs",
                            style = MaterialTheme.typography.titleLarge,
                            color = StudioTextPrimary
                        )
                        resumableProjects.take(3).forEach { item ->
                            val ordered = item.orderedScenes
                            val readyCount = ordered.count {
                                AssetStatus.fromName(it.imageStatus).isReady() &&
                                    AssetStatus.fromName(it.audioStatus).isReady()
                            }
                            val progress = if (ordered.isNotEmpty()) {
                                readyCount.toFloat() / ordered.size.toFloat()
                            } else 0f

                            Card(
                                shape = MaterialTheme.shapes.medium,
                                colors = CardDefaults.cardColors(containerColor = StudioSurfaceElevated),
                                border = BorderStroke(1.dp, StudioAmber.copy(alpha = 0.4f)),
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
                                                text = "$readyCount of ${ordered.size} scenes ready • ${item.project.durationMinutes} min • ${item.project.aspectRatio}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = StudioTextSecondary
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Button(
                                            onClick = { onOpenProject(item.project.id) },
                                            colors = ButtonDefaults.buttonColors(containerColor = StudioPurple),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("resume_project_${item.project.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Resume")
                                        }
                                    }
                                    LinearProgressIndicator(
                                        progress = { progress },
                                        color = StudioPurple,
                                        trackColor = StudioOutline,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Quick Categories
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Video Categories",
                        style = MaterialTheme.typography.titleLarge,
                        color = StudioTextPrimary
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(VideoCategory.entries) { category ->
                            CategoryQuickCard(
                                category = category,
                                onClick = { onCategorySelected(category) }
                            )
                        }
                    }
                }
            }

            // Recent Projects
            item {
                Text(
                    text = "Recent Studio Projects",
                    style = MaterialTheme.typography.titleLarge,
                    color = StudioTextPrimary
                )
            }

            if (projects.isEmpty()) {
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = StudioSurface),
                        border = BorderStroke(1.dp, StudioOutline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_empty_studio),
                                contentDescription = "Empty studio illustration",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(150.dp)
                                    .clip(RoundedCornerShape(16.dp))
                            )
                            Text(
                                text = "No projects yet",
                                style = MaterialTheme.typography.titleMedium,
                                color = StudioTextPrimary
                            )
                            Text(
                                text = "Tap Generate Video above to pick a category, duration (up to 30 min), language, and start building scenes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary
                            )
                        }
                    }
                }
            } else {
                items(projects.take(6), key = { it.project.id }) { item ->
                    RecentProjectCard(
                        item = item,
                        onOpenStudio = { onOpenProject(item.project.id) },
                        onOpenPreview = { onOpenPreview(item.project.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryQuickCard(
    category: VideoCategory,
    onClick: () -> Unit
) {
    val accent = Color(category.accentHex)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = StudioSurfaceElevated,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier
            .width(152.dp)
            .minimumInteractiveComponentSize()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag("category_card_${category.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = categoryIcon(category),
                contentDescription = category.displayName,
                tint = accent,
                modifier = Modifier.size(24.dp)
            )
            Text(
                text = category.displayName,
                style = MaterialTheme.typography.titleSmall,
                color = StudioTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = category.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RecentProjectCard(
    item: VideoProjectWithScenes,
    onOpenStudio: () -> Unit,
    onOpenPreview: () -> Unit
) {
    val status = ProjectStatus.fromName(item.project.status)
    val hasMp4 = !item.project.exportedVideoPath.isNullOrBlank()

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = StudioSurfaceElevated),
        border = BorderStroke(1.dp, StudioOutline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenStudio)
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
                        text = "${VideoCategory.fromName(item.project.category).displayName} • ${item.project.durationMinutes}m • ${item.project.aspectRatio} • ${item.scenes.size} scenes",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary
                    )
                }
                ProjectStatusBadge(status = status)
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onOpenStudio,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioBlue.copy(alpha = 0.25f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Open Studio", color = StudioTextPrimary)
                }
                if (hasMp4) {
                    Button(
                        onClick = onOpenPreview,
                        colors = ButtonDefaults.buttonColors(containerColor = StudioEmerald.copy(alpha = 0.22f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Watch MP4", color = StudioEmerald)
                    }
                }
            }
        }
    }
}

fun categoryIcon(category: VideoCategory): ImageVector = when (category) {
    VideoCategory.ISLAMIC -> Icons.Rounded.AutoAwesome
    VideoCategory.CARTOON -> Icons.Rounded.ChildCare
    VideoCategory.HORROR -> Icons.Rounded.DarkMode
    VideoCategory.FUNNY -> Icons.Rounded.EmojiEmotions
    VideoCategory.EDUCATIONAL -> Icons.Rounded.School
    VideoCategory.STORY -> Icons.Rounded.Book
    VideoCategory.GAMING -> Icons.Rounded.SportsEsports
    VideoCategory.GENERAL -> Icons.Rounded.VideoLibrary
}
