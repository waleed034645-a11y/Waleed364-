package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "video_scenes",
    foreignKeys = [
        ForeignKey(
            entity = VideoProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["projectId"])]
)
data class SceneEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val sceneIndex: Int,
    val title: String,
    val sceneDescription: String,
    val narrationText: String,
    val dialogueText: String,
    val visualPrompt: String,
    val characterName: String,
    val characterVoice: String,
    val emotion: String,
    val durationSeconds: Int,
    val scriptStatus: String,
    val imageStatus: String,
    val audioStatus: String,
    val imagePath: String? = null,
    val audioPath: String? = null,
    val dialogueAudioPath: String? = null,
    val dialogueAudioStatus: String = "PENDING",
    val sfxAudioPath: String? = null,
    val videoClipPath: String? = null,
    val videoClipStatus: String = "NOT_STARTED",
    val videoOperationId: String? = null,
    val videoJobId: String? = null,
    val videoGenerationMode: String = "TEXT_TO_VIDEO",
    val videoErrorMessage: String? = null,
    val errorMessage: String? = null
)
