package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "video_projects")
data class VideoProjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val topic: String,
    val detailedPrompt: String,
    val category: String,
    val durationMinutes: Int,
    val language: String,
    val voiceName: String,
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val aspectRatio: String,
    val characterBible: String,
    val visualStyle: String,
    val workflowMode: String,
    val status: String,
    val lastCompletedSceneIndex: Int = -1,
    val exportedVideoPath: String? = null,
    val exportedGalleryUri: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
