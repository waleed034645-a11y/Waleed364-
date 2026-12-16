package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.VideoProjectEntity
import com.example.data.local.VideoProjectWithScenes
import com.example.domain.model.AudioMixSettings
import com.example.domain.model.GeminiTtsVoiceCatalog
import com.example.domain.model.GeminiVoiceOption
import com.example.domain.model.NarrationEmotion
import com.example.domain.model.VideoLanguage
import com.example.domain.model.VoiceGenderStyle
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
import java.util.Locale
import kotlin.math.roundToInt

private enum class VoiceFilter(val label: String) {
    ALL("All Voices (30)"),
    FEMALE("Female-style (14)"),
    MALE("Male-style (16)")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VoiceSelectionScreen(
    projectWithScenes: VideoProjectWithScenes,
    previewingVoiceName: String?,
    errorMessage: String?,
    onBack: () -> Unit,
    onPreviewVoice: (String) -> Unit,
    onUpdateVoiceSettings: (VideoProjectEntity, VideoLanguage, String, Float, NarrationEmotion) -> Unit,
    onUpdateAudioMix: (AudioMixSettings) -> Unit,
    onImportBgm: (Uri) -> Unit,
    onClearBgm: () -> Unit,
    onImportAmbience: (Uri) -> Unit,
    onClearAmbience: () -> Unit,
    onAssignVoiceToCharacter: (String, String) -> Unit
) {
    BackHandler(onBack = onBack)

    val project = projectWithScenes.project
    val currentLanguage = VideoLanguage.fromName(project.language)
    val currentEmotion = NarrationEmotion.fromName(project.emotion)
    val mix = AudioMixSettings(
        dialogueVolume = project.dialogueVolume,
        dialogueMuted = project.dialogueMuted,
        narrationVolume = project.narrationVolume,
        narrationMuted = project.narrationMuted,
        musicVolume = project.musicVolume,
        musicMuted = project.musicMuted,
        ambienceSfxVolume = project.ambienceSfxVolume,
        ambienceSfxMuted = project.ambienceSfxMuted
    )

    val bgmLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onImportBgm(uri) }

