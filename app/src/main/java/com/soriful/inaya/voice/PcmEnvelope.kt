// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.voice

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import java.io.File
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Decodes an audio file (for example ElevenLabs MP3) to PCM and returns a
 * normalised loudness envelope, one value per [WINDOW_MS] milliseconds.
 * The avatar uses this for real audio-driven lip-sync.
 */
object PcmEnvelope {
    const val WINDOW_MS = 50

    fun compute(file: File, timeoutMs: Long = 20_000L): FloatArray? {
        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        try {
            extractor = MediaExtractor()
            extractor.setDataSource(file.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) return null
            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            val channels = (if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1).coerceAtLeast(1)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            val samplesPerWindow = (sampleRate * WINDOW_MS / 1000).coerceAtLeast(1) * channels
            val rmsList = ArrayList<Float>(256)
            var accSquares = 0.0
            var accCount = 0
            var inputDone = false
            var outputDone = false
            var pcmEncoding = 2 // AudioFormat.ENCODING_PCM_16BIT
            var outChannels = channels
            val deadline = SystemClock.elapsedRealtime() + timeoutMs
            val maxWindows = 120_000 / WINDOW_MS

            while (!outputDone && SystemClock.elapsedRealtime() < deadline) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)
                        if (buf == null) {
                            inputDone = true
                        } else {
                            val size = extractor.readSampleData(buf, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = codec.outputFormat
                    pcmEncoding = if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) of.getInteger(MediaFormat.KEY_PCM_ENCODING) else 2
                    outChannels = (if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) of.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else outChannels).coerceAtLeast(1)
                } else if (outIdx >= 0) {
                    if (info.size > 0) {
                        val out = codec.getOutputBuffer(outIdx)
                        if (out != null) {
                            out.position(info.offset)
                            out.limit(info.offset + info.size)
                            val windowSamples = samplesPerWindow.coerceAtLeast(outChannels)
                            if (pcmEncoding == 4) { // ENCODING_PCM_FLOAT
                                val fb = out.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                                while (fb.hasRemaining() && rmsList.size < maxWindows) {
                                    val v = fb.get()
                                    accSquares += v * v
                                    accCount++
                                    if (accCount >= windowSamples) {
                                        rmsList.add(sqrt(accSquares / accCount).toFloat())
                                        accSquares = 0.0
                                        accCount = 0
                                    }
                                }
                            } else {
                                val sb = out.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                while (sb.hasRemaining() && rmsList.size < maxWindows) {
                                    val v = sb.get() / 32768f
                                    accSquares += (v * v).toDouble()
                                    accCount++
                                    if (accCount >= windowSamples) {
                                        rmsList.add(sqrt(accSquares / accCount).toFloat())
                                        accSquares = 0.0
                                        accCount = 0
                                    }
                                }
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
            if (accCount > 0) rmsList.add(sqrt(accSquares / accCount).toFloat())
            if (rmsList.isEmpty()) return null

            // Normalise against the 95th percentile so quiet clips still move the lips well.
            val sorted = rmsList.sorted()
            val ref = sorted[((sorted.size - 1) * 0.95).toInt().coerceIn(0, sorted.size - 1)].coerceAtLeast(0.02f)
            return FloatArray(rmsList.size) { (rmsList[it] / ref).coerceIn(0f, 1f) }
        } catch (t: Throwable) {
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor?.release() }
        }
    }
}
