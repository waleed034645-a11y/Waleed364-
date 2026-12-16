package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VideoProjectDao {
    @Transaction
    @Query("SELECT * FROM video_projects ORDER BY updatedAt DESC")
    fun observeAllProjectsWithScenes(): Flow<List<VideoProjectWithScenes>>

    @Transaction
    @Query("SELECT * FROM video_projects WHERE ownerUid = :ownerUid ORDER BY updatedAt DESC")
    fun observeProjectsWithScenesForOwner(ownerUid: String): Flow<List<VideoProjectWithScenes>>

    @Transaction
    @Query("SELECT * FROM video_projects WHERE id = :projectId")
    fun observeProjectWithScenes(projectId: String): Flow<VideoProjectWithScenes?>

    @Transaction
    @Query("SELECT * FROM video_projects WHERE id = :projectId")
    suspend fun getProjectWithScenes(projectId: String): VideoProjectWithScenes?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProject(project: VideoProjectEntity)

    @Update
    suspend fun updateProject(project: VideoProjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScenes(scenes: List<SceneEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertScene(scene: SceneEntity)

    @Query("DELETE FROM video_projects WHERE id = :projectId")
    suspend fun deleteProjectById(projectId: String)

    @Query("DELETE FROM video_scenes WHERE id = :sceneId")
    suspend fun deleteSceneById(sceneId: String)
}
