package com.example.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

object AudioPcmUtils {

    fun parseMimeRate(mimeType: String, defaultRate: Int = 24_000): Int {
        val match = Regex("rate=(\\d+)").find(mimeType)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(8_000, 48_000) ?: defaultRate
    }

    fun bytesToShortArrayLe(bytes: ByteArray): ShortArray {
        val count = bytes.size / 2
        val out = ShortArray(count)
        ByteBuffer.wrap(bytes, 0, count * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out)
        return out
    }

    fun writeMonoWav(samples: ShortArray, sampleRate: Int, outputFile: File) {
        val dataSize = samples.size * 2
        val totalSize = 36 + dataSize
        outputFile.parentFile?.mkdirs()

        FileOutputStream(outputFile).use { out ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray(Charsets.US_ASCII))
            header.putInt(totalSize)
            header.put("WAVE".toByteArray(Charsets.US_ASCII))
            header.put("fmt ".toByteArray(Charsets.US_ASCII))
            header.putInt(16) // PCM fmt chunk size
            header.putShort(1) // PCM format
            header.putShort(1) // mono
            header.putInt(sampleRate)
            header.putInt(sampleRate * 2)
            header.putShort(2) // block align
            header.putShort(16) // bits per sample
            header.put("data".toByteArray(Charsets.US_ASCII))
            header.putInt(dataSize)
            out.write(header.array())

            val dataBuf = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
            for (s in samples) {
                dataBuf.putShort(s)
            }
            out.write(dataBuf.array())
        }
    }

    fun resampleLinear(input: ShortArray, fromRate: Int, toRate: Int): ShortArray {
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

    fun decodeAudioBytesToMonoPcm(bytes: ByteArray, mimeType: String, targetRate: Int): ShortArray {
        val lower = mimeType.lowercase()
        if (lower.contains("audio/l16") || lower.contains("audio/pcm")) {
            val rate = parseMimeRate(lower, 24_000)
            val pcm = bytesToShortArrayLe(bytes)
            return resampleLinear(pcm, rate, targetRate)
        }
        if (lower.contains("wav") || (bytes.size >= 12 && String(bytes, 0, 4) == "RIFF")) {
            val wav = readWavBytesAsMono(bytes, targetRate)
            if (wav != null) return wav
        }
        val tmp = File.createTempFile("gemini_tts_", ".audio")
        return try {
            tmp.writeBytes(bytes)
            decodeFileToMonoPcm(tmp, targetRate) ?: ShortArray(0)
        } finally {
            tmp.delete()
        }
    }

    fun readWavFileAsMono(file: File, targetRate: Int): ShortArray? {
        if (!file.exists() || file.length() < 44L) return null
        return readWavBytesAsMono(file.readBytes(), targetRate)
    }

    fun readWavBytesAsMono(bytes: ByteArray, targetRate: Int): ShortArray? {
        if (bytes.size < 44) return null
        if (String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        var channels = 1
        var sampleRate = targetRate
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
        return resampleLinear(mono, sampleRate, targetRate)
    }

    fun decodeFileToMonoPcm(file: File, targetRate: Int): ShortArray? {
        if (!file.exists() || file.length() < 32L) return null
        if (file.name.endsWith(".wav", ignoreCase = true)) {
            readWavFileAsMono(file, targetRate)?.let { return it }
        }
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
            var idleCycles = 0
            var decodedSampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                44_100
            }
            var decodedChannels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else {
                1
            }

            while (!outputDone && idleCycles < 400) {
                var progressed = false
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        progressed = true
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
                        progressed = true
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            decodedSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            decodedChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        progressed = true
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
                idleCycles = if (progressed) 0 else idleCycles + 1
            }
            codec.stop()
            codec.release()

            val rawBytes = pcmOut.toByteArray()
            val shortBuf = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val channels = decodedChannels.coerceAtLeast(1)
            val frameCount = shortBuf.remaining() / channels
            val mono = ShortArray(frameCount)
            for (i in 0 until frameCount) {
                var sum = 0
                for (c in 0 until channels) {
                    sum += shortBuf.get().toInt()
                }
                mono[i] = (sum / channels).toShort()
            }
            resampleLinear(mono, decodedSampleRate.coerceAtLeast(8_000), targetRate)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }

    fun copyUriToFile(context: Context, uri: Uri, destFile: File): Result<File> = runCatching {
        destFile.parentFile?.mkdirs()
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output)
            }
        } ?: error("Cannot read selected audio file.")
        if (!destFile.exists() || destFile.length() == 0L) {
            error("Selected audio file is empty.")
        }
        destFile
    }

    fun splitNarrationIntoChunks(text: String, maxChunkChars: Int = 450): List<String> {
        val cleaned = text.trim()
        if (cleaned.length <= maxChunkChars) return listOf(cleaned)

        val sentences = cleaned.split(Regex("(?<=[.!?।۔\\n])\\s+"))
        val chunks = mutableListOf<String>()
        val current = StringBuilder()

        for (sentence in sentences) {
            if (sentence.isBlank()) continue
            if (current.isNotEmpty() && current.length + sentence.length + 1 > maxChunkChars) {
                chunks.add(current.toString().trim())
                current.clear()
            }
            if (sentence.length > maxChunkChars) {
                // Split extra-long single sentences by words
                val words = sentence.split(Regex("\\s+"))
                for (w in words) {
                    if (current.isNotEmpty() && current.length + w.length + 1 > maxChunkChars) {
                        chunks.add(current.toString().trim())
                        current.clear()
                    }
                    if (current.isNotEmpty()) current.append(' ')
                    current.append(w)
                }
            } else {
                if (current.isNotEmpty()) current.append(' ')
                current.append(sentence)
            }
        }
        if (current.isNotEmpty()) chunks.add(current.toString().trim())
        return chunks.ifEmpty { listOf(cleaned) }
    }
}
