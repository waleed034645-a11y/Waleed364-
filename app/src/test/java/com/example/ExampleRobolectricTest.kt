package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ProjectRepository
import com.example.data.local.SceneEntity
import com.example.data.local.VideoProjectEntity
import com.example.domain.model.AspectRatioOption
import com.example.domain.model.AssetStatus
import com.example.domain.model.GeminiTtsVoiceCatalog
import com.example.domain.model.NarrationEmotion
import com.example.domain.model.ProjectStatus
import com.example.domain.model.VideoDurationOption
import com.example.domain.model.VideoLanguage
import com.example.domain.model.VoiceGenderStyle
import com.example.media.AudioPcmUtils
import com.example.media.StoryboardCardRenderer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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
    fun `gemini built-in voice catalog includes 30 voices with female and male styles`() {
        val voices = GeminiTtsVoiceCatalog.builtInVoices
        assertEquals(30, voices.size)
        assertTrue(voices.any { it.genderStyle == VoiceGenderStyle.FEMALE && it.name == "Kore" })
        assertTrue(voices.any { it.genderStyle == VoiceGenderStyle.MALE && it.name == "Charon" })
        assertEquals("Charon", GeminiTtsVoiceCatalog.findByName("charon").name)
    }

    @Test
    fun `aspect ratios and durations match specification`() {
        assertEquals(720, AspectRatioOption.PORTRAIT_9_16.videoWidth)
        assertEquals(1280, AspectRatioOption.PORTRAIT_9_16.videoHeight)
        assertEquals(1280, AspectRatioOption.LANDSCAPE_16_9.videoWidth)
        assertEquals(720, AspectRatioOption.LANDSCAPE_16_9.videoHeight)
        assertEquals(listOf(1, 5, 10, 15, 20, 30), VideoDurationOption.entries.map { it.minutes })
        assertEquals(listOf("Urdu", "Roman Urdu", "Hindi", "English"), VideoLanguage.entries.map { it.displayName })
    }

    @Test
    fun `audio pcm utils split long narration chunks and encode valid wav`() {
        val longText = List(12) { idx ->
            "Scene sentence number ${idx + 1} tells part of the adventure clearly across the valley."
        }.joinToString(" ")
        val chunks = AudioPcmUtils.splitNarrationIntoChunks(longText, maxChunkChars = 220)
        assertTrue(chunks.size > 2)
        assertTrue(chunks.all { it.length <= 220 })

        val context = ApplicationProvider.getApplicationContext<Context>()
        val wavFile = File(context.cacheDir, "test_tts_output.wav").apply { delete() }
        val rawSamples = ShortArray(4800) { i -> ((i % 100) * 120).toShort() }
        AudioPcmUtils.writeMonoWav(rawSamples, 24_000, wavFile)
        assertTrue(wavFile.exists() && wavFile.length() > 44L)

        val readBack = AudioPcmUtils.readWavFileAsMono(wavFile, 24_000)
        assertNotNull(readBack)
        assertEquals(4800, readBack!!.size)
        wavFile.delete()
    }

    @Test
    fun `centerCropToSize outputs exact 720p portrait and landscape dimensions`() {
        val src = Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.MAGENTA)
        }
        val portrait = StoryboardCardRenderer.centerCropToSize(
            src,
            AspectRatioOption.PORTRAIT_9_16.videoWidth,
            AspectRatioOption.PORTRAIT_9_16.videoHeight
        )
        assertEquals(720, portrait.width)
        assertEquals(1280, portrait.height)

        val landscape = StoryboardCardRenderer.centerCropToSize(
            src,
            AspectRatioOption.LANDSCAPE_16_9.videoWidth,
            AspectRatioOption.LANDSCAPE_16_9.videoHeight
        )
        assertEquals(1280, landscape.width)
        assertEquals(720, landscape.height)

        portrait.recycle()
        landscape.recycle()
        src.recycle()
    }

    @Test
    fun `room database persists and resumes unfinished project scenes`() = runTest {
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
                durationMinutes = 10,
                language = VideoLanguage.ROMAN_URDU.name,
                aspectRatio = AspectRatioOption.LANDSCAPE_16_9.code,
                narratorVoice = "Kore",
                speakingSpeed = 1.0f,
                emotion = NarrationEmotion.STORYTELLING.name,
                characterBible = "Astronaut Zara wearing navy suit",
                visualStyle = "Midnight blue nebula",
                status = ProjectStatus.PAUSED.name,
                lastCompletedSceneIndex = 0
            )
            val scene1 = SceneEntity(
                id = "s-1",
                projectId = "proj-1",
                sceneIndex = 0,
                title = "Launch",
                sceneDescription = "Countdown at launch pad",
                narrationText = "Safar shuru hota hai.",
                dialogueText = "Zara: Taiyar ho?",
                visualPrompt = "Rocket pad under deep blue twilight",
                characterName = "Zara",
                characterVoice = "Aoede",
                emotion = NarrationEmotion.DRAMATIC.name,
                durationSeconds = 30,
                scriptStatus = AssetStatus.AI_READY.name,
                imageStatus = AssetStatus.AI_READY.name,
                audioStatus = AssetStatus.AI_READY.name
            )
            val scene2 = SceneEntity(
                id = "s-2",
                projectId = "proj-1",
                sceneIndex = 1,
                title = "Orbit",
                sceneDescription = "Rocket enters orbit",
                narrationText = "Hum khala mein daakhil ho chuke hain.",
                dialogueText = "",
                visualPrompt = "Earth horizon glow",
                characterName = "Narrator",
                characterVoice = "Charon",
                emotion = NarrationEmotion.CALM.name,
                durationSeconds = 30,
                scriptStatus = AssetStatus.AI_READY.name,
                imageStatus = AssetStatus.PENDING.name,
                audioStatus = AssetStatus.PENDING.name
            )

            repository.createProjectWithScenes(project, listOf(scene2, scene1))
            val loaded = repository.getProject("proj-1")
            assertNotNull(loaded)
            assertEquals(2, loaded!!.orderedScenes.size)
            assertEquals(0, loaded.orderedScenes[0].sceneIndex)
            assertEquals("Aoede", loaded.orderedScenes[0].characterVoice)
            assertEquals(1, loaded.orderedScenes[1].sceneIndex)
            assertEquals("Charon", loaded.orderedScenes[1].characterVoice)
            assertEquals(ProjectStatus.PAUSED.name, loaded.project.status)
        } finally {
            db.close()
        }
    }
}
