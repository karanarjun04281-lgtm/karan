package com.example.webview

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.downloads.DownloadRecord
import com.example.downloads.DownloadRepository
import com.example.downloads.MediaCategory
import com.example.downloads.MediaLinkResolver
import com.example.downloads.QualityOption
import com.example.downloads.ResolvedMediaShare
import com.example.stars.StarWinConfig
import com.example.stars.StarWinRewardClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class GramViewViewModel(application: Application) : AndroidViewModel(application) {
  private val rewardClient = StarWinRewardClient(application.applicationContext)
  private val downloadRepo = DownloadRepository(application.applicationContext)

  private val _uiState =
    MutableStateFlow(
      GramViewUiState(
        starsCount = rewardClient.getSavedStars(),
        arenaPortalUrl = StarWinConfig.SITE_BASE_URL,
        downloads = downloadRepo.getAllRecordsWithLiveStatus(),
      )
    )
  val uiState: StateFlow<GramViewUiState> = _uiState.asStateFlow()

  private val _reelTickEvents = MutableSharedFlow<ReelWatchTickEvent>(extraBufferCapacity = 8)
  val reelTickEvents: SharedFlow<ReelWatchTickEvent> = _reelTickEvents.asSharedFlow()

  private var tickSeq = 0L
  private var pulseJob: Job? = null
  private var resolveJob: Job? = null

  fun onTogglePlatformBar() {
    _uiState.update { it.copy(isPlatformBarExpanded = !it.isPlatformBarExpanded) }
  }

  fun onOpenDownloads() {
    refreshDownloads()
    _uiState.update { it.copy(showDownloadsScreen = true) }
  }

  fun onCloseDownloads() {
    _uiState.update { it.copy(showDownloadsScreen = false) }
  }

  fun refreshDownloads() {
    viewModelScope.launch(Dispatchers.IO) {
      val list = downloadRepo.getAllRecordsWithLiveStatus()
      _uiState.update { it.copy(downloads = list) }
    }
  }

  fun onDownloadFromWebView(
    platform: SocialPlatform,
    url: String,
    userAgent: String?,
    contentDisposition: String?,
    mimeType: String?,
  ) {
    val category =
      when {
        mimeType?.startsWith("audio/") == true -> MediaCategory.AUDIO
        mimeType?.startsWith("image/") == true -> MediaCategory.IMAGE
        else -> MediaCategory.VIDEO
      }
    val format =
      when (category) {
        MediaCategory.AUDIO -> "MP3"
        MediaCategory.IMAGE -> "JPG"
        MediaCategory.VIDEO -> "MP4"
      }
    val title = "${platform.label} Media"
    downloadRepo.enqueueRealDownload(
      url = url,
      title = title,
      platformId = platform.id,
      qualityLabel = if (category == MediaCategory.VIDEO) "HD" else "HQ",
      format = format,
      category = category,
      mimeType = mimeType,
      userAgent = userAgent,
      contentDisposition = contentDisposition,
    )
    refreshDownloads()
  }

  fun onResolveMediaLink(
    rawUrl: String,
    activeWebViewVideoUrl: String? = null,
    activeWebViewTitle: String? = null,
  ) {
    val cleanUrl = MediaLinkResolver.extractFirstUrl(rawUrl) ?: rawUrl.trim()
    if (cleanUrl.isBlank()) return
    val detectedPlatform = MediaLinkResolver.detectPlatform(cleanUrl)
    _uiState.update {
      it.copy(
        pendingQualityMedia =
          ResolvedMediaShare(
            originalUrl = cleanUrl,
            title = activeWebViewTitle?.takeIf { t -> t.isNotBlank() } ?: "Loading video info…",
            platform = detectedPlatform,
            isLoading = true,
          )
      )
    }
    resolveJob?.cancel()
    resolveJob =
      viewModelScope.launch {
        val resolved =
          MediaLinkResolver.resolve(
            rawUrl = cleanUrl,
            activeWebViewVideoUrl = activeWebViewVideoUrl,
            activeWebViewTitle = activeWebViewTitle,
          )
        _uiState.update { it.copy(pendingQualityMedia = resolved) }
      }
  }

  fun onDismissQualitySheet() {
    resolveJob?.cancel()
    _uiState.update { it.copy(pendingQualityMedia = null) }
  }

  fun onConfirmQualityDownload(media: ResolvedMediaShare, option: QualityOption) {
    val directUrl = media.directMediaUrl ?: return
    val platformId = media.platform?.id ?: "link"
    downloadRepo.enqueueRealDownload(
      url = directUrl,
      title = media.title,
      platformId = platformId,
      qualityLabel = option.label,
      format = option.format,
      category = option.category,
      mimeType = media.directMimeType,
      userAgent = InstagramWebConfig.MOBILE_CHROME_USER_AGENT,
    )
    refreshDownloads()
    _uiState.update {
      it.copy(
        pendingQualityMedia = null,
        showDownloadsScreen = true,
      )
    }
  }

  fun onOpenSharedMediaInApp(media: ResolvedMediaShare) {
    val targetPlatform = media.platform ?: _uiState.value.activePlatform
    _uiState.update { state ->
      state.copy(
        pendingQualityMedia = null,
        showDownloadsScreen = false,
        activePlatform = targetPlatform,
        visitedPlatforms = state.visitedPlatforms + targetPlatform,
        hasConnectionError = targetPlatform in state.errorPlatforms,
        pendingLoadRequest = PlatformLoadRequest(targetPlatform, media.originalUrl),
      )
    }
  }

  fun onLoadRequestConsumed(nonce: Long) {
    _uiState.update { state ->
      if (state.pendingLoadRequest?.nonce == nonce) {
        state.copy(pendingLoadRequest = null)
      } else {
        state
      }
    }
  }

  fun onOpenDownloadRecord(record: DownloadRecord) {
    downloadRepo.openDownloadedFile(record)
  }

  fun onShareDownloadRecord(record: DownloadRecord) {
    downloadRepo.shareDownloadedFile(record)
  }

  fun onDeleteDownloadRecord(record: DownloadRecord) {
    downloadRepo.deleteRecord(record.systemId)
    refreshDownloads()
  }

  fun onSelectPlatform(platform: SocialPlatform) {
    _uiState.update { state ->
      if (state.activePlatform == platform) return@update state
      state.copy(
        activePlatform = platform,
        visitedPlatforms = state.visitedPlatforms + platform,
        hasConnectionError = platform in state.errorPlatforms,
        loadProgress = state.platformProgress[platform] ?: 0,
        isReelActivelyPlaying = false,
      )
    }
  }

  fun onProgressChanged(platform: SocialPlatform, progress: Int) {
    val clamped = progress.coerceIn(0, 100)
    _uiState.update { state ->
      val updatedProgress = state.platformProgress + (platform to clamped)
      val isActive = state.activePlatform == platform
      val shouldFinishSplash =
        (platform == SocialPlatform.INSTAGRAM && clamped >= 55) || !state.isInitialLoading
      state.copy(
        platformProgress = updatedProgress,
        loadProgress = if (isActive) clamped else state.loadProgress,
        isInitialLoading = !shouldFinishSplash,
      )
    }
  }

  fun onFirstContentVisible() {
    _uiState.update { it.copy(isInitialLoading = false) }
  }

  fun onPageStarted(platform: SocialPlatform, url: String?) {
    _uiState.update { state ->
      val nextErrors = state.errorPlatforms - platform
      state.copy(
        errorPlatforms = nextErrors,
        currentUrl =
          if (state.activePlatform == platform) url ?: state.currentUrl else state.currentUrl,
        hasConnectionError =
          if (state.activePlatform == platform) false else state.hasConnectionError,
      )
    }
  }

  fun onPageFinished(platform: SocialPlatform, url: String?, canGoBack: Boolean) {
    _uiState.update { state ->
      val isActive = state.activePlatform == platform
      state.copy(
        isInitialLoading = false,
        platformProgress = state.platformProgress + (platform to 100),
        loadProgress = if (isActive) 100 else state.loadProgress,
        currentUrl = if (isActive) url ?: state.currentUrl else state.currentUrl,
        canGoBack = if (isActive) canGoBack else state.canGoBack,
      )
    }
  }

  fun onNavigationStateChanged(platform: SocialPlatform, canGoBack: Boolean, url: String?) {
    _uiState.update { state ->
      if (state.activePlatform != platform) return@update state
      state.copy(
        canGoBack = canGoBack,
        currentUrl = url ?: state.currentUrl,
      )
    }
  }

  fun onMainFrameError(platform: SocialPlatform) {
    _uiState.update { state ->
      val nextErrors = state.errorPlatforms + platform
      val isActive = state.activePlatform == platform
      state.copy(
        isInitialLoading = false,
        errorPlatforms = nextErrors,
        platformProgress = state.platformProgress + (platform to 100),
        loadProgress = if (isActive) 100 else state.loadProgress,
        hasConnectionError = if (isActive) true else state.hasConnectionError,
      )
    }
  }

  fun onRetryRequested() {
    _uiState.update { state ->
      val active = state.activePlatform
      state.copy(
        errorPlatforms = state.errorPlatforms - active,
        platformProgress = state.platformProgress + (active to 10),
        hasConnectionError = false,
        loadProgress = 10,
      )
    }
  }

  fun onFullscreenChanged(isFullscreen: Boolean) {
    _uiState.update { it.copy(isFullscreenVideo = isFullscreen) }
  }

  fun onEmbeddedBarAvailabilityChanged(isLive: Boolean) {
    _uiState.update { it.copy(isEmbeddedBarLive = isLive) }
  }

  fun onOpenArenaPortal(url: String = StarWinConfig.SITE_BASE_URL) {
    _uiState.update {
      it.copy(
        showArenaPortal = true,
        arenaPortalUrl = url.ifBlank { StarWinConfig.SITE_BASE_URL },
      )
    }
  }

  fun onPendingBarTicksDispatched(eventIds: List<String>) {
    if (eventIds.isEmpty()) return
    val idSet = eventIds.toSet()
    _uiState.update { state ->
      state.copy(pendingBarTicks = state.pendingBarTicks.filterNot { it.eventId in idSet })
    }
  }

  fun onBarTickOutcome(eventId: String, syncedByBar: Boolean) {
    _uiState.update { state ->
      state.copy(
        pendingBarTicks = state.pendingBarTicks.filterNot { it.eventId == eventId },
        pendingPortalTicks =
          if (syncedByBar) {
            state.pendingPortalTicks.filterNot { it.eventId == eventId }
          } else {
            state.pendingPortalTicks
          },
      )
    }
  }

  fun onPendingTicksDispatched() {
    _uiState.update { it.copy(pendingPortalTicks = emptyList()) }
  }

  fun onCloseArenaPortal() {
    _uiState.update {
      it.copy(
        showArenaPortal = false,
        barReloadTrigger = it.barReloadTrigger + 1,
      )
    }
  }

  fun onReelStateChanged(platform: SocialPlatform, isPlaying: Boolean) {
    if (_uiState.value.activePlatform != platform) return
    _uiState.update { it.copy(isReelActivelyPlaying = isPlaying) }
  }

  fun onReelWatchTick(platform: SocialPlatform, seconds: Int, reelId: String) {
    if (_uiState.value.activePlatform != platform) return
    tickSeq += 1
    val eventId = "ev_${tickSeq}_${System.currentTimeMillis()}"
    val event =
      ReelWatchTickEvent(
        seconds = seconds,
        reelId = reelId,
        seq = tickSeq,
        eventId = eventId,
      )

    if (_uiState.value.isEmbeddedBarLive) {
      viewModelScope.launch { _reelTickEvents.emit(event) }
    }

    viewModelScope.launch {
      val outcome = rewardClient.recordReelWatch(seconds, reelId)
      _uiState.update { state ->
        val nextBarTicks =
          if (state.isEmbeddedBarLive) {
            state.pendingBarTicks
          } else {
            (state.pendingBarTicks + event).takeLast(100)
          }
        val nextPortalTicks =
          if (outcome.syncedToServer) {
            state.pendingPortalTicks
          } else {
            (state.pendingPortalTicks + event).takeLast(100)
          }
        state.copy(
          starsCount = outcome.totalStars,
          pendingBarTicks = nextBarTicks,
          pendingPortalTicks = nextPortalTicks,
          showEarnedPulse = true,
        )
      }
      pulseJob?.cancel()
      pulseJob =
        viewModelScope.launch {
          delay(1400L)
          _uiState.update { it.copy(showEarnedPulse = false) }
        }
    }
  }
}
