package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "video_projects")
data class VideoProjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val topic: String,
    val durationMinutes: Int,
    val language: String,
    val aspectRatio: String,
    val narratorVoice: String,
    val speakingSpeed: Float = 1.0f,
    val emotion: String,
    val characterBible: String,
    val visualStyle: String,
    val backgroundMusicPath: String? = null,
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
