package com.example.data.local

import androidx.room.Embedded
import androidx.room.Relation

data class VideoProjectWithScenes(
    @Embedded val project: VideoProjectEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "projectId"
    )
    val scenes: List<SceneEntity>
) {
    val orderedScenes: List<SceneEntity>
        get() = scenes.sortedBy { it.sceneIndex }
}
