package com.example.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.data.local.SceneEntity
import com.example.data.local.VideoProjectEntity
import com.example.domain.model.AspectRatioOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

data class Mp4ExportProgress(
    val phase: String,
    val currentScene: Int,
    val totalScenes: Int,
    val progress: Float
)

data class Mp4ExportResult(
    val file: File,
    val durationSeconds: Int,
    val width: Int,
    val height: Int,
    val includesAudio: Boolean,
    val warning: String? = null
)

object Mp4VideoExporter {

    private const val VIDEO_FPS = 15
    private const val VIDEO_BITRATE = 2_200_000
    private const val AUDIO_SAMPLE_RATE = 44_100
    private const val AUDIO_CHANNEL_COUNT = 1
    private const val AUDIO_BITRATE = 96_000

    suspend fun exportProjectToMp4(
        context: Context,
        project: VideoProjectEntity,
        scenes: List<SceneEntity>,
        onProgress: (Mp4ExportProgress) -> Unit
    ): Result<Mp4ExportResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(scenes.isNotEmpty()) { "Add at least one scene before exporting MP4." }

            val aspect = AspectRatioOption.fromCode(project.aspectRatio)
            val width = aspect.videoWidth
            val height = aspect.videoHeight

            val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
            val tempVideoFile = File(exportDir, "${project.id}_video_tmp.mp4")
            val tempAudioFile = File(exportDir, "${project.id}_audio_tmp.m4a")
            val finalFile = File(exportDir, "waleed_${project.id}.mp4")

            tempVideoFile.delete()
            tempAudioFile.delete()
            finalFile.delete()

            val sceneAudioData = scenes.mapIndexed { idx, scene ->
                currentCoroutineContext().ensureActive()
                onProgress(
                    Mp4ExportProgress(
                        phase = "Loading scene audio tracks",
                        currentScene = idx + 1,
                        totalScenes = scenes.size,
                        progress = 0.08f * ((idx + 1).toFloat() / scenes.size)
                    )
                )
                scene.audioPath?.let { path ->
                    AudioPcmUtils.decodeFileToMonoPcm(File(path), AUDIO_SAMPLE_RATE)
                }
            }

            val musicPcm = project.backgroundMusicPath?.let { path ->
                AudioPcmUtils.decodeFileToMonoPcm(File(path), AUDIO_SAMPLE_RATE)
            }

            val sceneDurationsSec = scenes.mapIndexed { idx, scene ->
                val pcmSamples = sceneAudioData[idx]?.size ?: 0
                val audioSec = ceil(pcmSamples.toDouble() / AUDIO_SAMPLE_RATE.toDouble()).toInt()
                max(scene.durationSeconds.coerceAtLeast(3), audioSec)
            }
            val totalDurationSec = sceneDurationsSec.sum().coerceAtLeast(1)

            // 1. Encode 720p H.264 video with pan/zoom motion & crossfade transitions
            encodeVideoTrack(
                project = project,
                scenes = scenes,
                sceneDurationsSec = sceneDurationsSec,
                width = width,
                height = height,
                outputFile = tempVideoFile,
                onProgress = { sceneIdx, frac ->
                    onProgress(
                        Mp4ExportProgress(
                            phase = "Rendering 720p H.264 scenes",
                            currentScene = sceneIdx + 1,
                            totalScenes = scenes.size,
                            progress = 0.1f + (0.65f * frac)
                        )
                    )
                }
            )

            // 2. Encode mixed narration + optional background music AAC track
            val hasAnyAudio = sceneAudioData.any { it != null && it.isNotEmpty() } ||
                (musicPcm != null && musicPcm.isNotEmpty())
            var audioEncoded = false
            var warning: String? = null

            if (hasAnyAudio) {
                val audioAttempt = runCatching {
                    onProgress(
                        Mp4ExportProgress(
                            phase = "Mixing voice & music (AAC)",
                            currentScene = scenes.size,
                            totalScenes = scenes.size,
                            progress = 0.78f
                        )
                    )
                    encodeMixedAudioTrack(
                        sceneAudioData = sceneAudioData,
                        sceneDurationsSec = sceneDurationsSec,
                        backgroundMusicPcm = musicPcm,
                        outputFile = tempAudioFile
                    )
                }
                if (audioAttempt.isSuccess && tempAudioFile.exists() && tempAudioFile.length() > 0L) {
                    audioEncoded = true
                } else {
                    warning = "Audio track could not be encoded (${audioAttempt.exceptionOrNull()?.localizedMessage ?: "unknown error"}); exported video-only MP4."
                }
            }

