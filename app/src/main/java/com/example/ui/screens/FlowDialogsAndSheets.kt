package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.domain.model.AspectRatioOption
import com.example.domain.model.CreditPricing
import com.example.domain.model.CreditTransaction
import com.example.domain.model.DiscoveredVideoModelsInfo
import com.example.domain.model.GenerationMode
import com.example.domain.model.UserWallet
import com.example.domain.model.VideoCategory
import com.example.domain.model.VideoDurationOption
import com.example.domain.model.VideoLanguage
import com.example.ui.HomePromptState
import com.example.ui.theme.StudioAmber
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FlowSettingsBottomSheet(
    form: HomePromptState,
    videoModelsInfo: DiscoveredVideoModelsInfo,
    remainingCredits: Int,
    onDismiss: () -> Unit,
    onUpdateForm: ((HomePromptState) -> HomePromptState) -> Unit,
    onRefreshModels: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSurface,
        contentColor = StudioTextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = StudioCyan
                    )
                    Column {
                        Text(
                            text = "Flow Studio Settings",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = StudioTextPrimary
                        )
                        Text(
                            text = "Aspect ratio, mode, duration credits & AI output",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close settings", tint = StudioTextSecondary)
                }
            }

            // Flow Mode selector (Text to Video vs Frames/Image to Video)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Generation Flow Mode",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudioTextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GenerationMode.entries.forEach { mode ->
                        val selected = form.generationMode == mode
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) StudioPurpleContainer else StudioSurfaceElevated,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) StudioPurple else StudioOutline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onUpdateForm { it.copy(generationMode = mode) } }
                                .testTag("flow_mode_${mode.name.lowercase()}")
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = if (mode == GenerationMode.TEXT_TO_VIDEO) "Text to Video" else "Frames to Video",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) StudioCyan else StudioTextPrimary
                                )
                                Text(
                                    text = if (mode == GenerationMode.TEXT_TO_VIDEO) {
                                        "Direct prompt scenes"
                                    } else {
                                        "Image-led continuity"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioTextSecondary
                                )
                            }
                        }
                    }
                }
            }

            // Aspect ratio
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Aspect Ratio & Output",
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
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onUpdateForm { it.copy(aspectRatio = ratio) } }
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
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

            // Category
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Genre / Category",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudioTextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VideoCategory.entries.forEach { cat ->
                        val selected = form.category == cat
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (selected) StudioPurpleContainer else StudioSurfaceElevated,
                            border = BorderStroke(1.dp, if (selected) StudioPurple else StudioOutline),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { onUpdateForm { it.copy(category = cat) } }
                        ) {
                            Text(
                                text = cat.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) StudioTextPrimary else StudioTextSecondary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }

            // Duration & Credit Pricing
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Duration & Free Credit Usage",
                        style = MaterialTheme.typography.labelLarge,
                        color = StudioTextSecondary
                    )
                    Text(
                        text = "Balance: $remainingCredits Cr",
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioEmerald
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VideoDurationOption.entries.forEach { option ->
                        val selected = form.duration == option
                        val cost = CreditPricing.costForDuration(option)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) StudioPurpleContainer else StudioSurfaceElevated,
                            border = BorderStroke(1.dp, if (selected) StudioPurple else StudioOutline),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onUpdateForm { it.copy(duration = option) } }
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = StudioTextPrimary
                                )
                                Text(
                                    text = "$cost Free Cr",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) StudioCyan else StudioTextMuted
                                )
                            }
                        }
                    }
                }
            }

            // Narration language
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Narration & Story Language",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudioTextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VideoLanguage.entries.forEach { lang ->
                        val selected = form.language == lang
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (selected) StudioBlueContainer else StudioSurfaceElevated,
                            border = BorderStroke(1.dp, if (selected) StudioBlue else StudioOutline),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { onUpdateForm { it.copy(language = lang) } }
                        ) {
                            Text(
                                text = lang.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) StudioCyan else StudioTextSecondary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }

            // Flow Render Preferences
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = StudioSurfaceElevated,
                border = BorderStroke(1.dp, StudioOutline)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Cinematic Pan & Zoom Motion",
                                style = MaterialTheme.typography.titleSmall,
                                color = StudioTextPrimary
                            )
                            Text(
                                text = "Ken Burns motion transitions during MP4 render",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary
                            )
                        }
                        Switch(
                            checked = form.motionEffectsEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateForm { it.copy(motionEffectsEnabled = enabled) }
                            }
                        )
                    }
                    HorizontalDivider(color = StudioOutline.copy(alpha = 0.5f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Burn-in Scene Subtitles",
                                style = MaterialTheme.typography.titleSmall,
                                color = StudioTextPrimary
                            )
                            Text(
                                text = "Include translated captions inside 720p MP4",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary
                            )
                        }
                        Switch(
                            checked = form.subtitlesEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateForm { it.copy(subtitlesEnabled = enabled) }
                            }
                        )
                    }
                    HorizontalDivider(color = StudioOutline.copy(alpha = 0.5f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Video AI Engine (${videoModelsInfo.recommendedModel ?: "Gemini Story + TTS"})",
                                style = MaterialTheme.typography.titleSmall,
                                color = StudioTextPrimary
                            )
                            Text(
                                text = videoModelsInfo.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary
                            )
                        }
                        IconButton(
                            onClick = onRefreshModels,
                            enabled = !videoModelsInfo.isChecking
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh model check", tint = StudioCyan)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreditWalletBottomSheet(
    wallet: UserWallet?,
    transactions: List<CreditTransaction>,
    isSyncingWallet: Boolean,
    onDismiss: () -> Unit,
    onRefreshWallet: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val remaining = (wallet?.remainingCredits ?: CreditPricing.DAILY_CREDIT_LIMIT.toLong()).toInt()
    val dailyLimit = (wallet?.dailyLimit ?: CreditPricing.DAILY_CREDIT_LIMIT.toLong()).toInt()
    val progress = (remaining.toFloat() / dailyLimit.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSurface,
        contentColor = StudioTextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = StudioEmerald)
                    Text(
                        text = "Free Daily Credits (No Money)",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = StudioTextPrimary
                    )
                }
                IconButton(onClick = onRefreshWallet, enabled = !isSyncingWallet) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Sync credits", tint = StudioCyan)
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = StudioSurfaceElevated,
                border = BorderStroke(1.dp, StudioPurple.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text(
                                text = "Today's Free Credits Remaining",
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioTextSecondary
                            )
                            Text(
                                text = "$remaining / $dailyLimit Free Credits",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = StudioEmerald
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = StudioBlueContainer,
                            border = BorderStroke(1.dp, StudioBlue.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = "100% Free • $0",
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioCyan,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(50)),
                        color = StudioEmerald,
                        trackColor = StudioOutline
                    )

                    Text(
                        text = "100% Free to use — no money, payment, or billing required. Resets automatically to 100 free daily credits every day.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary
                    )
                }
            }

            // Free credit schedule
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = StudioSurfaceElevated,
                border = BorderStroke(1.dp, StudioOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Free Credit Usage by Video Length",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = StudioTextPrimary
                    )
                    PricingRow("10-Second Instant Clip", "1 Free Credit")
                    PricingRow("1 Minute Story", "1 Free Credit")
                    PricingRow("5 Minutes Video", "4 Free Credits")
                    PricingRow("10 Minutes Video", "8 Free Credits")
                    PricingRow("15 Minutes Video", "13 Free Credits")
                    PricingRow("20 Minutes Video", "17 Free Credits")
                    PricingRow("30 Minutes Full Film", "25 Free Credits", highlight = true)
                }
            }

            Text(
                text = "Recent Credit Activity",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = StudioTextPrimary
            )

            if (transactions.isEmpty()) {
                Text(
                    text = "No credit activity recorded yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextMuted
                )
            } else {
                transactions.take(12).forEach { tx ->
                    val isPositive = tx.creditDelta >= 0L
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = StudioSurfaceElevated,
                        border = BorderStroke(1.dp, StudioOutline.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tx.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = StudioTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${tx.durationLabel} • Balance: ${tx.balanceAfter} Cr",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioTextMuted
                                )
                            }
                            Text(
                                text = if (isPositive) "+${tx.creditDelta} Cr" else "${tx.creditDelta} Cr",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (isPositive) StudioEmerald else StudioAmber
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PricingRow(label: String, costText: String, highlight: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal,
            color = if (highlight) StudioCyan else StudioTextSecondary
        )
        Text(
            text = costText,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = if (highlight) StudioCyan else StudioTextPrimary
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountProfileBottomSheet(
    displayName: String,
    email: String,
    photoUrl: String?,
    remainingCredits: Int,
    totalVideosCreated: Int,
    onDismiss: () -> Unit,
    onSwitchGoogleAccount: () -> Unit,
    onSignOut: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSurface,
        contentColor = StudioTextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (!photoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = photoUrl,
                        contentDescription = displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(StudioSurfaceElevated)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(StudioPurpleContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = displayName,
                            tint = StudioCyan,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName.ifBlank { "Creator Account" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = StudioTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = email.ifBlank { "Google Account Connected" },
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = StudioEmerald,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "$remainingCredits / 100 daily credits • $totalVideosCreated videos",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioEmerald
                        )
                    }
                }
            }

            HorizontalDivider(color = StudioOutline.copy(alpha = 0.6f))

            OutlinedButton(
                onClick = onSwitchGoogleAccount,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, StudioBlue),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("switch_account_button")
            ) {
                Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = StudioCyan)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Switch Google Account", color = StudioTextPrimary)
            }

            Button(
                onClick = onSignOut,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudioRose.copy(alpha = 0.16f),
                    contentColor = StudioRose
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Sign Out", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
