package com.backtune.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/**
 * Merges a video-only MP4 file and an audio-only M4A/MP4 file into a single
 * playable MP4 using Android's built-in MediaMuxer.
 * Normalizes presentation timestamps per-stream so both tracks start at t=0,
 * and sizes sample buffers dynamically from KEY_MAX_INPUT_SIZE.
 */
object MediaMuxerHelper {

    private const val DEFAULT_BUFFER_BYTES = 2 * 1024 * 1024
    private const val MAX_FALLBACK_BUFFER_BYTES = 16 * 1024 * 1024

    fun muxMp4(videoFile: File, audioFile: File, outputFile: File) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null

        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)

            val videoTrackIdx = selectTrack(videoExtractor, "video/")
                ?: error("No video track found in ${videoFile.name}")
            val audioTrackIdx = selectTrack(audioExtractor, "audio/")
                ?: error("No audio track found in ${audioFile.name}")

            val videoFormat = videoExtractor.getTrackFormat(videoTrackIdx)
            val audioFormat = audioExtractor.getTrackFormat(audioTrackIdx)

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxVideoTrack = muxer.addTrack(videoFormat)
            val muxAudioTrack = muxer.addTrack(audioFormat)
            muxer.start()

            val initialSize = maxOf(
                DEFAULT_BUFFER_BYTES,
                maxInputSizeOf(videoFormat),
                maxInputSizeOf(audioFormat),
            )
            var buffer = ByteBuffer.allocate(initialSize)
            val info = MediaCodec.BufferInfo()

            buffer = copySamples(videoExtractor, muxer, muxVideoTrack, buffer, info)
            copySamples(audioExtractor, muxer, muxAudioTrack, buffer, info)
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
        }
    }

    private fun maxInputSizeOf(format: MediaFormat): Int =
        if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
            format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(DEFAULT_BUFFER_BYTES)
        } else {
            DEFAULT_BUFFER_BYTES
        }

    private fun selectTrack(extractor: MediaExtractor, mimePrefix: String): Int? {
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith(mimePrefix)) {
                extractor.selectTrack(i)
                return i
            }
        }
        return null
    }

    private fun copySamples(
        extractor: MediaExtractor,
        muxer: MediaMuxer,
        muxTrackIndex: Int,
        initialBuffer: ByteBuffer,
        info: MediaCodec.BufferInfo,
    ): ByteBuffer {
        var buffer = initialBuffer
        val firstSampleTime = extractor.sampleTime
        if (firstSampleTime < 0L) return buffer
        val basePtsUs = firstSampleTime.coerceAtLeast(0L)

        while (true) {
            var sampleSize = try {
                extractor.readSampleData(buffer, 0)
            } catch (e: IllegalArgumentException) {
                val nextCap = buffer.capacity() * 2
                if (nextCap > MAX_FALLBACK_BUFFER_BYTES) throw e
                buffer = ByteBuffer.allocate(nextCap)
                extractor.readSampleData(buffer, 0)
            }
            if (sampleSize < 0) break

            info.offset = 0
            info.size = sampleSize
            info.presentationTimeUs = (extractor.sampleTime - basePtsUs).coerceAtLeast(0L)
            info.flags = extractor.sampleFlags
            muxer.writeSampleData(muxTrackIndex, buffer, info)
            extractor.advance()
        }
        return buffer
    }
}
