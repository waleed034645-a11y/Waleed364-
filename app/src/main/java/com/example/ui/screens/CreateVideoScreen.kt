package com.example.ui.screens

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
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AspectRatioOption
import com.example.domain.model.TtsVoiceInfo
import com.example.domain.model.VideoCategory
import com.example.domain.model.VideoDurationOption
import com.example.domain.model.VideoLanguage
import com.example.domain.model.WorkflowMode
import com.example.ui.CreateFormState
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioPurple
import com.example.ui.theme.StudioPurpleContainer
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateVideoScreen(
    form: CreateFormState,
    availableVoices: List<TtsVoiceInfo>,
    isCreating: Boolean,
    errorMessage: String?,
    onUpdateForm: ((CreateFormState) -> CreateFormState) -> Unit,
    onTestVoice: () -> Unit,
    onCreatePipeline: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = "New Video Project",
                    style = MaterialTheme.typography.headlineMedium,
                    color = StudioTextPrimary
                )
                Text(
                    text = "Configure your topic, category, duration up to 30 minutes, language, and character lock.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary
                )
            }

            // Workflow Mode
            item {
                SectionCard(title = "Generation Workflow Mode") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        WorkflowMode.entries.forEach { mode ->
                            val selected = form.workflowMode == mode
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = if (selected) StudioPurpleContainer else StudioSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) StudioPurple else StudioOutline
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.small)
                                    .clickable {
                                        onUpdateForm { it.copy(workflowMode = mode) }
                                    }
                                    .testTag("workflow_mode_${mode.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = mode.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = StudioTextPrimary
                                        )
                                        Text(
                                            text = if (mode == WorkflowMode.AI_SAMPLE) {
                                                "Generates structured sample scene scripts & previews (Firebase AI needed for live Gemini)."
                                            } else {
                                                "Write/edit your own scripts, pick device images, and synthesize free offline Android TTS."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = StudioTextSecondary
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    StatusChipPill(
                                        label = mode.badge,
                                        isPositive = mode == WorkflowMode.MANUAL,
                                        isWarning = mode == WorkflowMode.AI_SAMPLE
                                    )
                                }
                            }
                        }

                        if (form.workflowMode == WorkflowMode.AI_SAMPLE) {
                            FirebaseNoticeBanner()
                        }
                    }
                }
            }

            // Topic & Detailed Prompt
            item {
                SectionCard(title = "Topic & Story Prompt") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = form.title,
                            onValueChange = { value -> onUpdateForm { it.copy(title = value) } },
                            label = { Text("Project Title (Optional)") },
                            placeholder = { Text("e.g., Journey of Patience") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("project_title_input")
                        )
                        OutlinedTextField(
                            value = form.topic,
                            onValueChange = { value -> onUpdateForm { it.copy(topic = value) } },
                            label = { Text("Video Topic *") },
                            placeholder = { Text("e.g., Inspiring Islamic story about honesty and trust") },
                            singleLine = false,
                            maxLines = 2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("topic_input")
                        )
                        OutlinedTextField(
                            value = form.detailedPrompt,
                            onValueChange = { value -> onUpdateForm { it.copy(detailedPrompt = value) } },
                            label = { Text("Detailed Prompt & Key Beats") },
                            placeholder = { Text("Describe the tone, pacing, moral, chapters, or camera style...") },
                            minLines = 3,
                            maxLines = 5,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("prompt_input")
                        )
                    }
                }
            }

            // Category
            item {
                SectionCard(title = "Video Category") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VideoCategory.entries.forEach { category ->
                            val selected = form.category == category
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    onUpdateForm {
                                        it.copy(
                                            category = category,
                                            visualStyle = category.defaultVisualTone
                                        )
                                    }
                                },
                                label = { Text(category.displayName) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = categoryIcon(category),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StudioPurpleContainer,
                                    selectedLabelColor = StudioTextPrimary,
                                    selectedLeadingIconColor = StudioCyan
                                ),
                                modifier = Modifier.testTag("chip_category_${category.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // Duration & Scene Count
            item {
                SectionCard(title = "Duration & Scene Breakdown (Up to 30 Min)") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            VideoDurationOption.entries.forEach { option ->
                                FilterChip(
                                    selected = form.duration == option,
                                    onClick = {
                                        onUpdateForm {
                                            it.copy(
                                                duration = option,
                                                customSceneCount = option.defaultSceneCount
                                            )
                                        }
                                    },
                                    label = { Text(option.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = StudioPurpleContainer,
                                        selectedLabelColor = StudioTextPrimary
                                    ),
                                    modifier = Modifier.testTag("chip_duration_${option.minutes}")
                                )
                            }
                        }

                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = StudioSurface,
                            border = BorderStroke(1.dp, StudioOutline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "Scene Count: ${form.customSceneCount} scenes",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = StudioTextPrimary
                                    )
                                    val approxPerScene = (form.duration.minutes * 60) / form.customSceneCount.coerceAtLeast(1)
                                    Text(
                                        text = "~$approxPerScene sec per scene • Total ${form.duration.minutes} min",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StudioTextSecondary
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            onUpdateForm {
                                                it.copy(customSceneCount = (it.customSceneCount - 1).coerceAtLeast(1))
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Rounded.Remove, contentDescription = "Decrease scenes")
                                    }
                                    IconButton(
                                        onClick = {
                                            onUpdateForm {
                                                it.copy(customSceneCount = (it.customSceneCount + 1).coerceAtMost(40))
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = "Increase scenes")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Aspect Ratio
            item {
                SectionCard(title = "Video Aspect Ratio") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AspectRatioOption.entries.forEach { ratio ->
                            val selected = form.aspectRatio == ratio
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = if (selected) StudioPurpleContainer else StudioSurface,
                                border = BorderStroke(1.dp, if (selected) StudioPurple else StudioOutline),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(MaterialTheme.shapes.medium)
                                    .clickable { onUpdateForm { it.copy(aspectRatio = ratio) } }
                                    .testTag("ratio_${ratio.code}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .height(34.dp)
                                            .aspectRatio(ratio.aspectFloat)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(if (selected) StudioCyan.copy(alpha = 0.35f) else StudioOutline)
                                    )
                                    Text(
                                        text = ratio.code,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = StudioTextPrimary
                                    )
                                    Text(
                                        text = ratio.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioTextMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Language & TTS Voice
            item {
                SectionCard(title = "Language & Voice Narration") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            VideoLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = form.language == lang,
                                    onClick = { onUpdateForm { it.copy(language = lang) } },
                                    label = { Text("${lang.displayName} (${lang.nativeLabel})") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = StudioPurpleContainer,
                                        selectedLabelColor = StudioTextPrimary
                                    ),
                                    modifier = Modifier.testTag("chip_lang_${lang.name.lowercase()}")
                                )
                            }
                        }

                        Text(
                            text = form.language.ttsNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary
                        )

                        if (availableVoices.isNotEmpty()) {
                            Text(
                                text = "Device TTS Voice",
                                style = MaterialTheme.typography.labelLarge,
                                color = StudioTextPrimary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                availableVoices.take(6).forEachIndexed { idx, voice ->
                                    FilterChip(
                                        selected = form.voiceName == voice.name,
                                        onClick = { onUpdateForm { it.copy(voiceName = voice.name) } },
                                        label = { Text("Voice ${idx + 1} (${voice.localeTag})") }
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Speed: ${String.format("%.2fx", form.speechRate)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary
                            )
                            Slider(
                                value = form.speechRate,
                                onValueChange = { r -> onUpdateForm { it.copy(speechRate = r) } },
                                valueRange = 0.7f..1.35f,
                                colors = SliderDefaults.colors(thumbColor = StudioCyan, activeTrackColor = StudioPurple),
                                modifier = Modifier.weight(1f).padding(start = 12.dp)
                            )
                        }

                        OutlinedButton(
                            onClick = onTestVoice,
                            border = BorderStroke(1.dp, StudioBlue),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("test_voice_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, tint = StudioCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Preview Selected Voice", color = StudioTextPrimary)
                        }
                    }
                }
            }

            // Character & Scene Consistency Lock
            item {
                SectionCard(title = "Character & Scene Consistency Lock") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = form.characterBible,
                            onValueChange = { v -> onUpdateForm { it.copy(characterBible = v) } },
                            label = { Text("Recurring Character(s) Description") },
                            placeholder = { Text("e.g., Young traveler wearing emerald cloak, calm expression, consistent across all scenes") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = form.visualStyle,
                            onValueChange = { v -> onUpdateForm { it.copy(visualStyle = v) } },
                            label = { Text("Visual Style & Color Palette") },
                            placeholder = { Text("Consistent lighting, art direction, and camera mood") },
                            minLines = 2,
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Free-tier disclosure + Error + Submit
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.free_tier_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextMuted
                    )

                    if (!errorMessage.isNullOrBlank()) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    StudioGradientButton(
                        text = if (isCreating) "Preparing Scene Pipeline..." else "Create Scene Pipeline",
                        icon = Icons.Rounded.AutoFixHigh,
                        enabled = !isCreating,
                        onClick = onCreatePipeline,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("create_pipeline_button")
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = StudioSurfaceElevated),
        border = BorderStroke(1.dp, StudioOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = StudioTextPrimary
            )
            content()
        }
    }
}
