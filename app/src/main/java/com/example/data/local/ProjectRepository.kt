package com.example.data.local

import kotlinx.coroutines.flow.Flow

class ProjectRepository(private val dao: VideoProjectDao) {
    fun observeAllProjects(): Flow<List<VideoProjectWithScenes>> =
        dao.observeAllProjectsWithScenes()

    fun observeProjectsForOwner(ownerUid: String): Flow<List<VideoProjectWithScenes>> =
        dao.observeProjectsWithScenesForOwner(ownerUid)

    fun observeProject(projectId: String): Flow<VideoProjectWithScenes?> =
        dao.observeProjectWithScenes(projectId)

    suspend fun getProject(projectId: String): VideoProjectWithScenes? =
        dao.getProjectWithScenes(projectId)

    suspend fun createProjectWithScenes(
        project: VideoProjectEntity,
        scenes: List<SceneEntity>
    ) {
        dao.insertProject(project)
        dao.insertScenes(scenes)
    }

    suspend fun updateProject(project: VideoProjectEntity) {
        dao.updateProject(project.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun upsertScene(scene: SceneEntity, touchProjectId: String? = null) {
        dao.upsertScene(scene)
        if (touchProjectId != null) {
            dao.getProjectWithScenes(touchProjectId)?.project?.let { current ->
                dao.updateProject(current.copy(updatedAt = System.currentTimeMillis()))
            }
        }
    }

    suspend fun deleteProject(projectId: String) {
        dao.deleteProjectById(projectId)
    }

    suspend fun deleteScene(sceneId: String) {
        dao.deleteSceneById(sceneId)
    }
}
