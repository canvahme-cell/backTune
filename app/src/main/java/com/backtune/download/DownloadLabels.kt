package com.backtune.download

import com.backtune.extraction.AudioStreamInfo
import com.backtune.extraction.VideoStreamInfo

/**
 * Single source of truth for quality labels shared between MediaDownloadManager
 * and DownloadQualitySheet so downloaded-format badges always match.
 */
object DownloadLabels {

    fun audioLabel(stream: AudioStreamInfo): String {
        val kbps = (stream.averageBitrate.takeIf { it > 0 } ?: stream.bitrate) / 1000
        return buildString {
            append(stream.formatName.ifBlank { "Audio" })
            if (kbps > 0) append(" • ${kbps}kbps")
        }
    }

    fun videoLabel(stream: VideoStreamInfo): String =
        "${stream.formatName.ifBlank { "MP4" }} • ${stream.resolution}"
}
