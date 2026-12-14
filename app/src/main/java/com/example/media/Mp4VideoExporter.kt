package com.example.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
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
import com.example.domain.model.VideoCategory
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

    private const val VIDEO_FPS = 12
    private const val VIDEO_BITRATE = 1_800_000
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
            val category = VideoCategory.fromName(project.category)
            val width = aspect.videoWidth
            val height = aspect.videoHeight

            val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
            val tempVideoFile = File(exportDir, "${project.id}_video_tmp.mp4")
            val tempAudioFile = File(exportDir, "${project.id}_audio_tmp.m4a")
            val finalFile = File(exportDir, "waleed_${project.id}.mp4")

            tempVideoFile.delete()
            tempAudioFile.delete()
            finalFile.delete()

            // Measure each scene's effective duration (respecting audio length if longer than scene duration)
            val sceneAudioData = scenes.mapIndexed { idx, scene ->
                currentCoroutineContext().ensureActive()
                onProgress(
                    Mp4ExportProgress(
                        phase = "Preparing audio tracks",
                        currentScene = idx + 1,
                        totalScenes = scenes.size,
                        progress = 0.08f * ((idx + 1).toFloat() / scenes.size)
                    )
                )
                loadNormalizedPcmForScene(scene)
            }

            val sceneDurationsSec = scenes.mapIndexed { idx, scene ->
                val pcmSamples = sceneAudioData[idx]?.size ?: 0
                val audioSec = ceil(pcmSamples.toDouble() / AUDIO_SAMPLE_RATE.toDouble()).toInt()
                max(scene.durationSeconds.coerceAtLeast(3), audioSec)
            }
            val totalDurationSec = sceneDurationsSec.sum().coerceAtLeast(1)

            // 1. Encode H.264 video frames using MediaCodec + EGL14 Surface
            encodeVideoTrack(
                context = context,
                project = project,
                scenes = scenes,
                sceneDurationsSec = sceneDurationsSec,
                category = category,
                aspect = aspect,
                width = width,
                height = height,
                outputFile = tempVideoFile,
                onProgress = { sceneIdx, frac ->
                    onProgress(
                        Mp4ExportProgress(
                            phase = "Encoding video scenes (H.264)",
                            currentScene = sceneIdx + 1,
                            totalScenes = scenes.size,
                            progress = 0.1f + (0.65f * frac)
                        )
                    )
                }
            )

            // 2. Encode AAC audio track if any scene has audio
            val hasAnyAudio = sceneAudioData.any { it != null && it.isNotEmpty() }
            var audioEncoded = false
            var warning: String? = null

            if (hasAnyAudio) {
                val audioAttempt = runCatching {
                    onProgress(
                        Mp4ExportProgress(
                            phase = "Encoding narration audio (AAC)",
                            currentScene = scenes.size,
                            totalScenes = scenes.size,
                            progress = 0.78f
                        )
                    )
                    encodeAudioTrack(
                        sceneAudioData = sceneAudioData,
                        sceneDurationsSec = sceneDurationsSec,
                        outputFile = tempAudioFile
                    )
                }
                if (audioAttempt.isSuccess && tempAudioFile.exists() && tempAudioFile.length() > 0L) {
                    audioEncoded = true
                } else {
                    warning = "Audio track could not be encoded (${audioAttempt.exceptionOrNull()?.localizedMessage ?: "unknown error"}); exported video-only MP4."
                }
            }

            // 3. Mux video + audio into final MP4
            onProgress(
                Mp4ExportProgress(
                    phase = "Muxing final MP4 container",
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
                    phase = "Export complete",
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
        context: Context,
        project: VideoProjectEntity,
        scenes: List<SceneEntity>,
        sceneDurationsSec: List<Int>,
        category: VideoCategory,
        aspect: AspectRatioOption,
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

        val egl = EglQuadRenderer(inputSurface, width, height)
        val bufferInfo = MediaCodec.BufferInfo()
        val totalFrames = sceneDurationsSec.sum() * VIDEO_FPS
        var globalFrameIndex = 0L

        try {
            scenes.forEachIndexed { sceneIdx, scene ->
                currentCoroutineContext().ensureActive()
                val frameBitmap = buildSceneCompositeBitmap(
                    context = context,
                    scene = scene,
                    totalScenes = scenes.size,
                    category = category,
                    aspect = aspect,
                    characterBible = project.characterBible,
                    visualStyle = project.visualStyle
                )
                egl.uploadBitmapTexture(frameBitmap)
                frameBitmap.recycle()

                val sceneFrames = sceneDurationsSec[sceneIdx] * VIDEO_FPS
                for (f in 0 until sceneFrames) {
                    currentCoroutineContext().ensureActive()
                    val sceneProgress = if (sceneFrames > 1) f.toFloat() / (sceneFrames - 1) else 0f
                    val zoom = 1.0f + (0.06f * sceneProgress)
                    egl.drawTexturedFrame(zoom)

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
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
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
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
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
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
        return trackIndex to muxerStarted
    }

    private fun buildSceneCompositeBitmap(
        context: Context,
        scene: SceneEntity,
        totalScenes: Int,
        category: VideoCategory,
        aspect: AspectRatioOption,
        characterBible: String,
        visualStyle: String
    ): Bitmap {
        val targetW = aspect.videoWidth
        val targetH = aspect.videoHeight

        val baseBitmap = scene.imagePath?.let { path ->
            val file = File(path)
            if (file.exists()) {
                BitmapFactory.decodeFile(path)?.let { decoded ->
                    val cropped = StoryboardCardRenderer.centerCropToSize(decoded, targetW, targetH)
                    if (cropped != decoded) decoded.recycle()
                    cropped
                }
            } else null
        } ?: run {
            val tmpFile = File(context.cacheDir, "render_card_${scene.id}.png")
            StoryboardCardRenderer.renderSceneCard(
                outputFile = tmpFile,
                sceneNumber = scene.sceneIndex + 1,
                title = scene.title,
                narrationExcerpt = scene.narrationText,
                characterNotes = characterBible.ifBlank { scene.characterNotes },
                visualStyle = visualStyle.ifBlank { category.defaultVisualTone },
                category = category,
                aspectRatio = aspect,
                isSampleWatermark = scene.isSampleNotice
            )
            BitmapFactory.decodeFile(tmpFile.absolutePath)
                ?: Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        }

        // Composite subtle bottom subtitle bar if narration is present
        val output = baseBitmap.copy(Bitmap.Config.ARGB_8888, true)
        baseBitmap.recycle()

        val canvas = Canvas(output)
        val caption = scene.narrationText.trim().take(140)
        if (caption.isNotEmpty() && scene.imagePath != null) {
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#CC090B1A")
            }
            val captionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = (targetW * 0.032f).coerceIn(20f, 30f)
            }
            val layoutWidth = (targetW - 80).coerceAtLeast(200)
            val textLayout = StaticLayout.Builder
                .obtain(caption, 0, caption.length, captionPaint, layoutWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(3)
                .build()

            val barTop = targetH - textLayout.height - 64f
            val rect = RectF(24f, barTop, targetW - 24f, targetH - 20f)
            canvas.drawRoundRect(rect, 22f, 22f, barPaint)

            canvas.save()
            canvas.translate(40f, barTop + 18f)
            textLayout.draw(canvas)
            canvas.restore()
        }

        // Small scene indicator badge at top-right
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B31A1E3F")
        }
        val pillText = "Scene ${scene.sceneIndex + 1}/$totalScenes"
        val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E0E7FF")
            textSize = 22f
        }
        val pillWidth = pillTextPaint.measureText(pillText) + 32f
        val pillRect = RectF(targetW - pillWidth - 24f, 24f, targetW - 24f, 64f)
        canvas.drawRoundRect(pillRect, 18f, 18f, pillPaint)
        canvas.drawText(pillText, pillRect.left + 16f, pillRect.centerY() + 8f, pillTextPaint)

        return output
    }

    private fun loadNormalizedPcmForScene(scene: SceneEntity): ShortArray? {
        val path = scene.audioPath ?: return null
        val file = File(path)
        if (!file.exists() || file.length() < 44L) return null

        return if (path.endsWith(".wav", ignoreCase = true)) {
            readWavAsMono44100(file)
        } else {
            decodeAudioFileAsMono44100(file)
        }
    }

    private fun readWavAsMono44100(file: File): ShortArray? {
        val bytes = file.readBytes()
        if (bytes.size < 44) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") {
            return decodeAudioFileAsMono44100(file)
        }

        var channels = 1
        var sampleRate = AUDIO_SAMPLE_RATE
        var bitsPerSample = 16
        var dataOffset = -1
        var dataSize = 0
        var pos = 12

        while (pos + 8 <= bytes.size) {
            val chunkId = String(bytes, pos, 4)
            val chunkSize = buf.getInt(pos + 4)
            if (chunkId == "fmt " && pos + 24 <= bytes.size) {
                channels = buf.getShort(pos + 10).toInt().coerceAtLeast(1)
                sampleRate = buf.getInt(pos + 12).coerceAtLeast(8000)
                bitsPerSample = buf.getShort(pos + 22).toInt().coerceAtLeast(8)
            } else if (chunkId == "data") {
                dataOffset = pos + 8
                dataSize = min(chunkSize, bytes.size - dataOffset)
                break
            }
            pos += 8 + chunkSize + (chunkSize and 1)
        }

        if (dataOffset < 0 || dataSize <= 0 || bitsPerSample != 16) return null
        val totalFrames = dataSize / (2 * channels)
        val mono = ShortArray(totalFrames)
        for (i in 0 until totalFrames) {
            var sum = 0
            for (c in 0 until channels) {
                val sampleIdx = dataOffset + ((i * channels + c) * 2)
                sum += buf.getShort(sampleIdx).toInt()
            }
            mono[i] = (sum / channels).toShort()
        }
        return resampleLinear(mono, sampleRate, AUDIO_SAMPLE_RATE)
    }

    private fun decodeAudioFileAsMono44100(file: File): ShortArray? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            var audioTrack = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    format = f
                    break
                }
            }
            if (audioTrack < 0 || format == null) return null

            extractor.selectTrack(audioTrack)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val pcmOut = ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var decodedSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var decodedChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 5_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            decodedSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            decodedChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            val chunk = ByteArray(info.size)
                            outBuf.position(info.offset)
                            outBuf.get(chunk)
                            pcmOut.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
            codec.stop()
            codec.release()

            val rawBytes = pcmOut.toByteArray()
            val shortBuf = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val frameCount = shortBuf.remaining() / decodedChannels.coerceAtLeast(1)
            val mono = ShortArray(frameCount)
            for (i in 0 until frameCount) {
                var sum = 0
                for (c in 0 until decodedChannels) {
                    sum += shortBuf.get().toInt()
                }
                mono[i] = (sum / decodedChannels).toShort()
            }
            resampleLinear(mono, decodedSampleRate, AUDIO_SAMPLE_RATE)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun resampleLinear(input: ShortArray, fromRate: Int, toRate: Int): ShortArray {
        if (fromRate == toRate || input.isEmpty()) return input
        val ratio = fromRate.toDouble() / toRate.toDouble()
        val outLen = (input.size / ratio).toInt().coerceAtLeast(1)
        val out = ShortArray(outLen)
        for (i in 0 until outLen) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, input.lastIndex)
            val idx1 = (idx0 + 1).coerceIn(0, input.lastIndex)
            val frac = srcPos - idx0
            val sample = input[idx0] * (1.0 - frac) + input[idx1] * frac
            out[i] = sample.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun encodeAudioTrack(
        sceneAudioData: List<ShortArray?>,
        sceneDurationsSec: List<Int>,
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

            sceneDurationsSec.forEachIndexed { idx, durationSec ->
                val targetSamples = durationSec * AUDIO_SAMPLE_RATE
                val source = sceneAudioData[idx]
                var offset = 0
                while (offset < targetSamples) {
                    val count = min(chunkSamples, targetSamples - offset)
                    val bb = ByteBuffer.wrap(chunkBytes, 0, count * 2).order(ByteOrder.LITTLE_ENDIAN)
                    for (i in 0 until count) {
                        val sIdx = offset + i
                        val sample: Short = if (source != null && sIdx < source.size) source[sIdx] else 0
                        bb.putShort(sample)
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

            // Queue EOS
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

            // Copy video samples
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

            // Copy audio samples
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

    private class EglQuadRenderer(
        surface: android.view.Surface,
        private val width: Int,
        private val height: Int
    ) {
        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        private var programId = 0
        private var textureId = 0
        private var posHandle = 0
        private var texCoordHandle = 0
        private var zoomHandle = 0
        private var textureUniformHandle = 0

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
                0x3142, 1, // EGL_RECORDABLE_ANDROID
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0)

            val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], surface, surfaceAttribs, 0)
            EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)

            val vsCode = """
                attribute vec2 aPosition;
                attribute vec2 aTexCoord;
                uniform float uZoom;
                varying vec2 vTexCoord;
                void main() {
                    gl_Position = vec4(aPosition, 0.0, 1.0);
                    vTexCoord = (aTexCoord - 0.5) / uZoom + 0.5;
                }
            """.trimIndent()
            val fsCode = """
                precision mediump float;
                varying vec2 vTexCoord;
                uniform sampler2D uTexture;
                void main() {
                    gl_FragColor = texture2D(uTexture, vTexCoord);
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
            textureUniformHandle = GLES20.glGetUniformLocation(programId, "uTexture")

            val texIds = IntArray(1)
            GLES20.glGenTextures(1, texIds, 0)
            textureId = texIds[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        }

        fun uploadBitmapTexture(bitmap: Bitmap) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        }

        fun drawTexturedFrame(zoom: Float) {
            GLES20.glViewport(0, 0, width, height)
            GLES20.glClearColor(0.035f, 0.043f, 0.102f, 1.0f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

            GLES20.glUseProgram(programId)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
            GLES20.glUniform1i(textureUniformHandle, 0)
            GLES20.glUniform1f(zoomHandle, zoom)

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
            if (textureId != 0) GLES20.glDeleteTextures(1, intArrayOf(textureId), 0)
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