            // 3. Mux into final MP4
            onProgress(
                Mp4ExportProgress(
                    phase = "Muxing playable MP4",
                    currentScene = scenes.size,
                    totalScenes = scenes.size,
                    progress = 0.90f
                )
            )

            if (audioEncoded) {
                muxVideoAndAudio(tempVideoFile, tempAudioFile, finalFile)
            } else {
                tempVideoFile.copyTo(finalFile, overwrite = true)
            }

            tempVideoFile.delete()
            tempAudioFile.delete()

            onProgress(
                Mp4ExportProgress(
                    phase = "MP4 Ready",
                    currentScene = scenes.size,
                    totalScenes = scenes.size,
                    progress = 1.0f
                )
            )

            Mp4ExportResult(
                file = finalFile,
                durationSeconds = totalDurationSec,
                width = width,
                height = height,
                includesAudio = audioEncoded,
                warning = warning
            )
        }
    }

    fun saveMp4ToMoviesGallery(
        context: Context,
        sourceFile: File,
        videoTitle: String
    ): Result<Uri> = runCatching {
        require(sourceFile.exists() && sourceFile.length() > 0L) { "Exported MP4 file was not found." }
        val sanitizedTitle = videoTitle
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .take(40)
            .ifBlank { "waleed_ai_video" }
        val displayName = "${sanitizedTitle}_${System.currentTimeMillis()}.mp4"

        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MOVIES}/WaleedAIVideoMaker"
                )
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Unable to create MediaStore video entry.")

        resolver.openOutputStream(uri)?.use { out ->
            FileInputStream(sourceFile).use { input ->
                input.copyTo(out)
            }
        } ?: error("Unable to write MP4 bytes to gallery.")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        uri
    }

    private suspend fun encodeVideoTrack(
        project: VideoProjectEntity,
        scenes: List<SceneEntity>,
        sceneDurationsSec: List<Int>,
        width: Int,
        height: Int,
        outputFile: File,
        onProgress: (Int, Float) -> Unit
    ) {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, VIDEO_BITRATE)
            setInteger(MediaFormat.KEY_FRAME_RATE, VIDEO_FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = encoder.createInputSurface()
        encoder.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false

        val egl = EglTransitionRenderer(inputSurface, width, height)
        val bufferInfo = MediaCodec.BufferInfo()
        val totalFrames = sceneDurationsSec.sum() * VIDEO_FPS
        val transitionFrames = (VIDEO_FPS * 0.45f).toInt().coerceAtLeast(1)
        var globalFrameIndex = 0L

        try {
            scenes.forEachIndexed { sceneIdx, scene ->
                currentCoroutineContext().ensureActive()
                val currentBmp = buildSceneBitmap(
                    scene = scene,
                    width = width,
                    height = height,
                    subtitlesEnabled = project.subtitlesEnabled
                )
                val nextBmp = if (sceneIdx < scenes.lastIndex) {
                    buildSceneBitmap(
                        scene = scenes[sceneIdx + 1],
                        width = width,
                        height = height,
                        subtitlesEnabled = project.subtitlesEnabled
                    )
                } else null

                egl.uploadTextures(currentBmp, nextBmp)
                currentBmp.recycle()
                nextBmp?.recycle()

                val sceneFrames = sceneDurationsSec[sceneIdx] * VIDEO_FPS
                val panDirection = if (sceneIdx % 2 == 0) 1f else -1f

                for (f in 0 until sceneFrames) {
                    currentCoroutineContext().ensureActive()
                    val t = if (sceneFrames > 1) f.toFloat() / (sceneFrames - 1) else 0f

                    val zoom = if (project.cinematicMotionEnabled) 1.0f + (0.08f * t) else 1.0f
                    val panX = if (project.cinematicMotionEnabled) panDirection * 0.03f * (t - 0.5f) else 0f

                    val blendNext = if (nextBmp != null && project.cinematicMotionEnabled && f >= sceneFrames - transitionFrames) {
                        val rem = (f - (sceneFrames - transitionFrames)).toFloat() / transitionFrames.toFloat()
                        rem.coerceIn(0f, 1f)
                    } else 0f

                    egl.drawFrame(zoom = zoom, panX = panX, blendToNext = blendNext)

                    val ptsNs = (globalFrameIndex * 1_000_000_000L) / VIDEO_FPS
                    egl.setPresentationTime(ptsNs)
                    egl.swapBuffers()

                    val drained = drainEncoder(encoder, bufferInfo, muxer, trackIndex, muxerStarted, endOfStream = false)
                    trackIndex = drained.first
                    muxerStarted = drained.second

                    globalFrameIndex++
                    if (f % 4 == 0) {
                        onProgress(sceneIdx, globalFrameIndex.toFloat() / totalFrames.coerceAtLeast(1))
                    }
                }
            }

            encoder.signalEndOfInputStream()
            val drained = drainEncoder(encoder, bufferInfo, muxer, trackIndex, muxerStarted, endOfStream = true)
            muxerStarted = drained.second
        } finally {
            egl.release()
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private fun drainEncoder(
        encoder: MediaCodec,
        bufferInfo: MediaCodec.BufferInfo,
        muxer: MediaMuxer,
        initialTrackIndex: Int,
        initialMuxerStarted: Boolean,
        endOfStream: Boolean
    ): Pair<Int, Boolean> {
        var trackIndex = initialTrackIndex
        var muxerStarted = initialMuxerStarted
        val timeoutUs = if (endOfStream) 10_000L else 0L

        while (true) {
            val outIndex = encoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) break
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (muxerStarted) error("Encoder output format changed twice.")
                    trackIndex = muxer.addTrack(encoder.outputFormat)
                    muxer.start()
                    muxerStarted = true
                }
                outIndex >= 0 -> {
                    val encodedData = encoder.getOutputBuffer(outIndex)
                        ?: error("Encoder output buffer $outIndex was null.")
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        bufferInfo.size = 0
                    }
                    if (bufferInfo.size > 0 && muxerStarted) {
                        encodedData.position(bufferInfo.offset)
                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                    }
                    encoder.releaseOutputBuffer(outIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        }
        return trackIndex to muxerStarted
    }

    private fun buildSceneBitmap(
        scene: SceneEntity,
        width: Int,
        height: Int,
        subtitlesEnabled: Boolean
    ): Bitmap {
        val base = scene.imagePath?.let { path ->
            val file = File(path)
            if (file.exists()) {
                BitmapFactory.decodeFile(path)?.let { decoded ->
                    val cropped = StoryboardCardRenderer.centerCropToSize(decoded, width, height)
                    if (cropped != decoded) decoded.recycle()
                    cropped
                }
            } else null
        } ?: createDarkAtmosphereFallbackBitmap(scene, width, height)

        val output = base.copy(Bitmap.Config.ARGB_8888, true)
        base.recycle()

        if (subtitlesEnabled) {
            val subtitleText = listOf(scene.narrationText, scene.dialogueText)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .trim()
                .take(150)

            if (subtitleText.isNotEmpty()) {
                val canvas = Canvas(output)
                val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#CC070917")
                }
                val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = (width * 0.033f).coerceIn(22f, 32f)
                }
                val layoutWidth = (width - 88).coerceAtLeast(200)
                val layout = StaticLayout.Builder
                    .obtain(subtitleText, 0, subtitleText.length, textPaint, layoutWidth)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setMaxLines(3)
                    .build()

                val barTop = height - layout.height - 64f
                val rect = RectF(24f, barTop, width - 24f, height - 20f)
                canvas.drawRoundRect(rect, 22f, 22f, barPaint)
                canvas.save()
                canvas.translate(44f, barTop + 18f)
                layout.draw(canvas)
                canvas.restore()
            }
        }
        return output
    }

    private fun createDarkAtmosphereFallbackBitmap(
        scene: SceneEntity,
        width: Int,
        height: Int
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(
                    Color.parseColor("#0A0D22"),
                    Color.parseColor("#1D134B"),
                    Color.parseColor("#0D214F")
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (width * 0.045f).coerceIn(26f, 44f)
            isFakeBoldText = true
        }
        val title = scene.title.ifBlank { "Scene ${scene.sceneIndex + 1}" }
        val layout = StaticLayout.Builder
            .obtain(title, 0, title.length, titlePaint, (width - 120).coerceAtLeast(200))
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(3)
            .build()
        canvas.save()
        canvas.translate(60f, (height - layout.height) * 0.42f)
        layout.draw(canvas)
        canvas.restore()
        return bitmap
    }

    private fun encodeMixedAudioTrack(
        sceneAudioData: List<ShortArray?>,
        sceneDurationsSec: List<Int>,
        backgroundMusicPcm: ShortArray?,
        outputFile: File
    ) {
        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            AUDIO_SAMPLE_RATE,
            AUDIO_CHANNEL_COUNT
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BITRATE)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoder.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false
        val info = MediaCodec.BufferInfo()
        var totalSamplesQueued = 0L

        try {
            val chunkSamples = 1024
            val chunkBytes = ByteArray(chunkSamples * 2)
            val hasMusic = backgroundMusicPcm != null && backgroundMusicPcm.isNotEmpty()

            sceneDurationsSec.forEachIndexed { idx, durationSec ->
                val targetSamples = durationSec * AUDIO_SAMPLE_RATE
                val voicePcm = sceneAudioData[idx]
                var offset = 0
                while (offset < targetSamples) {
                    val count = min(chunkSamples, targetSamples - offset)
                    val bb = ByteBuffer.wrap(chunkBytes, 0, count * 2).order(ByteOrder.LITTLE_ENDIAN)
                    for (i in 0 until count) {
                        val sIdx = offset + i
                        val voiceSample = if (voicePcm != null && sIdx < voicePcm.size) voicePcm[sIdx].toFloat() else 0f
                        val musicSample = if (hasMusic) {
                            val globalIdx = ((totalSamplesQueued + i) % backgroundMusicPcm!!.size).toInt()
                            backgroundMusicPcm[globalIdx].toFloat() * 0.16f
                        } else 0f

                        val mixed = (voiceSample * 0.96f + musicSample)
                            .toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            .toShort()
                        bb.putShort(mixed)
                    }

                    val inIdx = encoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        inBuf.put(chunkBytes, 0, count * 2)
                        val ptsUs = (totalSamplesQueued * 1_000_000L) / AUDIO_SAMPLE_RATE
                        encoder.queueInputBuffer(inIdx, 0, count * 2, ptsUs, 0)
                        totalSamplesQueued += count
                        offset += count
                    }
                    val drained = drainEncoder(encoder, info, muxer, trackIndex, muxerStarted, endOfStream = false)
                    trackIndex = drained.first
                    muxerStarted = drained.second
                }
            }

            while (true) {
                val inIdx = encoder.dequeueInputBuffer(10_000L)
                if (inIdx >= 0) {
                    val ptsUs = (totalSamplesQueued * 1_000_000L) / AUDIO_SAMPLE_RATE
                    encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    break
                }
            }
            val drained = drainEncoder(encoder, info, muxer, trackIndex, muxerStarted, endOfStream = true)
            muxerStarted = drained.second
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private fun muxVideoAndAudio(videoFile: File, audioFile: File, outputFile: File) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false

        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)

            videoExtractor.selectTrack(0)
            audioExtractor.selectTrack(0)

            val videoOutTrack = muxer.addTrack(videoExtractor.getTrackFormat(0))
            val audioOutTrack = muxer.addTrack(audioExtractor.getTrackFormat(0))
            muxer.start()
            muxerStarted = true

            val buf = ByteBuffer.allocate(512 * 1024)
            val info = MediaCodec.BufferInfo()

            while (true) {
                val size = videoExtractor.readSampleData(buf, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = videoExtractor.sampleTime
                info.flags = if ((videoExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else 0
                muxer.writeSampleData(videoOutTrack, buf, info)
                videoExtractor.advance()
            }

            while (true) {
                val size = audioExtractor.readSampleData(buf, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = audioExtractor.sampleTime
                info.flags = 0
                muxer.writeSampleData(audioOutTrack, buf, info)
                audioExtractor.advance()
            }
        } finally {
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private class EglTransitionRenderer(
        surface: android.view.Surface,
        private val width: Int,
        private val height: Int
    ) {
        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        private var programId = 0
        private var texCurrentId = 0
        private var texNextId = 0
        private var posHandle = 0
        private var texCoordHandle = 0
        private var zoomHandle = 0
        private var panXHandle = 0
        private var blendHandle = 0
        private var texCurrentUniform = 0
        private var texNextUniform = 0

        private val vertexData: FloatBuffer = ByteBuffer
            .allocateDirect(4 * 4 * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(
                floatArrayOf(
                    -1f, -1f, 0f, 1f,
                    1f, -1f, 1f, 1f,
                    -1f, 1f, 0f, 0f,
                    1f, 1f, 1f, 0f
                )
            ).apply { position(0) }

        init {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            EGL14.eglInitialize(eglDisplay, version, 0, version, 1)

            val attribList = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                0x3142, 1,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0)

            val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
            EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)

            val vsCode = """
                attribute vec2 aPosition;
                attribute vec2 aTexCoord;
                uniform float uZoom;
                uniform float uPanX;
                varying vec2 vTexCoord;
                varying vec2 vNextCoord;
                void main() {
                    gl_Position = vec4(aPosition, 0.0, 1.0);
                    vTexCoord = clamp((aTexCoord - 0.5) / uZoom + vec2(0.5 + uPanX, 0.5), 0.0, 1.0);
                    vNextCoord = aTexCoord;
                }
            """.trimIndent()
            val fsCode = """
                precision mediump float;
                varying vec2 vTexCoord;
                varying vec2 vNextCoord;
                uniform sampler2D uTexCurrent;
                uniform sampler2D uTexNext;
                uniform float uBlend;
                void main() {
                    vec4 c1 = texture2D(uTexCurrent, vTexCoord);
                    vec4 c2 = texture2D(uTexNext, vNextCoord);
                    gl_FragColor = mix(c1, c2, uBlend);
                }
            """.trimIndent()

            val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsCode)
            val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsCode)
            programId = GLES20.glCreateProgram()
            GLES20.glAttachShader(programId, vs)
            GLES20.glAttachShader(programId, fs)
            GLES20.glLinkProgram(programId)

            posHandle = GLES20.glGetAttribLocation(programId, "aPosition")
            texCoordHandle = GLES20.glGetAttribLocation(programId, "aTexCoord")
            zoomHandle = GLES20.glGetUniformLocation(programId, "uZoom")
            panXHandle = GLES20.glGetUniformLocation(programId, "uPanX")
            blendHandle = GLES20.glGetUniformLocation(programId, "uBlend")
            texCurrentUniform = GLES20.glGetUniformLocation(programId, "uTexCurrent")
            texNextUniform = GLES20.glGetUniformLocation(programId, "uTexNext")

            val texIds = IntArray(2)
            GLES20.glGenTextures(2, texIds, 0)
            texCurrentId = texIds[0]
            texNextId = texIds[1]
            listOf(texCurrentId, texNextId).forEach { id ->
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            }
        }

        fun uploadTextures(current: Bitmap, next: Bitmap?) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texCurrentId)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, current, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texNextId)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, next ?: current, 0)
        }

        fun drawFrame(zoom: Float, panX: Float, blendToNext: Float) {
            GLES20.glViewport(0, 0, width, height)
            GLES20.glClearColor(0.035f, 0.043f, 0.102f, 1.0f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

            GLES20.glUseProgram(programId)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texCurrentId)
            GLES20.glUniform1i(texCurrentUniform, 0)

            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texNextId)
            GLES20.glUniform1i(texNextUniform, 1)

            GLES20.glUniform1f(zoomHandle, zoom)
            GLES20.glUniform1f(panXHandle, panX)
            GLES20.glUniform1f(blendHandle, blendToNext)

            vertexData.position(0)
            GLES20.glEnableVertexAttribArray(posHandle)
            GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 16, vertexData)

            vertexData.position(2)
            GLES20.glEnableVertexAttribArray(texCoordHandle)
            GLES20.glVertexAttribPointer(texCoordHandle, 2, GLES20.GL_FLOAT, false, 16, vertexData)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }

        fun setPresentationTime(ptsNs: Long) {
            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ptsNs)
        }

        fun swapBuffers() {
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        }

        fun release() {
            GLES20.glDeleteTextures(2, intArrayOf(texCurrentId, texNextId), 0)
            if (programId != 0) GLES20.glDeleteProgram(programId)
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglReleaseThread()
                EGL14.eglTerminate(eglDisplay)
            }
        }

        private fun compileShader(type: Int, code: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, code)
            GLES20.glCompileShader(shader)
            return shader
        }
    }
}
