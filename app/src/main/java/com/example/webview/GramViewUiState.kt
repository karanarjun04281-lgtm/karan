package com.example.webview

import com.example.downloads.DownloadRecord
import com.example.downloads.ResolvedMediaShare
import com.example.stars.StarWinConfig

data class ReelWatchTickEvent(
  val seconds: Int,
  val reelId: String,
  val seq: Long,
  val eventId: String,
)

data class PlatformLoadRequest(
  val platform: SocialPlatform,
  val url: String,
  val nonce: Long = System.currentTimeMillis(),
)

data class GramViewUiState(
  val isInitialLoading: Boolean = true,
  val loadProgress: Int = 0,
  val hasConnectionError: Boolean = false,
  val currentUrl: String = InstagramWebConfig.HOME_URL,
  val canGoBack: Boolean = false,
  val activePlatform: SocialPlatform = SocialPlatform.INSTAGRAM,
  val visitedPlatforms: Set<SocialPlatform> = setOf(SocialPlatform.INSTAGRAM),
  val errorPlatforms: Set<SocialPlatform> = emptySet(),
  val platformProgress: Map<SocialPlatform, Int> = emptyMap(),
  val isPlatformBarExpanded: Boolean = true,
  val showDownloadsScreen: Boolean = false,
  val downloads: List<DownloadRecord> = emptyList(),
  val batchQuantityText: String = "5",
  val batchTargetCount: Int = 0,
  val batchCapturedCount: Int = 0,
  val batchPlatform: SocialPlatform? = null,
  val batchStatusMessage: String = "",
  val batchLoginWallPlatform: SocialPlatform? = null,
  val batchCompletedHold: Boolean = false,
  val activeReelsPlayerList: List<DownloadRecord> = emptyList(),
  val activeReelsPlayerIndex: Int? = null,
  val pendingQualityMedia: ResolvedMediaShare? = null,
  val pendingLoadRequest: PlatformLoadRequest? = null,
  val isFullscreenVideo: Boolean = false,
  val isReelActivelyPlaying: Boolean = false,
  val isEmbeddedBarLive: Boolean = false,
  val starsCount: Int = 0,
  val showEarnedPulse: Boolean = false,
  val showArenaPortal: Boolean = false,
  val arenaPortalUrl: String = StarWinConfig.SITE_BASE_URL,
  val pendingBarTicks: List<ReelWatchTickEvent> = emptyList(),
  val pendingPortalTicks: List<ReelWatchTickEvent> = emptyList(),
  val barReloadTrigger: Int = 0,
) {
  val isBatchOverlayVisible: Boolean
    get() = batchTargetCount > 0 || batchLoginWallPlatform != null || batchCompletedHold
}
