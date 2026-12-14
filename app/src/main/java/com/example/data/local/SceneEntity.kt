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
    val narrationText: String,
    val visualPrompt: String,
    val characterNotes: String,
    val durationSeconds: Int,
    val scriptStatus: String,
    val imageStatus: String,
    val audioStatus: String,
    val imagePath: String? = null,
    val audioPath: String? = null,
    val isSampleNotice: Boolean = false,
    val errorMessage: String? = null
)
