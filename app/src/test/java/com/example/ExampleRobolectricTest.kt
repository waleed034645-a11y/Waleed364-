package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ProjectRepository
import com.example.data.local.SceneEntity
import com.example.data.local.VideoProjectEntity
import com.example.domain.model.AspectRatioOption
import com.example.domain.model.AssetStatus
import com.example.domain.model.AudioMixSettings
import com.example.domain.model.DiscoveredVideoModelsInfo
import com.example.domain.model.GeminiTtsVoiceCatalog
import com.example.domain.model.GenerationMode
import com.example.domain.model.NarrationEmotion
import com.example.domain.model.ProjectStatus
import com.example.domain.model.VideoCategory
import com.example.domain.model.VideoClipStatus
import com.example.domain.model.VideoDurationOption
import com.example.domain.model.VideoLanguage
import com.example.domain.model.VoiceGenderStyle
import com.example.media.AudioPcmUtils
import com.example.media.Mp4VideoExporter
import com.example.media.StoryboardCardRenderer
import com.example.ui.HomePromptState
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.WaleedStudioTheme
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `home screen renders prompt, categories, 10s button, and video unavailability status`() {
        val unavailableInfo = DiscoveredVideoModelsInfo(
            freeEligible = false,
            billingRequired = true,
            statusMessage = "Free video generation is currently unavailable on standard free tier."
        )
        composeRule.setContent {
            WaleedStudioTheme {
                HomeScreen(
                    form = HomePromptState(),
                    projects = emptyList(),
                    videoModelsInfo = unavailableInfo,
                    isGeneratingStory = false,
                    isRunningInstant10s = false,
                    storyStreamStatus = "",
                    errorMessage = null,
                    onUpdateForm = {},
                    onRefreshModels = {},
                    onGenerateVideo = {},
                    onGenerate10SecondVideo = {},
                    onResumeProject = {},
                    onOpenExportScreen = {},
                    onDeleteProject = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Waleed AI Video Maker").assertIsDisplayed()
        composeRule.onNodeWithTag("video_model_status_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Free video generation is currently unavailable on standard free tier.").assertIsDisplayed()
        composeRule.onNodeWithTag("home_prompt_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("category_chip_islamic").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("category_chip_gaming").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("duration_chip_30").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("language_chip_roman_urdu").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("aspect_ratio_9_16").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("generate_10s_video_button").performScrollTo().assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithTag("generate_video_button").performScrollTo().assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun `home screen enables both generate buttons when prompt is non-empty`() {
        composeRule.setContent {
            WaleedStudioTheme {
                HomeScreen(
                    form = HomePromptState(prompt = "A moonlit caravan story"),
                    projects = emptyList(),
                    videoModelsInfo = DiscoveredVideoModelsInfo(freeEligible = true, recommendedModel = "veo-free"),
                    isGeneratingStory = false,
                    isRunningInstant10s = false,
                    storyStreamStatus = "",
                    errorMessage = null,
                    onUpdateForm = {},
                    onRefreshModels = {},
                    onGenerateVideo = {},
                    onGenerate10SecondVideo = {},
                    onResumeProject = {},
                    onOpenExportScreen = {},
                    onDeleteProject = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("generate_10s_video_button").performScrollTo().assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithTag("generate_video_button").performScrollTo().assertIsDisplayed().assertIsEnabled()
    }

    @Test
    fun `app name matches Waleed AI Video Maker`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Waleed AI Video Maker", context.getString(R.string.app_name))
    }

    @Test
    fun `all 7 video categories, audio mix defaults, and 30 voices are configured`() {
        assertEquals(
            listOf("Cartoon", "Islamic", "Horror", "Funny", "Story", "Educational", "Gaming"),
            VideoCategory.entries.map { it.displayName }
        )
        val mix = AudioMixSettings()
        assertEquals(1.0f, mix.dialogueVolume)
        assertEquals(false, mix.dialogueMuted)
        assertEquals(0.25f, mix.musicVolume)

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
    fun `export eligibility enforces real clips or explicit motion fallback consent`() {
        val baseProject = VideoProjectEntity(
            id = "p-consent",
            title = "Consent Test",
            topic = "Desert",
            durationMinutes = 1,
            language = VideoLanguage.ENGLISH.name,
            aspectRatio = AspectRatioOption.PORTRAIT_9_16.code,
            narratorVoice = "Kore",
            emotion = NarrationEmotion.STORYTELLING.name,
            characterBible = "Traveler",
            visualStyle = "Cinematic",
            useMotionFallbackConsent = false,
            status = ProjectStatus.DRAFT.name
        )
        val sceneNoClip = SceneEntity(
            id = "s-nc",
            projectId = "p-consent",
            sceneIndex = 0,
            title = "Opening",
            sceneDescription = "Dunes",
            narrationText = "Night falls.",
            dialogueText = "",
            visualPrompt = "Golden dunes",
            characterName = "Narrator",
            characterVoice = "Kore",
            emotion = NarrationEmotion.STORYTELLING.name,
            durationSeconds = 5,
            scriptStatus = AssetStatus.AI_READY.name,
            imageStatus = AssetStatus.AI_READY.name,
            audioStatus = AssetStatus.AI_READY.name
        )

        val blocked = Mp4VideoExporter.validateExportEligibility(baseProject, listOf(sceneNoClip))
        assertNotNull(blocked)
        assertTrue(blocked!!.contains("consent", ignoreCase = true))

        val consented = Mp4VideoExporter.validateExportEligibility(
            baseProject.copy(useMotionFallbackConsent = true),
            listOf(sceneNoClip)
        )
        assertNull(consented)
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
    fun `daily credit limit and free credit schedule match 100 daily and 25 for 30 min`() {
        assertEquals(100, com.example.domain.model.CreditPricing.DAILY_CREDIT_LIMIT)
        assertEquals(1, com.example.domain.model.CreditPricing.TEN_SEC_CREDIT_COST)
        assertEquals(1, com.example.domain.model.CreditPricing.costForDuration(VideoDurationOption.MIN_1))
        assertEquals(4, com.example.domain.model.CreditPricing.costForDuration(VideoDurationOption.MIN_5))
        assertEquals(8, com.example.domain.model.CreditPricing.costForDuration(VideoDurationOption.MIN_10))
        assertEquals(13, com.example.domain.model.CreditPricing.costForDuration(VideoDurationOption.MIN_15))
        assertEquals(17, com.example.domain.model.CreditPricing.costForDuration(VideoDurationOption.MIN_20))
        assertEquals(25, com.example.domain.model.CreditPricing.costForDuration(VideoDurationOption.MIN_30))
        assertEquals("25 Free Credits", com.example.domain.model.CreditPricing.formatFreeCreditLabel(25))
    }

    @Test
    fun `auth screen renders Google sign-in button and 100 free daily credit overview`() {
        composeRule.setContent {
            WaleedStudioTheme {
                com.example.ui.screens.AuthScreen(
                    isSigningIn = false,
                    errorMessage = null,
                    onGoogleSignInClick = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auth_signin_button").performScrollTo().assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithText("100 Free Daily Credits Included").assertIsDisplayed()
        composeRule.onNodeWithText("30-Min Video = 25 Free Credits").assertIsDisplayed()
    }

    @Test
    fun `home screen renders Flow studio chips, wallet pill, settings button, and account button`() {
        composeRule.setContent {
            WaleedStudioTheme {
                HomeScreen(
                    form = HomePromptState(prompt = "Desert story"),
                    projects = emptyList(),
                    videoModelsInfo = DiscoveredVideoModelsInfo(freeEligible = false, statusMessage = "Checking..."),
                    isGeneratingStory = false,
                    isRunningInstant10s = false,
                    storyStreamStatus = "",
                    errorMessage = null,
                    onUpdateForm = {},
                    onRefreshModels = {},
                    onGenerateVideo = {},
                    onGenerate10SecondVideo = {},
                    onResumeProject = {},
                    onOpenExportScreen = {},
                    onDeleteProject = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("credits_wallet_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("flow_settings_button").assertIsDisplayed()
        composeRule.onNodeWithTag("account_profile_button").assertIsDisplayed()
    }

    @Test
    fun `room database v4 persists category, ownerUid, 10s mode, clip operation ids, and mixer settings`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repository = ProjectRepository(db.videoProjectDao())
            val project = VideoProjectEntity(
                id = "proj-1",
                ownerUid = "uid-alice",
                title = "Resumable 10s Film",
                topic = "Space Journey",
                category = VideoCategory.ISLAMIC.name,
                isInstantTenSecond = true,
                durationMinutes = 1,
                language = VideoLanguage.ROMAN_URDU.name,
                aspectRatio = AspectRatioOption.LANDSCAPE_16_9.code,
                narratorVoice = "Kore",
                speakingSpeed = 1.0f,
                emotion = NarrationEmotion.STORYTELLING.name,
                characterBible = "Astronaut Zara wearing navy suit",
                visualStyle = "Midnight blue nebula",
                dialogueVolume = 1.1f,
                musicVolume = 0.2f,
                ambienceSfxMuted = true,
                useMotionFallbackConsent = true,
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
                durationSeconds = 5,
                scriptStatus = AssetStatus.AI_READY.name,
                imageStatus = AssetStatus.AI_READY.name,
                audioStatus = AssetStatus.AI_READY.name,
                dialogueAudioStatus = AssetStatus.AI_READY.name,
                videoClipStatus = VideoClipStatus.POLLING.name,
                videoOperationId = "operations/veo-123",
                videoGenerationMode = GenerationMode.IMAGE_TO_VIDEO.name
            )

            repository.createProjectWithScenes(project, listOf(scene1))
            val loaded = repository.getProject("proj-1")
            assertNotNull(loaded)
            assertEquals("uid-alice", loaded!!.project.ownerUid)
            assertEquals(VideoCategory.ISLAMIC.name, loaded.project.category)
            assertTrue(loaded.project.isInstantTenSecond)
            assertTrue(loaded.project.ambienceSfxMuted)
            assertEquals(1, loaded.orderedScenes.size)
            assertEquals("operations/veo-123", loaded.orderedScenes[0].videoOperationId)
            assertEquals(GenerationMode.IMAGE_TO_VIDEO.name, loaded.orderedScenes[0].videoGenerationMode)
        } finally {
            db.close()
        }
    }
}
