package com.example.downloads

import com.example.webview.SocialPlatform

enum class MediaCategory {
  VIDEO,
  AUDIO,
  IMAGE,
}

data class QualityOption(
  val id: String,
  val label: String,
  val format: String,
  val category: MediaCategory,
  val hintSize: String,
) {
  companion object {
    val AUDIO_OPTIONS =
      listOf(
        QualityOption("audio_128_m4a", "128K", "M4A", MediaCategory.AUDIO, "Audio"),
        QualityOption("audio_128_mp3", "128K", "MP3", MediaCategory.AUDIO, "Audio"),
        QualityOption("audio_48_mp3", "48K", "MP3", MediaCategory.AUDIO, "Compact"),
        QualityOption("audio_256_mp3", "256K", "MP3", MediaCategory.AUDIO, "HQ Audio"),
      )

    val VIDEO_OPTIONS =
      listOf(
        QualityOption("video_144", "144P", "MP4", MediaCategory.VIDEO, "Low"),
        QualityOption("video_240", "240P", "MP4", MediaCategory.VIDEO, "Data Saver"),
        QualityOption("video_360", "360P", "MP4", MediaCategory.VIDEO, "Standard"),
        QualityOption("video_480", "480P", "MP4", MediaCategory.VIDEO, "Clear"),
        QualityOption("video_720", "720P HD", "MP4", MediaCategory.VIDEO, "HD"),
        QualityOption("video_1080", "1080P HD", "MP4", MediaCategory.VIDEO, "Full HD"),
      )
  }
}

enum class DownloadStatus {
  PENDING,
  RUNNING,
  PAUSED,
  COMPLETED,
  FAILED,
  SAVED_LINK,
}

data class CapturedReelItem(
  val platformId: String,
  val pageUrl: String,
  val videoUrl: String?,
  val title: String,
  val thumbnailUrl: String?,
)

data class DownloadRecord(
  val systemId: Long,
  val title: String,
  val fileName: String,
  val sourceUrl: String,
  val platformId: String,
  val qualityLabel: String,
  val format: String,
  val category: MediaCategory,
  val createdAtMs: Long,
  val status: DownloadStatus = DownloadStatus.PENDING,
  val bytesDownloaded: Long = 0L,
  val bytesTotal: Long = -1L,
  val localUri: String? = null,
  val isReel: Boolean = false,
  val thumbnailUrl: String? = null,
)

data class ResolvedMediaShare(
  val originalUrl: String,
  val title: String,
  val platform: SocialPlatform?,
  val thumbnailUrl: String? = null,
  val directMediaUrl: String? = null,
  val directMimeType: String? = null,
  val isDirectDownloadable: Boolean = false,
  val statusMessage: String? = null,
  val isLoading: Boolean = false,
)
