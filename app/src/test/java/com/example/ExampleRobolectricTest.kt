package com.example

import android.content.Context
import android.graphics.BitmapFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.PlaceholderAiVideoRepository
import com.example.data.ai.ScriptGenerationRequest
import com.example.data.local.AppDatabase
import com.example.data.local.ProjectRepository
import com.example.data.local.SceneEntity
import com.example.data.local.VideoProjectEntity
import com.example.domain.model.AspectRatioOption
import com.example.domain.model.AssetStatus
import com.example.domain.model.ProjectStatus
import com.example.domain.model.VideoCategory
import com.example.domain.model.VideoDurationOption
import com.example.domain.model.VideoLanguage
import com.example.domain.model.WorkflowMode
import com.example.media.StoryboardCardRenderer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches Waleed AI Video Maker`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Waleed AI Video Maker", context.getString(R.string.app_name))
    }

    @Test
    fun `sample repository generates 30-minute scene breakdown with character consistency`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = PlaceholderAiVideoRepository(context)
        assertFalse(repo.isLiveAiConnected)

        val result = repo.generateSceneScripts(
            ScriptGenerationRequest(
                topic = "Patience in Hard Times",
                detailedPrompt = "Calm reflective narration",
                category = VideoCategory.ISLAMIC,
                duration = VideoDurationOption.MIN_30,
                language = VideoLanguage.ROMAN_URDU,
                characterBible = "Scholar in dark blue robe with warm lantern",
                visualStyle = "Lantern glow"
            )
        )

        assertTrue(result.isSuccess)
        val scenes = result.getOrThrow()
        assertEquals(30, scenes.size)
        assertEquals(1800, scenes.sumOf { it.durationSeconds })
        assertTrue(scenes.all { it.isSampleOutput })
        assertTrue(scenes.all { it.characterNotes.contains("dark blue robe") })
        assertTrue(scenes.first().narrationText.contains("[Sample Script"))
    }

    @Test
    fun `room database persists and resumes interrupted project scenes`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repository = ProjectRepository(db.videoProjectDao())
            val project = VideoProjectEntity(
                id = "proj-1",
                title = "Resumable Story",
                topic = "Space Journey",
                detailedPrompt = "Deep space documentary",
                category = VideoCategory.EDUCATIONAL.name,
                durationMinutes = 10,
                language = VideoLanguage.ENGLISH.name,
                voiceName = "",
                aspectRatio = AspectRatioOption.LANDSCAPE_16_9.code,
                characterBible = "Astronaut Zara",
                visualStyle = "Midnight blue nebula",
                workflowMode = WorkflowMode.MANUAL.name,
                status = ProjectStatus.PAUSED.name,
                lastCompletedSceneIndex = 0
            )
            val scene1 = SceneEntity(
                id = "s-1",
                projectId = "proj-1",
                sceneIndex = 0,
                title = "Launch",
                narrationText = "Liftoff begins.",
                visualPrompt = "Rocket pad",
                characterNotes = "Astronaut Zara",
                durationSeconds = 30,
                scriptStatus = AssetStatus.MANUAL_READY.name,
                imageStatus = AssetStatus.MANUAL_READY.name,
                audioStatus = AssetStatus.DEVICE_READY.name
            )
            val scene2 = SceneEntity(
                id = "s-2",
                projectId = "proj-1",
                sceneIndex = 1,
                title = "Orbit",
                narrationText = "Entering orbit.",
                visualPrompt = "Earth horizon",
                characterNotes = "Astronaut Zara",
                durationSeconds = 30,
                scriptStatus = AssetStatus.MANUAL_READY.name,
                imageStatus = AssetStatus.PENDING.name,
                audioStatus = AssetStatus.PENDING.name
            )

            repository.createProjectWithScenes(project, listOf(scene2, scene1))
            val loaded = repository.getProject("proj-1")
            assertNotNull(loaded)
            assertEquals(2, loaded!!.orderedScenes.size)
            assertEquals(0, loaded.orderedScenes[0].sceneIndex)
            assertEquals(1, loaded.orderedScenes[1].sceneIndex)
            assertEquals(ProjectStatus.PAUSED.name, loaded.project.status)
        } finally {
            db.close()
        }
    }

    @Test
    fun `storyboard renderer creates PNG matching 9_16 aspect ratio`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val outFile = File(context.cacheDir, "test_card_9_16.png").apply { delete() }

        StoryboardCardRenderer.renderSceneCard(
            outputFile = outFile,
            sceneNumber = 1,
            title = "Opening Scene",
            narrationExcerpt = "A dark purple studio story frame.",
            characterNotes = "Consistent hero",
            visualStyle = "Dark studio glow",
            category = VideoCategory.STORY,
            aspectRatio = AspectRatioOption.PORTRAIT_9_16,
            isSampleWatermark = false
        )

        assertTrue(outFile.exists())
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(outFile.absolutePath, opts)
        assertEquals(720, opts.outWidth)
        assertEquals(1280, opts.outHeight)
        outFile.delete()
    }
}
