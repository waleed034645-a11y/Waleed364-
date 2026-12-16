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
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Base64
import android.view.Surface
import com.example.data.local.SceneEntity
import com.example.data.local.VideoProjectEntity
import com.example.domain.model.AspectRatioOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh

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
    val usedAiVideoClips: Int,
    val warning: String? = null
)

object Mp4VideoExporter {

    private const val VIDEO_FPS = 20
    private const val VIDEO_BITRATE = 2_800_000
    private const val AUDIO_SAMPLE_RATE = 44_100
    private const val AUDIO_CHANNEL_COUNT = 1
    private const val AUDIO_BITRATE = 128_000

    fun extractLastFramePngBase64(videoFile: File): String? = runCatching {
        if (!videoFile.exists() || videoFile.length() <= 0L) return null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(videoFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(100L) ?: 1_000L
            val targetUs = ((durationMs - 120L).coerceAtLeast(0L)) * 1_000L
            val bmp = retriever.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L)
                ?: return null
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
            bmp.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrNull()

    fun readClipDurationSeconds(videoFile: File): Int {
        if (!videoFile.exists() || videoFile.length() <= 0L) return 0
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            ceil(ms / 1000.0).toInt().coerceAtLeast(0)
        } catch (_: Exception) {
            0
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun validateExportEligibility(
        project: VideoProjectEntity,
        scenes: List<SceneEntity>
    ): String? {
        if (scenes.isEmpty()) return "Add at least one scene before exporting MP4."
        val missingAiClips = scenes.count { scene ->
            scene.videoClipPath?.let { File(it).exists() && File(it).length() > 0L } != true
        }
        if (missingAiClips > 0 && !project.useMotionFallbackConsent) {
            return "Real AI video clips are missing for $missingAiClips scene(s). Generate free AI video clips when available, or enable explicit Image-Motion Fallback consent to render with images & motion."
        }
        return null
    }

    suspend fun exportProjectToMp4(
        context: Context,
        project: VideoProjectEntity,
        scenes: List<SceneEntity>,
        onProgress: (Mp4ExportProgress) -> Unit
    ): Result<Mp4ExportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val validationError = validateExportEligibility(project, scenes)
            if (validationError != null) {
                error(validationError)
            }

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

            val clipAudioData = ArrayList<ShortArray?>(scenes.size)
            val narrationAudioData = ArrayList<ShortArray?>(scenes.size)
            val dialogueAudioData = ArrayList<ShortArray?>(scenes.size)
            val sfxAudioData = ArrayList<ShortArray?>(scenes.size)

            scenes.forEachIndexed { idx, scene ->
                currentCoroutineContext().ensureActive()
                onProgress(
                    Mp4ExportProgress(
                        phase = "Loading scene multi-track audio",
                        currentScene = idx + 1,
                        totalScenes = scenes.size,
                        progress = 0.08f * ((idx + 1).toFloat() / scenes.size)
                    )
                )
                clipAudioData += scene.videoClipPath?.let { path ->
                    val f = File(path)
                    if (f.exists()) AudioPcmUtils.decodeFileToMonoPcm(f, AUDIO_SAMPLE_RATE) else null
                }
                narrationAudioData += scene.audioPath?.let { path ->
                    val f = File(path)
                    if (f.exists()) AudioPcmUtils.decodeFileToMonoPcm(f, AUDIO_SAMPLE_RATE) else null
                }
                dialogueAudioData += scene.dialogueAudioPath?.let { path ->
                    val f = File(path)
                    if (f.exists()) AudioPcmUtils.decodeFileToMonoPcm(f, AUDIO_SAMPLE_RATE) else null
                }
                sfxAudioData += scene.sfxAudioPath?.let { path ->
                    val f = File(path)
                    if (f.exists()) AudioPcmUtils.decodeFileToMonoPcm(f, AUDIO_SAMPLE_RATE) else null
                }
            }

            val musicPcm = project.backgroundMusicPath?.let { path ->
                val f = File(path)
                if (f.exists()) AudioPcmUtils.decodeFileToMonoPcm(f, AUDIO_SAMPLE_RATE) else null
            }
            val ambiencePcm = project.ambiencePath?.let { path ->
                val f = File(path)
                if (f.exists()) AudioPcmUtils.decodeFileToMonoPcm(f, AUDIO_SAMPLE_RATE) else null
            }

            val sceneDurationsSec = scenes.mapIndexed { idx, scene ->
                val narrSec = ceil((narrationAudioData[idx]?.size ?: 0).toDouble() / AUDIO_SAMPLE_RATE).toInt()
                val dialSec = ceil((dialogueAudioData[idx]?.size ?: 0).toDouble() / AUDIO_SAMPLE_RATE).toInt()
                val clipSec = scene.videoClipPath?.let { readClipDurationSeconds(File(it)) } ?: 0
                val minTarget = if (project.isInstantTenSecond) 5 else 3
                max(scene.durationSeconds.coerceAtLeast(minTarget), max(clipSec, max(narrSec, dialSec)))
            }
            val totalDurationSec = sceneDurationsSec.sum().coerceAtLeast(1)

            val aiClipCount = scenes.count { s ->
                s.videoClipPath?.let { File(it).exists() && File(it).length() > 0L } == true
            }

            // 1. Encode 720p H.264 video stitching AI MP4 clips & consented motion images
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
                            phase = if (aiClipCount > 0) "Stitching AI clips (720p)" else "Rendering 720p H.264 scenes",
                            currentScene = sceneIdx + 1,
                            totalScenes = scenes.size,
                            progress = 0.10f + (0.65f * frac)
                        )
                    )
                }
            )

            // 2. Encode mixed 5-track AAC audio (clip audio + dialogue + narration + sfx + ambience + music)
            val hasAnyAudio = clipAudioData.any { it != null && it.isNotEmpty() } ||
                narrationAudioData.any { it != null && it.isNotEmpty() } ||
                dialogueAudioData.any { it != null && it.isNotEmpty() } ||
                sfxAudioData.any { it != null && it.isNotEmpty() } ||
                (musicPcm != null && musicPcm.isNotEmpty()) ||
                (ambiencePcm != null && ambiencePcm.isNotEmpty())

            var audioEncoded = false
            var warning: String? = null

            if (hasAnyAudio) {
                val audioAttempt = runCatching {
                    onProgress(
                        Mp4ExportProgress(
                            phase = "Mixing multi-track audio (AAC)",
                            currentScene = scenes.size,
                            totalScenes = scenes.size,
                            progress = 0.80f
                        )
                    )
                    encodeMixedAudioTrack(
                        project = project,
                        clipAudioData = clipAudioData,
                        narrationAudioData = narrationAudioData,
                        dialogueAudioData = dialogueAudioData,
                        sfxAudioData = sfxAudioData,
                        sceneDurationsSec = sceneDurationsSec,
                        backgroundMusicPcm = musicPcm,
                        ambiencePcm = ambiencePcm,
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
                    progress = 0.92f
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
                usedAiVideoClips = aiClipCount,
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

        val egl = EglScenePipeline(inputSurface, width, height)
        val bufferInfo = MediaCodec.BufferInfo()
        val totalFrames = sceneDurationsSec.sum() * VIDEO_FPS
        val transitionFrames = (VIDEO_FPS * 0.45f).toInt().coerceAtLeast(1)
        var globalFrameIndex = 0L

        try {
            scenes.forEachIndexed { sceneIdx, scene ->
                currentCoroutineContext().ensureActive()
                val sceneFrames = sceneDurationsSec[sceneIdx] * VIDEO_FPS
                val clipFile = scene.videoClipPath?.let(::File)?.takeIf { it.exists() && it.length() > 0L }

                if (clipFile != null) {
                    val subtitleOverlay = if (project.subtitlesEnabled) {
                        buildSubtitleOverlayBitmap(scene, width, height)
                    } else null

                    val streamed = decodeVideoClipIntoEncoder(
                        clipFile = clipFile,
                        sceneFrames = sceneFrames,
                        egl = egl,
                        subtitleOverlay = subtitleOverlay,
                        startGlobalFrame = globalFrameIndex,
                        totalFrames = totalFrames,
                        onFrameWritten = {
                            val drained = drainEncoder(encoder, bufferInfo, muxer, trackIndex, muxerStarted, endOfStream = false)
                            trackIndex = drained.first
                            muxerStarted = drained.second
                            globalFrameIndex++
                            if (globalFrameIndex % 4L == 0L) {
                                onProgress(sceneIdx, globalFrameIndex.toFloat() / totalFrames.coerceAtLeast(1))
                            }
                        }
                    )
                    subtitleOverlay?.recycle()
                    if (!streamed) {
                        error("Unable to decode AI video clip for Scene ${sceneIdx + 1}.")
                    }
                } else {
                    val currentBmp = buildSceneBitmap(
                        scene = scene,
                        width = width,
                        height = height,
                        subtitlesEnabled = project.subtitlesEnabled
                    )
                    val nextBmp = if (sceneIdx < scenes.lastIndex &&
                        scenes[sceneIdx + 1].videoClipPath?.let { File(it).exists() } != true
                    ) {
                        buildSceneBitmap(
                            scene = scenes[sceneIdx + 1],
                            width = width,
                            height = height,
                            subtitlesEnabled = project.subtitlesEnabled
                        )
                    } else null

                    egl.uploadImageTextures(currentBmp, nextBmp)
                    currentBmp.recycle()
                    nextBmp?.recycle()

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

                        egl.drawImageFrame(zoom = zoom, panX = panX, blendToNext = blendNext)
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

    private suspend fun decodeVideoClipIntoEncoder(
        clipFile: File,
        sceneFrames: Int,
        egl: EglScenePipeline,
        subtitleOverlay: Bitmap?,
        startGlobalFrame: Long,
        totalFrames: Int,
        onFrameWritten: () -> Unit
    ): Boolean {
        val extractor = MediaExtractor()
        val handlerThread = HandlerThread("ClipSurfaceTextureThread").apply { start() }
        val handler = Handler(handlerThread.looper)

        var decoder: MediaCodec? = null
        var decoderSurface: Surface? = null
        var surfaceTexture: SurfaceTexture? = null

        return try {
            extractor.setDataSource(clipFile.absolutePath)
            var videoTrack = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/")) {
                    videoTrack = i
                    format = f
                    break
                }
            }
            if (videoTrack < 0 || format == null) return false

            extractor.selectTrack(videoTrack)
            val srcWidth = format.getInteger(MediaFormat.KEY_WIDTH).coerceAtLeast(1)
            val srcHeight = format.getInteger(MediaFormat.KEY_HEIGHT).coerceAtLeast(1)
            val rotationDeg = if (format.containsKey(MediaFormat.KEY_ROTATION)) {
                format.getInteger(MediaFormat.KEY_ROTATION)
            } else 0
            val effectiveSrcW = if (rotationDeg % 180 != 0) srcHeight else srcWidth
            val effectiveSrcH = if (rotationDeg % 180 != 0) srcWidth else srcHeight

            egl.uploadOverlayBitmap(subtitleOverlay)

            val oesTexId = egl.oesTextureId
            val frameSync = Object()
            var frameAvailable = false

            surfaceTexture = SurfaceTexture(oesTexId).apply {
                setOnFrameAvailableListener({
                    synchronized(frameSync) {
                        frameAvailable = true
                        frameSync.notifyAll()
                    }
                }, handler)
            }
            decoderSurface = Surface(surfaceTexture)

            val mime = format.getString(MediaFormat.KEY_MIME)!!
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(format, decoderSurface, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var writtenFrames = 0
            var decodedFramesCount = 0
            val texMatrix = FloatArray(16)
            Matrix.setIdentityM(texMatrix, 0)

            while (!outputDone && writtenFrames < sceneFrames) {
                currentCoroutineContext().ensureActive()

                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(info, 5_000L)
                when {
                    outIdx >= 0 -> {
                        val doRender = info.size > 0
                        synchronized(frameSync) {
                            if (doRender) frameAvailable = false
                        }
                        decoder.releaseOutputBuffer(outIdx, doRender)

                        if (doRender) {
                            synchronized(frameSync) {
                                val deadline = System.currentTimeMillis() + 500L
                                while (!frameAvailable && System.currentTimeMillis() < deadline) {
                                    frameSync.wait(50L)
                                }
                            }
                            surfaceTexture.updateTexImage()
                            surfaceTexture.getTransformMatrix(texMatrix)
                            decodedFramesCount++

                            val targetWrittenForPts = ((info.presentationTimeUs * VIDEO_FPS) / 1_000_000L)
                                .toInt()
                                .coerceIn(writtenFrames + 1, sceneFrames)

                            while (writtenFrames < targetWrittenForPts) {
                                egl.drawExternalOesFrame(
                                    texMatrix = texMatrix,
                                    srcWidth = effectiveSrcW,
                                    srcHeight = effectiveSrcH,
                                    hasOverlay = subtitleOverlay != null
                                )
                                val globalIdx = startGlobalFrame + writtenFrames
                                val ptsNs = (globalIdx * 1_000_000_000L) / VIDEO_FPS
                                egl.setPresentationTime(ptsNs)
                                egl.swapBuffers()
                                writtenFrames++
                                onFrameWritten()
                            }
                        }

                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            if (decodedFramesCount == 0) return false

            // Hold last frame smoothly if voice narration/dialogue runs longer than clip
            while (writtenFrames < sceneFrames) {
                currentCoroutineContext().ensureActive()
                egl.drawExternalOesFrame(
                    texMatrix = texMatrix,
                    srcWidth = effectiveSrcW,
                    srcHeight = effectiveSrcH,
                    hasOverlay = subtitleOverlay != null
                )
                val globalIdx = startGlobalFrame + writtenFrames
                val ptsNs = (globalIdx * 1_000_000_000L) / VIDEO_FPS
                egl.setPresentationTime(ptsNs)
                egl.swapBuffers()
                writtenFrames++
                onFrameWritten()
            }
            true
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { decoderSurface?.release() }
            runCatching { surfaceTexture?.release() }
            runCatching { extractor.release() }
            runCatching { handlerThread.quitSafely() }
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
        var eosRetries = 0

        while (true) {
            val outIndex = encoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                    eosRetries++
                    if (eosRetries >= 200) break
                }
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (muxerStarted) error("Encoder output format changed twice.")
                    trackIndex = muxer.addTrack(encoder.outputFormat)
                    muxer.start()
                    muxerStarted = true
                }
                outIndex >= 0 -> {
                    eosRetries = 0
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

    private fun buildSubtitleOverlayBitmap(scene: SceneEntity, width: Int, height: Int): Bitmap? {
        val subtitleText = listOf(scene.dialogueText, scene.narrationText)
            .filter { it.isNotBlank() }
            .joinToString(" • ")
            .trim()
            .take(150)
        if (subtitleText.isEmpty()) return null

        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        drawSubtitleBar(Canvas(bmp), subtitleText, width, height)
        return bmp
    }

    private fun drawSubtitleBar(canvas: Canvas, subtitleText: String, width: Int, height: Int) {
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
            val subtitleText = listOf(scene.dialogueText, scene.narrationText)
                .filter { it.isNotBlank() }
                .joinToString(" • ")
                .trim()
                .take(150)

            if (subtitleText.isNotEmpty()) {
                drawSubtitleBar(Canvas(output), subtitleText, width, height)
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

    private suspend fun encodeMixedAudioTrack(
        project: VideoProjectEntity,
        clipAudioData: List<ShortArray?>,
        narrationAudioData: List<ShortArray?>,
        dialogueAudioData: List<ShortArray?>,
        sfxAudioData: List<ShortArray?>,
        sceneDurationsSec: List<Int>,
        backgroundMusicPcm: ShortArray?,
        ambiencePcm: ShortArray?,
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

        val dialogueGain = if (project.dialogueMuted) 0f else project.dialogueVolume.coerceIn(0f, 1.5f)
        val narrationGain = if (project.narrationMuted) 0f else project.narrationVolume.coerceIn(0f, 1.5f)
        val musicGain = if (project.musicMuted) 0f else project.musicVolume.coerceIn(0f, 1.5f)
        val ambienceSfxGain = if (project.ambienceSfxMuted) 0f else project.ambienceSfxVolume.coerceIn(0f, 1.5f)

        try {
            val chunkSamples = 1024
            val chunkBytes = ByteArray(chunkSamples * 2)
            val hasMusic = backgroundMusicPcm != null && backgroundMusicPcm.isNotEmpty()
            val hasAmbience = ambiencePcm != null && ambiencePcm.isNotEmpty()

            sceneDurationsSec.forEachIndexed { idx, durationSec ->
                val targetSamples = durationSec * AUDIO_SAMPLE_RATE
                val clipPcm = clipAudioData[idx]
                val narrPcm = narrationAudioData[idx]
                val dialPcm = dialogueAudioData[idx]
                val sfxPcm = sfxAudioData[idx]
                val hasOverlayVoice = (narrPcm != null && narrPcm.isNotEmpty() && narrationGain > 0f) ||
                    (dialPcm != null && dialPcm.isNotEmpty() && dialogueGain > 0f)
                val clipGain = if (hasOverlayVoice) 0.55f else 1.0f

                var offset = 0
                while (offset < targetSamples) {
                    currentCoroutineContext().ensureActive()
                    val count = min(chunkSamples, targetSamples - offset)
                    val bb = ByteBuffer.wrap(chunkBytes, 0, count * 2).order(ByteOrder.LITTLE_ENDIAN)
                    for (i in 0 until count) {
                        val sIdx = offset + i
                        val clipSample = if (clipPcm != null && sIdx < clipPcm.size) clipPcm[sIdx] * clipGain else 0f
                        val narrSample = if (narrPcm != null && sIdx < narrPcm.size) narrPcm[sIdx] * narrationGain else 0f
                        val dialSample = if (dialPcm != null && sIdx < dialPcm.size) dialPcm[sIdx] * dialogueGain else 0f
                        val sfxSample = if (sfxPcm != null && sIdx < sfxPcm.size) sfxPcm[sIdx] * ambienceSfxGain else 0f
                        val musicSample = if (hasMusic && musicGain > 0f) {
                            val gIdx = ((totalSamplesQueued + i) % backgroundMusicPcm!!.size).toInt()
                            backgroundMusicPcm[gIdx] * musicGain
                        } else 0f
                        val ambSample = if (hasAmbience && ambienceSfxGain > 0f) {
                            val gIdx = ((totalSamplesQueued + i) % ambiencePcm!!.size).toInt()
                            ambiencePcm[gIdx] * ambienceSfxGain * 0.7f
                        } else 0f

                        val sumNorm = (clipSample + narrSample + dialSample + sfxSample + musicSample + ambSample) / 32768.0
                        val limited = (tanh(sumNorm) * 32767.0)
                            .toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            .toShort()
                        bb.putShort(limited)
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

            require(videoExtractor.trackCount > 0) { "Encoded video track missing." }
            require(audioExtractor.trackCount > 0) { "Encoded audio track missing." }
            videoExtractor.selectTrack(0)
            audioExtractor.selectTrack(0)

            val videoOutTrack = muxer.addTrack(videoExtractor.getTrackFormat(0))
            val audioOutTrack = muxer.addTrack(audioExtractor.getTrackFormat(0))
            muxer.start()
            muxerStarted = true

            val buf = ByteBuffer.allocate(2 * 1024 * 1024)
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

    private class EglScenePipeline(
        surface: Surface,
        private val width: Int,
        private val height: Int
    ) {
        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

        private var imageProgramId = 0
        private var imgPosHandle = 0
        private var imgTexCoordHandle = 0
        private var imgZoomHandle = 0
        private var imgPanXHandle = 0
        private var imgBlendHandle = 0
        private var imgTexCurrentUniform = 0
        private var imgTexNextUniform = 0

        private var oesProgramId = 0
        private var oesPosHandle = 0
        private var oesTexCoordHandle = 0
        private var oesMatrixHandle = 0
        private var oesCropScaleHandle = 0
        private var oesTexUniform = 0

        private var overlayProgramId = 0
        private var ovlPosHandle = 0
        private var ovlTexCoordHandle = 0
        private var ovlTexUniform = 0

        private var texCurrentId = 0
        private var texNextId = 0
        private var texOverlayId = 0
        val oesTextureId: Int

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

        private val oesVertexData: FloatBuffer = ByteBuffer
            .allocateDirect(4 * 4 * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(
                floatArrayOf(
                    -1f, -1f, 0f, 0f,
                    1f, -1f, 1f, 0f,
                    -1f, 1f, 0f, 1f,
                    1f, 1f, 1f, 1f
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
            val chose = EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0)
            require(chose && numConfigs[0] > 0 && configs[0] != null) {
                "No compatible EGL ES2 recordable config available."
            }

            val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
            require(eglContext != EGL14.EGL_NO_CONTEXT) { "Failed to create EGL context." }
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
            require(eglSurface != EGL14.EGL_NO_SURFACE) { "Failed to create EGL window surface." }
            EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)

            // 1. 2D Image Ken-Burns program
            val imgVs = """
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
            val imgFs = """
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
            imageProgramId = linkProgram(imgVs, imgFs)
            imgPosHandle = GLES20.glGetAttribLocation(imageProgramId, "aPosition")
            imgTexCoordHandle = GLES20.glGetAttribLocation(imageProgramId, "aTexCoord")
            imgZoomHandle = GLES20.glGetUniformLocation(imageProgramId, "uZoom")
            imgPanXHandle = GLES20.glGetUniformLocation(imageProgramId, "uPanX")
            imgBlendHandle = GLES20.glGetUniformLocation(imageProgramId, "uBlend")
            imgTexCurrentUniform = GLES20.glGetUniformLocation(imageProgramId, "uTexCurrent")
            imgTexNextUniform = GLES20.glGetUniformLocation(imageProgramId, "uTexNext")

            // 2. External OES Video Clip program
            val oesVs = """
                attribute vec2 aPosition;
                attribute vec2 aTexCoord;
                uniform mat4 uTexMatrix;
                uniform vec2 uCropScale;
                varying vec2 vTexCoord;
                void main() {
                    gl_Position = vec4(aPosition, 0.0, 1.0);
                    vec2 centered = (aTexCoord - 0.5) * uCropScale + 0.5;
                    vec4 mapped = uTexMatrix * vec4(centered, 0.0, 1.0);
                    vTexCoord = mapped.xy;
                }
            """.trimIndent()
            val oesFs = """
                #extension GL_OES_EGL_image_external : require
                precision mediump float;
                varying vec2 vTexCoord;
                uniform samplerExternalOES uTexOes;
                void main() {
                    gl_FragColor = texture2D(uTexOes, vTexCoord);
                }
            """.trimIndent()
            oesProgramId = linkProgram(oesVs, oesFs)
            oesPosHandle = GLES20.glGetAttribLocation(oesProgramId, "aPosition")
            oesTexCoordHandle = GLES20.glGetAttribLocation(oesProgramId, "aTexCoord")
            oesMatrixHandle = GLES20.glGetUniformLocation(oesProgramId, "uTexMatrix")
            oesCropScaleHandle = GLES20.glGetUniformLocation(oesProgramId, "uCropScale")
            oesTexUniform = GLES20.glGetUniformLocation(oesProgramId, "uTexOes")

            // 3. Subtitle RGBA Overlay program
            val ovlVs = """
                attribute vec2 aPosition;
                attribute vec2 aTexCoord;
                varying vec2 vTexCoord;
                void main() {
                    gl_Position = vec4(aPosition, 0.0, 1.0);
                    vTexCoord = aTexCoord;
                }
            """.trimIndent()
            val ovlFs = """
                precision mediump float;
                varying vec2 vTexCoord;
                uniform sampler2D uTexOverlay;
                void main() {
                    gl_FragColor = texture2D(uTexOverlay, vTexCoord);
                }
            """.trimIndent()
            overlayProgramId = linkProgram(ovlVs, ovlFs)
            ovlPosHandle = GLES20.glGetAttribLocation(overlayProgramId, "aPosition")
            ovlTexCoordHandle = GLES20.glGetAttribLocation(overlayProgramId, "aTexCoord")
            ovlTexUniform = GLES20.glGetUniformLocation(overlayProgramId, "uTexOverlay")

            val texIds = IntArray(4)
            GLES20.glGenTextures(4, texIds, 0)
            texCurrentId = texIds[0]
            texNextId = texIds[1]
            texOverlayId = texIds[2]
            oesTextureId = texIds[3]

            listOf(texCurrentId, texNextId, texOverlayId).forEach { id ->
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            }

            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        }

        fun uploadImageTextures(current: Bitmap, next: Bitmap?) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texCurrentId)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, current, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texNextId)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, next ?: current, 0)
        }

        fun uploadOverlayBitmap(overlay: Bitmap?) {
            if (overlay == null) return
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texOverlayId)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, overlay, 0)
        }

        fun drawImageFrame(zoom: Float, panX: Float, blendToNext: Float) {
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glViewport(0, 0, width, height)
            GLES20.glClearColor(0.035f, 0.043f, 0.102f, 1.0f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

            GLES20.glUseProgram(imageProgramId)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texCurrentId)
            GLES20.glUniform1i(imgTexCurrentUniform, 0)

            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texNextId)
            GLES20.glUniform1i(imgTexNextUniform, 1)

            GLES20.glUniform1f(imgZoomHandle, zoom)
            GLES20.glUniform1f(imgPanXHandle, panX)
            GLES20.glUniform1f(imgBlendHandle, blendToNext)

            vertexData.position(0)
            GLES20.glEnableVertexAttribArray(imgPosHandle)
            GLES20.glVertexAttribPointer(imgPosHandle, 2, GLES20.GL_FLOAT, false, 16, vertexData)

            vertexData.position(2)
            GLES20.glEnableVertexAttribArray(imgTexCoordHandle)
            GLES20.glVertexAttribPointer(imgTexCoordHandle, 2, GLES20.GL_FLOAT, false, 16, vertexData)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }

        fun drawExternalOesFrame(
            texMatrix: FloatArray,
            srcWidth: Int,
            srcHeight: Int,
            hasOverlay: Boolean
        ) {
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glViewport(0, 0, width, height)
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

            val srcAspect = srcWidth.toFloat() / srcHeight.toFloat()
            val dstAspect = width.toFloat() / height.toFloat()
            val scaleX = if (srcAspect > dstAspect) dstAspect / srcAspect else 1f
            val scaleY = if (srcAspect < dstAspect) srcAspect / dstAspect else 1f

            GLES20.glUseProgram(oesProgramId)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
            GLES20.glUniform1i(oesTexUniform, 0)
            GLES20.glUniformMatrix4fv(oesMatrixHandle, 1, false, texMatrix, 0)
            GLES20.glUniform2f(oesCropScaleHandle, scaleX, scaleY)

            oesVertexData.position(0)
            GLES20.glEnableVertexAttribArray(oesPosHandle)
            GLES20.glVertexAttribPointer(oesPosHandle, 2, GLES20.GL_FLOAT, false, 16, oesVertexData)

            oesVertexData.position(2)
            GLES20.glEnableVertexAttribArray(oesTexCoordHandle)
            GLES20.glVertexAttribPointer(oesTexCoordHandle, 2, GLES20.GL_FLOAT, false, 16, oesVertexData)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            if (hasOverlay) {
                GLES20.glEnable(GLES20.GL_BLEND)
                GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
                GLES20.glUseProgram(overlayProgramId)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texOverlayId)
                GLES20.glUniform1i(ovlTexUniform, 0)

                vertexData.position(0)
                GLES20.glEnableVertexAttribArray(ovlPosHandle)
                GLES20.glVertexAttribPointer(ovlPosHandle, 2, GLES20.GL_FLOAT, false, 16, vertexData)

                vertexData.position(2)
                GLES20.glEnableVertexAttribArray(ovlTexCoordHandle)
                GLES20.glVertexAttribPointer(ovlTexCoordHandle, 2, GLES20.GL_FLOAT, false, 16, vertexData)

                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GLES20.glDisable(GLES20.GL_BLEND)
            }
        }

        fun setPresentationTime(ptsNs: Long) {
            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ptsNs)
        }

        fun swapBuffers() {
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        }

        fun release() {
            GLES20.glDeleteTextures(4, intArrayOf(texCurrentId, texNextId, texOverlayId, oesTextureId), 0)
            if (imageProgramId != 0) GLES20.glDeleteProgram(imageProgramId)
            if (oesProgramId != 0) GLES20.glDeleteProgram(oesProgramId)
            if (overlayProgramId != 0) GLES20.glDeleteProgram(overlayProgramId)
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglReleaseThread()
                EGL14.eglTerminate(eglDisplay)
            }
        }

        private fun linkProgram(vsCode: String, fsCode: String): Int {
            val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsCode)
            val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsCode)
            val program = GLES20.glCreateProgram()
            GLES20.glAttachShader(program, vs)
            GLES20.glAttachShader(program, fs)
            GLES20.glLinkProgram(program)
            return program
        }

        private fun compileShader(type: Int, code: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, code)
            GLES20.glCompileShader(shader)
            val compiled = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
            if (compiled[0] == 0) {
                val log = GLES20.glGetShaderInfoLog(shader)
                GLES20.glDeleteShader(shader)
                error("OpenGL shader compile failed: $log")
            }
            return shader
        }
    }
}