    val ambienceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onImportAmbience(uri) }

    val characterVoiceMap = remember(projectWithScenes.orderedScenes, project.narratorVoice) {
        val map = linkedMapOf<String, String>()
        map["Narrator"] = project.narratorVoice
        projectWithScenes.orderedScenes.forEach { scene ->
            val name = scene.characterName.ifBlank { "Narrator" }
            if (!map.containsKey(name)) {
                map[name] = scene.characterVoice.ifBlank { project.narratorVoice }
            }
        }
        map
    }

    var selectedCharacter by remember(characterVoiceMap.keys.toList()) {
        mutableStateOf(characterVoiceMap.keys.first())
    }
    var filter by remember { mutableStateOf(VoiceFilter.ALL) }

    val filteredVoices = remember(filter) {
        when (filter) {
            VoiceFilter.ALL -> GeminiTtsVoiceCatalog.builtInVoices
            VoiceFilter.FEMALE -> GeminiTtsVoiceCatalog.builtInVoices.filter { it.genderStyle == VoiceGenderStyle.FEMALE }
            VoiceFilter.MALE -> GeminiTtsVoiceCatalog.builtInVoices.filter { it.genderStyle == VoiceGenderStyle.MALE }
        }
    }

    val activeCharacterVoice = characterVoiceMap[selectedCharacter] ?: project.narratorVoice

    Scaffold(
        containerColor = StudioBackground,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = StudioSurface),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("voice_back_button")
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
                            text = "Voices & Multi-Track Mixer",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = StudioTextPrimary
                        )
                        Text(
                            text = "Character Voices • Narration • Ambience • SFX",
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

                // Multi-Track Audio Mixer (Dialogue, Narration, Music, Ambience/SFX)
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
                                text = "Multi-Track Audio Mixer",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = StudioTextPrimary
                            )

                            AudioTrackSliderRow(
                                label = "Character Dialogue",
                                volume = mix.dialogueVolume,
                                muted = mix.dialogueMuted,
                                onVolumeChange = { onUpdateAudioMix(mix.copy(dialogueVolume = it)) },
                                onMuteChange = { onUpdateAudioMix(mix.copy(dialogueMuted = it)) },
                                tagPrefix = "mix_dialogue"
                            )

                            AudioTrackSliderRow(
                                label = "Narrator Voiceover",
                                volume = mix.narrationVolume,
                                muted = mix.narrationMuted,
                                onVolumeChange = { onUpdateAudioMix(mix.copy(narrationVolume = it)) },
                                onMuteChange = { onUpdateAudioMix(mix.copy(narrationMuted = it)) },
                                tagPrefix = "mix_narration"
                            )

                            AudioTrackSliderRow(
                                label = "Background Music",
                                volume = mix.musicVolume,
                                muted = mix.musicMuted,
                                onVolumeChange = { onUpdateAudioMix(mix.copy(musicVolume = it)) },
                                onMuteChange = { onUpdateAudioMix(mix.copy(musicMuted = it)) },
                                tagPrefix = "mix_music"
                            )

                            AudioTrackSliderRow(
                                label = "Ambience & Sound Effects",
                                volume = mix.ambienceSfxVolume,
                                muted = mix.ambienceSfxMuted,
                                onVolumeChange = { onUpdateAudioMix(mix.copy(ambienceSfxVolume = it)) },
                                onMuteChange = { onUpdateAudioMix(mix.copy(ambienceSfxMuted = it)) },
                                tagPrefix = "mix_ambience"
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { bgmLauncher.launch(arrayOf("audio/*")) },
                                    border = BorderStroke(1.dp, StudioBlue.copy(alpha = 0.7f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("mixer_pick_bgm")
                                ) {
                                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (project.backgroundMusicPath != null) "Change Music" else "Attach Music", maxLines = 1, color = StudioTextPrimary)
                                }
                                if (project.backgroundMusicPath != null) {
                                    IconButton(onClick = onClearBgm, modifier = Modifier.testTag("mixer_clear_bgm")) {
                                        Icon(Icons.Rounded.Clear, contentDescription = "Remove Music", tint = StudioRose)
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { ambienceLauncher.launch(arrayOf("audio/*")) },
                                    border = BorderStroke(1.dp, StudioPurple.copy(alpha = 0.7f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("mixer_pick_ambience")
                                ) {
                                    Icon(Icons.Rounded.SurroundSound, contentDescription = null, tint = StudioPurple, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (project.ambiencePath != null) "Change Ambience" else "Attach Ambience", maxLines = 1, color = StudioTextPrimary)
                                }
                                if (project.ambiencePath != null) {
                                    IconButton(onClick = onClearAmbience, modifier = Modifier.testTag("mixer_clear_ambience")) {
                                        Icon(Icons.Rounded.Clear, contentDescription = "Remove Ambience", tint = StudioRose)
                                    }
                                }
                            }
                        }
                    }
                }

                // Voice Controls: Language, Speed, Tone/Emotion
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = StudioSurface,
                        border = BorderStroke(1.dp, StudioOutline)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                text = "Narration Language",
                                style = MaterialTheme.typography.labelLarge,
                                color = StudioTextSecondary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                VideoLanguage.entries.forEach { lang ->
                                    val selected = lang == currentLanguage
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) StudioPurpleContainer else StudioSurfaceElevated,
                                        border = BorderStroke(1.dp, if (selected) StudioPurple else StudioOutline),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                onUpdateVoiceSettings(
                                                    project,
                                                    lang,
                                                    project.narratorVoice,
                                                    project.speakingSpeed,
                                                    currentEmotion
                                                )
                                            }
                                            .testTag("voice_lang_${lang.name.lowercase()}")
                                    ) {
                                        Text(
                                            text = lang.displayName,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) StudioTextPrimary else StudioTextSecondary,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                        )
                                    }
                                }
                            }

                            Column {
                                val roundedSpeed = ((project.speakingSpeed * 100f).roundToInt() / 100f)
                                Text(
                                    text = "Speaking Speed: ${String.format(Locale.US, "%.2fx", roundedSpeed)}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = StudioTextSecondary
                                )
                                Slider(
                                    value = project.speakingSpeed,
                                    onValueChange = { newSpeed ->
                                        onUpdateVoiceSettings(
                                            project,
                                            currentLanguage,
                                            project.narratorVoice,
                                            newSpeed,
                                            currentEmotion
                                        )
                                    },
                                    valueRange = 0.75f..1.35f,
                                    steps = 5,
                                    colors = SliderDefaults.colors(
                                        thumbColor = StudioCyan,
                                        activeTrackColor = StudioPurple,
                                        inactiveTrackColor = StudioOutline
                                    ),
                                    modifier = Modifier.testTag("voice_speed_slider")
                                )
                            }

                            Text(
                                text = "Tone & Emotion",
                                style = MaterialTheme.typography.labelLarge,
                                color = StudioTextSecondary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                NarrationEmotion.entries.forEach { emotion ->
                                    val selected = emotion == currentEmotion
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) StudioBlueContainer else StudioSurfaceElevated,
                                        border = BorderStroke(1.dp, if (selected) StudioBlue else StudioOutline),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                onUpdateVoiceSettings(
                                                    project,
                                                    currentLanguage,
                                                    project.narratorVoice,
                                                    project.speakingSpeed,
                                                    emotion
                                                )
                                            }
                                            .testTag("voice_emotion_${emotion.name.lowercase()}")
                                    ) {
                                        Text(
                                            text = emotion.displayName,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) StudioTextPrimary else StudioTextSecondary,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Per-Character Assignment Selector
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = StudioSurface,
                        border = BorderStroke(1.dp, StudioOutline)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Assign Voice by Character",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = StudioTextPrimary
                            )
                            Text(
                                text = "Tap a character (or Narrator) below, then select any Gemini voice card.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextMuted
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                characterVoiceMap.forEach { (character, assignedVoice) ->
                                    val selected = selectedCharacter == character
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) StudioPurpleContainer else StudioSurfaceElevated,
                                        border = BorderStroke(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) StudioPurple else StudioOutline
                                        ),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { selectedCharacter = character }
                                            .testTag("character_target_${character.lowercase().replace(' ', '_')}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Person,
                                                contentDescription = null,
                                                tint = if (selected) StudioCyan else StudioTextMuted,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "$character -> $assignedVoice",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = StudioTextPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Gender style filter
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VoiceFilter.entries.forEach { option ->
                            val selected = filter == option
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (selected) StudioBlueContainer else StudioSurfaceElevated,
                                border = BorderStroke(1.dp, if (selected) StudioCyan else StudioOutline),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .clickable { filter = option }
                            ) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) StudioCyan else StudioTextSecondary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }

                items(filteredVoices, key = { it.name }) { voice ->
                    VoiceOptionCard(
                        voice = voice,
                        isSelectedForCharacter = activeCharacterVoice.equals(voice.name, ignoreCase = true),
                        isPreviewing = previewingVoiceName == voice.name,
                        selectedCharacterName = selectedCharacter,
                        onAssign = {
                            onAssignVoiceToCharacter(selectedCharacter, voice.name)
                            if (selectedCharacter.equals("Narrator", ignoreCase = true)) {
                                onUpdateVoiceSettings(
                                    project,
                                    currentLanguage,
                                    voice.name,
                                    project.speakingSpeed,
                                    currentEmotion
                                )
                            }
                        },
                        onPreview = { onPreviewVoice(voice.name) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioTrackSliderRow(
    label: String,
    volume: Float,
    muted: Boolean,
    onVolumeChange: (Float) -> Unit,
    onMuteChange: (Boolean) -> Unit,
    tagPrefix: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (muted) "$label (Muted)" else "$label (${(volume * 100).roundToInt()}%)",
                style = MaterialTheme.typography.labelLarge,
                color = if (muted) StudioTextMuted else StudioTextPrimary
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (muted) "Muted" else "On",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (muted) StudioRose else StudioEmerald
                )
                Switch(
                    checked = !muted,
                    onCheckedChange = { active -> onMuteChange(!active) },
                    modifier = Modifier.testTag("${tagPrefix}_mute_switch")
                )
            }
        }
        Slider(
            value = volume.coerceIn(0f, 1.5f),
            onValueChange = onVolumeChange,
            enabled = !muted,
            valueRange = 0f..1.5f,
            colors = SliderDefaults.colors(
                thumbColor = StudioCyan,
                activeTrackColor = StudioPurple,
                inactiveTrackColor = StudioOutline
            ),
            modifier = Modifier.testTag("${tagPrefix}_volume_slider")
        )
    }
}

