package com.example.webview

import com.example.stars.StarWinConfig

data class ReelWatchTickEvent(
  val seconds: Int,
  val reelId: String,
  val seq: Long,
  val eventId: String,
)

data class GramViewUiState(
  val isInitialLoading: Boolean = true,
  val loadProgress: Int = 0,
  val hasConnectionError: Boolean = false,
  val currentUrl: String = InstagramWebConfig.HOME_URL,
  val canGoBack: Boolean = false,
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
)
