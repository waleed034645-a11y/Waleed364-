package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.VideoProjectWithScenes
import com.example.domain.model.AspectRatioOption
import com.example.domain.model.AssetStatus
import com.example.domain.model.CreditPricing
import com.example.domain.model.CreditTransaction
import com.example.domain.model.DiscoveredVideoModelsInfo
import com.example.domain.model.GenerationMode
import com.example.domain.model.ProjectStatus
import com.example.domain.model.UserWallet
import com.example.domain.model.VideoCategory
import com.example.domain.model.VideoClipStatus
import com.example.domain.model.VideoDurationOption
import com.example.domain.model.VideoLanguage
import com.example.ui.HomePromptState
import com.example.ui.WalletUiState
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    form: HomePromptState,
    projects: List<VideoProjectWithScenes>,
    videoModelsInfo: DiscoveredVideoModelsInfo,
    isGeneratingStory: Boolean,
    isRunningInstant10s: Boolean,
    storyStreamStatus: String,
    errorMessage: String?,
    onUpdateForm: ((HomePromptState) -> HomePromptState) -> Unit,
    onRefreshModels: () -> Unit,
    onGenerateVideo: () -> Unit,
    onGenerate10SecondVideo: () -> Unit,
    onResumeProject: (String) -> Unit,
    onOpenExportScreen: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    walletState: WalletUiState = WalletUiState.Ready(UserWallet(remainingCredits = CreditPricing.DAILY_CREDIT_LIMIT.toLong())),
    transactions: List<CreditTransaction> = emptyList(),
    userDisplayName: String = "Creator",
    userEmail: String = "",
    userPhotoUrl: String? = null,
    isSyncingWallet: Boolean = false,
    onRefreshWallet: () -> Unit = {},
    onSwitchAccount: () -> Unit = {},
    onSignOut: () -> Unit = {}
) {
    val context = LocalContext.current
    var pendingDelete by remember { mutableStateOf<VideoProjectWithScenes?>(null) }
    var showFlowSettingsSheet by remember { mutableStateOf(false) }
    var showWalletSheet by remember { mutableStateOf(false) }
    var showAccountSheet by remember { mutableStateOf(false) }

    val latestGenerate10s by rememberUpdatedState(onGenerate10SecondVideo)

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        latestGenerate10s()
    }

    val trigger10sFlow = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            latestGenerate10s()
        }
    }

    val wallet = (walletState as? WalletUiState.Ready)?.wallet
    val remainingCredits = (wallet?.remainingCredits ?: CreditPricing.DAILY_CREDIT_LIMIT.toLong()).toInt()
    val selectedCost = CreditPricing.costForDuration(form.duration)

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
                            Color(0xFF14112B),
                            StudioBackground,
                            Color(0xFF0C1022)
                        )
                    )
                )
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 820.dp),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Google Flow Top Studio Bar
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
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
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = StudioTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Flow Cinema Studio",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioCyan
                            )
                        }

                        // Daily Free Credits Chip (100/day, 30m = 25 Free Credits)
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = StudioEmerald.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, StudioEmerald.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable { showWalletSheet = true }
                                .testTag("credits_wallet_chip")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = "Daily credits",
                                    tint = StudioEmerald,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "$remainingCredits/100 Cr",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = StudioEmerald
                                )
                            }
                        }

                        // Flow Studio Settings Button
                        Surface(
                            shape = CircleShape,
                            color = StudioSurfaceElevated,
                            border = BorderStroke(1.dp, StudioOutline),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable { showFlowSettingsSheet = true }
                                .testTag("flow_settings_button")
                        ) {
                            Box(
                                modifier = Modifier.size(42.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = "Flow Studio Settings",
                                    tint = StudioTextPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // Google Account Avatar Pill
                        Surface(
                            shape = CircleShape,
                            color = StudioPurpleContainer,
                            border = BorderStroke(1.dp, StudioPurple.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable { showAccountSheet = true }
                                .testTag("account_profile_button")
                        ) {
                            Box(
                                modifier = Modifier.size(42.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!userPhotoUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = userPhotoUrl,
                                        contentDescription = userDisplayName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.AccountCircle,
                                        contentDescription = "Account menu",
                                        tint = StudioCyan,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Dynamic Video AI & Credits Status Strip
                item {
                    val accent = when {
                        videoModelsInfo.isChecking -> StudioCyan
                        videoModelsInfo.freeEligible -> StudioEmerald
                        else -> StudioAmber
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = StudioSurface.copy(alpha = 0.9f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("video_model_status_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        videoModelsInfo.isChecking -> "Checking Free Video AI Quota..."
                                        videoModelsInfo.freeEligible -> "Free Video AI Ready (${videoModelsInfo.recommendedModel ?: "Active"})"
                                        else -> "Free Video AI Status"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent
                                )
                                Text(
                                    text = videoModelsInfo.statusMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioTextSecondary
                                )
                            }
                            IconButton(
                                onClick = onRefreshModels,
                                enabled = !videoModelsInfo.isChecking,
                                modifier = Modifier.testTag("refresh_video_models_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh model discovery",
                                    tint = accent
                                )
                            }
                        }
                    }
                }

                // Google Flow Workspace Composer Card
                item {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = StudioSurface,
                        border = BorderStroke(1.dp, StudioOutline)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Google Flow Style Mode Switcher + Inline Flow Settings Trigger
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    GenerationMode.entries.forEach { mode ->
                                        val selected = form.generationMode == mode
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = if (selected) StudioPurpleContainer else StudioSurfaceElevated,
                                            border = BorderStroke(
                                                1.dp,
                                                if (selected) StudioPurple else StudioOutline
                                            ),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(50))
                                                .clickable(enabled = !isGeneratingStory) {
                                                    onUpdateForm { it.copy(generationMode = mode) }
                                                }
                                        ) {
                                            Text(
                                                text = if (mode == GenerationMode.TEXT_TO_VIDEO) "Text to Video" else "Frames to Video",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) StudioTextPrimary else StudioTextSecondary,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                            )
                                        }
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = StudioSurfaceElevated,
                                    border = BorderStroke(1.dp, StudioOutline),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .clickable { showFlowSettingsSheet = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = "All Flow Settings",
                                            tint = StudioCyan,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "Flow Settings",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StudioCyan
                                        )
                                    }
                                }
                            }

                            // Flow Prompt Input
                            OutlinedTextField(
                                value = form.prompt,
                                onValueChange = { text ->
                                    onUpdateForm { it.copy(prompt = text) }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("home_prompt_input"),
                                enabled = !isGeneratingStory,
                                minLines = 3,
                                maxLines = 7,
                                label = { Text("Describe your scene or story prompt...") },
                                placeholder = {
                                    Text("e.g., A brave young traveler crosses a glowing desert canyon at night to restore an ancient lantern.")
                                },
                                shape = RoundedCornerShape(18.dp),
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

                            // Flow Summary Control Strip (720p, Ratio, Language, Credit Cost)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FlowSpecBadge("720p HD")
                                FlowSpecBadge("${form.aspectRatio.code} Frame")
                                FlowSpecBadge(form.language.displayName)
                                FlowSpecBadge("${form.duration.label} • $selectedCost Free Cr")
                            }

                            // User-Commanded Quick Selectors (Preserved directly on Home Screen)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Category",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = StudioTextSecondary
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    VideoCategory.entries.forEach { cat ->
                                        val selected = form.category == cat
                                        SelectorOptionChip(
                                            label = cat.displayName,
                                            selected = selected,
                                            enabled = !isGeneratingStory,
                                            onClick = { onUpdateForm { it.copy(category = cat) } },
                                            modifier = Modifier.testTag("category_chip_${cat.name.lowercase()}")
                                        )
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Select Video Duration",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = StudioTextSecondary
                                    )
                                    Text(
                                        text = "30 min = 25 Free Cr • 100% Free",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioCyan
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    VideoDurationOption.entries.forEach { option ->
                                        val selected = form.duration == option
                                        val cost = CreditPricing.costForDuration(option)
                                        SelectorOptionChip(
                                            label = "${option.label} • ${cost}Cr",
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
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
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
                                                text = if (isRunningInstant10s) "Starting 10-Second AI Video..." else "Generating Story & Scenes...",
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

                            // Instant 10-Second AI Video Button (1 Free Credit)
                            OutlinedButton(
                                onClick = trigger10sFlow,
                                enabled = !isGeneratingStory && form.prompt.isNotBlank(),
                                border = BorderStroke(
                                    width = 1.5.dp,
                                    color = if (form.prompt.isNotBlank() && !isGeneratingStory) StudioCyan else StudioOutline
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = StudioBlueContainer.copy(alpha = 0.45f),
                                    contentColor = StudioTextPrimary
                                ),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("generate_10s_video_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    tint = StudioCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${stringResource(R.string.cta_generate_10s_video)} • 1 Free Cr",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            StudioGradientButton(
                                text = "${stringResource(R.string.cta_generate_video)} • $selectedCost Free Cr",
                                icon = Icons.Rounded.AutoAwesome,
                                enabled = !isGeneratingStory && form.prompt.isNotBlank(),
                                onClick = onGenerateVideo,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("generate_video_button")
                            )

                            Text(
                                text = "${stringResource(R.string.free_tier_policy)} 100% Free: 100 daily free credits (no money charged).",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextMuted
                            )
                        }
                    }
                }

                // Flow Project Feed / Storyboard Gallery
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HorizontalDivider(color = StudioOutline.copy(alpha = 0.5f))
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Flow Projects & Storyboards",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = StudioTextPrimary
                            )
                            Text(
                                text = "${projects.size} saved",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextMuted
                            )
                        }
                    }
                }

                if (projects.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = StudioSurface.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, StudioOutline.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MovieCreation,
                                    contentDescription = null,
                                    tint = StudioPurpleLightCompat,
                                    modifier = Modifier.size(28.dp)
                                )
                                Column {
                                    Text(
                                        text = "Ready in Google Flow Studio",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = StudioTextPrimary
                                    )
                                    Text(
                                        text = "Enter a prompt above and generate your first storyboard, voices, and 720p MP4.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StudioTextSecondary
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(projects, key = { it.project.id }) { item ->
                        SavedProjectResumeCard(
                            item = item,
                            onResume = { onResumeProject(item.project.id) },
                            onOpenExport = { onOpenExportScreen(item.project.id) },
                            onDelete = { pendingDelete = item }
                        )
                    }
                }
            }
        }
    }

    if (showFlowSettingsSheet) {
        FlowSettingsBottomSheet(
            form = form,
            videoModelsInfo = videoModelsInfo,
            remainingCredits = remainingCredits,
            onDismiss = { showFlowSettingsSheet = false },
            onUpdateForm = onUpdateForm,
            onRefreshModels = onRefreshModels
        )
    }

    if (showWalletSheet) {
        CreditWalletBottomSheet(
            wallet = wallet,
            transactions = transactions,
            isSyncingWallet = isSyncingWallet,
            onDismiss = { showWalletSheet = false },
            onRefreshWallet = onRefreshWallet
        )
    }

    if (showAccountSheet) {
        AccountProfileBottomSheet(
            displayName = userDisplayName,
            email = userEmail,
            photoUrl = userPhotoUrl,
            remainingCredits = remainingCredits,
            totalVideosCreated = (wallet?.totalVideosCreated ?: 0L).toInt(),
            onDismiss = { showAccountSheet = false },
            onSwitchGoogleAccount = {
                showAccountSheet = false
                onSwitchAccount()
            },
            onSignOut = {
                showAccountSheet = false
                onSignOut()
            }
        )
    }

    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = StudioSurface,
            title = {
                Text("Delete Project?", color = StudioTextPrimary)
            },
            text = {
                Text(
                    text = "Remove \"${item.project.title}\" and its local scenes, clips, audio, and exported MP4?",
                    color = StudioTextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteProject(item.project.id)
                        pendingDelete = null
                    }
                ) {
                    Text("Delete", color = StudioRose)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel", color = StudioTextSecondary)
                }
            }
        )
    }
}

private val StudioPurpleLightCompat = Color(0xFFC4B5FD)

@Composable
private fun FlowSpecBadge(text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = StudioSurfaceElevated,
        border = BorderStroke(1.dp, StudioOutline)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextSecondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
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
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)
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
    val readyClips = scenes.count { VideoClipStatus.fromName(it.videoClipStatus).isReady() }
    val readyAudioCount = scenes.count { AssetStatus.fromName(it.audioStatus).isReady() }
    val status = ProjectStatus.fromName(project.status)
    val language = VideoLanguage.fromName(project.language).displayName
    val category = VideoCategory.fromName(project.category).displayName
    val durText = if (project.isInstantTenSecond) "10 sec" else "${project.durationMinutes} min"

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
                        text = "$category • $durText • $language • ${project.aspectRatio} • ${scenes.size} scenes",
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
                    text = "AI Clips $readyClips/${scenes.size} • Voice $readyAudioCount/${scenes.size}",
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