@Composable
private fun VoiceOptionCard(
    voice: GeminiVoiceOption,
    isSelectedForCharacter: Boolean,
    isPreviewing: Boolean,
    selectedCharacterName: String,
    onAssign: () -> Unit,
    onPreview: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelectedForCharacter) StudioPurpleContainer.copy(alpha = 0.72f) else StudioSurface,
        border = BorderStroke(
            width = if (isSelectedForCharacter) 1.5.dp else 1.dp,
            color = if (isSelectedForCharacter) StudioPurple else StudioOutline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onAssign)
            .testTag("voice_card_${voice.name.lowercase()}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isSelectedForCharacter) Icons.Rounded.CheckCircle else Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = if (isSelectedForCharacter) StudioEmerald else StudioCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = voice.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = StudioTextPrimary
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = StudioBlueContainer
                    ) {
                        Text(
                            text = voice.genderStyle.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioCyan,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = voice.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (isSelectedForCharacter) {
                    Text(
                        text = "Assigned to $selectedCharacterName",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioEmerald
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                onClick = onPreview,
                modifier = Modifier.testTag("preview_voice_${voice.name.lowercase()}")
            ) {
                Icon(
                    imageVector = if (isPreviewing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPreviewing) "Stop preview" else "Preview ${voice.name}",
                    tint = if (isPreviewing) StudioRose else StudioCyan
                )
            }
        }
    }
}
