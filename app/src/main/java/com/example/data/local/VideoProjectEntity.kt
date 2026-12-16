package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "video_projects")
data class VideoProjectEntity(
    @PrimaryKey val id: String,
    val ownerUid: String = "",
    val title: String,
    val topic: String,
    val category: String = "STORY",
    val isInstantTenSecond: Boolean = false,
    val durationMinutes: Int,
    val language: String,
    val aspectRatio: String,
    val narratorVoice: String,
    val speakingSpeed: Float = 1.0f,
    val emotion: String,
    val characterBible: String,
    val visualStyle: String,
    val videoModelId: String? = null,
    val freeVideoEligible: Boolean = false,
    val freeVideoMessage: String? = null,
    val useMotionFallbackConsent: Boolean = false,
    val backgroundMusicPath: String? = null,
    val ambiencePath: String? = null,
    val dialogueVolume: Float = 1.0f,
    val dialogueMuted: Boolean = false,
    val narrationVolume: Float = 1.0f,
    val narrationMuted: Boolean = false,
    val musicVolume: Float = 0.25f,
    val musicMuted: Boolean = false,
    val ambienceSfxVolume: Float = 0.45f,
    val ambienceSfxMuted: Boolean = false,
    val subtitlesEnabled: Boolean = true,
    val cinematicMotionEnabled: Boolean = true,
    val status: String,
    val lastCompletedSceneIndex: Int = -1,
    val exportedVideoPath: String? = null,
    val exportedGalleryUri: String? = null,
    val lastErrorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
