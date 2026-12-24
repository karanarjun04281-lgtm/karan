package com.example.webview

import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.downloads.CapturedReelItem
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
  private val appContext = application.applicationContext
  private val rewardClient = StarWinRewardClient(appContext)
  private val downloadRepo = DownloadRepository(appContext)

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

  private val _captureVisibleReelsTrigger =
    MutableSharedFlow<SocialPlatform>(extraBufferCapacity = 4)
  val captureVisibleReelsTrigger: SharedFlow<SocialPlatform> =
    _captureVisibleReelsTrigger.asSharedFlow()

  private var tickSeq = 0L
  private var lastBatchEndedAtMs = 0L
  private var pulseJob: Job? = null
  private var resolveJob: Job? = null

  fun onTogglePlatformBar() {
    _uiState.update { it.copy(isPlatformBarExpanded = !it.isPlatformBarExpanded) }
  }

  fun onBatchQuantityChanged(digits: String) {
    _uiState.update { it.copy(batchQuantityText = digits) }
  }

  fun onStartOrCancelBatchDownload() {
    val state = _uiState.value
    if (state.batchTargetCount > 0 || state.batchLoginWallPlatform != null || state.batchCompletedHold) {
      lastBatchEndedAtMs = System.currentTimeMillis()
      _uiState.update {
        it.copy(
          batchTargetCount = 0,
          batchCapturedCount = 0,
          batchPlatform = null,
          batchStatusMessage = "",
          batchLoginWallPlatform = null,
          batchCompletedHold = false,
        )
      }
      if (state.batchTargetCount > 0) {
        Toast.makeText(appContext, "Download cancelled", Toast.LENGTH_SHORT).show()
      }
      return
    }
    val parsed = state.batchQuantityText.toIntOrNull() ?: 5
    val target = parsed.coerceIn(1, 50)
    val platform = state.activePlatform
    _uiState.update {
      it.copy(
        batchQuantityText = target.toString(),
        batchTargetCount = target,
        batchCapturedCount = 0,
        batchPlatform = platform,
        batchStatusMessage = "Opening ${platform.label} Reels feed…",
        batchLoginWallPlatform = null,
        batchCompletedHold = false,
      )
    }
  }

  fun onBatchStatusUpdate(message: String) {
    _uiState.update { state ->
      if (state.batchTargetCount > 0) state.copy(batchStatusMessage = message) else state
    }
  }

  fun onBatchReelsCaptured(
    platform: SocialPlatform,
    items: List<CapturedReelItem>,
    isFinalAttempt: Boolean = false,
    isLoginWall: Boolean = false,
  ): Int {
    val state = _uiState.value
    if (state.batchTargetCount <= 0 || state.batchPlatform != platform) return 0

    val targetTotal = state.batchTargetCount
    var remaining = (targetTotal - state.batchCapturedCount).coerceAtLeast(0)
    var newlyCaptured = 0

    for (item in items) {
      if (remaining <= 0) break
      val directVideo =
        item.videoUrl?.takeIf {
          (it.startsWith("http://") || it.startsWith("https://")) && !it.contains("googlevideo.com")
        }
      val keyToCheck = directVideo ?: item.pageUrl
      if (keyToCheck.isBlank() || downloadRepo.hasSourceUrl(keyToCheck)) continue

      var capturedThis = false
      if (directVideo != null) {
        val enqueuedId =
          downloadRepo.enqueueRealDownload(
            url = directVideo,
            title = item.title.ifBlank { "${platform.label} Reel" },
            platformId = platform.id,
            qualityLabel = "Reel",
            format = "MP4",
            category = MediaCategory.VIDEO,
            userAgent = InstagramWebConfig.MOBILE_CHROME_USER_AGENT,
            isReel = true,
            thumbnailUrl = item.thumbnailUrl,
            showToast = false,
          )
        if (enqueuedId != null) {
          capturedThis = true
        }
      }
      if (!capturedThis && item.pageUrl.isNotBlank() && !downloadRepo.hasSourceUrl(item.pageUrl)) {
        val saved = downloadRepo.saveReelBookmark(item)
        if (saved != null) {
          capturedThis = true
        }
      }
      if (capturedThis) {
        newlyCaptured++
        remaining--
      }
    }

    val updatedCaptured = (state.batchCapturedCount + newlyCaptured).coerceAtMost(targetTotal)
    val reachedGoal = updatedCaptured >= targetTotal
    val finished = reachedGoal || isFinalAttempt

    if (newlyCaptured > 0) {
      refreshDownloads()
    }

    if (isFinalAttempt && isLoginWall && updatedCaptured == 0) {
      lastBatchEndedAtMs = System.currentTimeMillis()
      _uiState.update { cur ->
        cur.copy(
          batchTargetCount = 0,
          batchCapturedCount = 0,
          batchPlatform = null,
          batchStatusMessage = "",
          batchLoginWallPlatform = platform,
          batchCompletedHold = false,
        )
      }
      return 0
    }

    if (reachedGoal) {
      lastBatchEndedAtMs = System.currentTimeMillis()
      _uiState.update { cur ->
        cur.copy(
          batchCapturedCount = targetTotal,
          batchTargetCount = targetTotal,
          batchPlatform = platform,
          batchStatusMessage = "Saved $targetTotal / $targetTotal ${platform.label} reels!",
          batchCompletedHold = true,
        )
      }
      viewModelScope.launch {
        delay(1150L)
        _uiState.update { cur ->
          cur.copy(
            batchCapturedCount = 0,
            batchTargetCount = 0,
            batchPlatform = null,
            batchStatusMessage = "",
            batchCompletedHold = false,
            showDownloadsScreen = true,
          )
        }
      }
      return newlyCaptured
    }

    if (finished) {
      lastBatchEndedAtMs = System.currentTimeMillis()
      _uiState.update { cur ->
        cur.copy(
          batchCapturedCount = 0,
          batchTargetCount = 0,
          batchPlatform = null,
          batchStatusMessage = "",
          batchCompletedHold = false,
        )
      }
      val msg =
        when {
          updatedCaptured > 0 ->
            "Saved $updatedCaptured / $targetTotal ${platform.label} reels to Downloads → All"
          isLoginWall ->
            "Please log in to ${platform.label} first"
          else ->
            "No new ${platform.label} reels found. Scroll to Reels feed and retry."
        }
      Toast.makeText(appContext, msg, Toast.LENGTH_LONG).show()
      if (updatedCaptured > 0) {
        _uiState.update { it.copy(showDownloadsScreen = true) }
      }
      return newlyCaptured
    }

    _uiState.update { cur ->
      cur.copy(
        batchCapturedCount = updatedCaptured,
        batchStatusMessage =
          if (newlyCaptured > 0) {
            "Saved $updatedCaptured of $targetTotal ${platform.label} reels…"
          } else {
            "Loading more ${platform.label} reels ($updatedCaptured / $targetTotal)…"
          },
      )
    }
    return newlyCaptured
  }

  fun onStopBatchSilent() {
    if (_uiState.value.batchTargetCount > 0) {
      lastBatchEndedAtMs = System.currentTimeMillis()
    }
    _uiState.update {
      if (it.batchTargetCount > 0) {
        it.copy(batchTargetCount = 0, batchCapturedCount = 0, batchPlatform = null)
      } else {
        it
      }
    }
  }

  fun onOpenReelsPlayer(reels: List<DownloadRecord>, startIndex: Int) {
    _uiState.update {
      it.copy(
        activeReelsPlayerList = reels,
        activeReelsPlayerIndex = startIndex.coerceIn(0, (reels.size - 1).coerceAtLeast(0)),
      )
    }
  }

  fun onCloseReelsPlayer() {
    _uiState.update { it.copy(activeReelsPlayerIndex = null) }
  }

  fun getLocalPlayableUri(record: DownloadRecord): Uri? {
    return downloadRepo.getPlayableLocalUri(record)
  }

  fun onOpenRecordInPlatformTab(record: DownloadRecord) {
    val platform =
      SocialPlatform.entries.firstOrNull { it.id.equals(record.platformId, ignoreCase = true) }
        ?: _uiState.value.activePlatform
    val targetUrl = record.sourceUrl.ifBlank { platform.homeUrl }
    _uiState.update { state ->
      state.copy(
        activeReelsPlayerIndex = null,
        showDownloadsScreen = false,
        pendingQualityMedia = null,
        activePlatform = platform,
        visitedPlatforms = state.visitedPlatforms + platform,
        hasConnectionError = platform in state.errorPlatforms,
        pendingLoadRequest = PlatformLoadRequest(platform, targetUrl),
      )
    }
  }

  fun onOpenDownloads() {
    refreshDownloads()
    _uiState.update { it.copy(showDownloadsScreen = true) }
  }

  fun onCloseDownloads() {
    _uiState.update { it.copy(showDownloadsScreen = false, activeReelsPlayerIndex = null) }
  }

  fun refreshDownloads() {
    viewModelScope.launch(Dispatchers.IO) {
      val list = downloadRepo.getAllRecordsWithLiveStatus()
      _uiState.update { state ->
        val updatedPlayerList =
          if (state.activeReelsPlayerIndex != null) {
            list.filter { it.category == MediaCategory.VIDEO }
          } else {
            state.activeReelsPlayerList
          }
        state.copy(downloads = list, activeReelsPlayerList = updatedPlayerList)
      }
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
      isReel = category == MediaCategory.VIDEO,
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
      isReel = option.category == MediaCategory.VIDEO,
      thumbnailUrl = media.thumbnailUrl,
    )
    refreshDownloads()
    _uiState.update {
      it.copy(
        pendingQualityMedia = null,
        showDownloadsScreen = true,
      )
    }
  }

  fun onSaveMediaBookmark(media: ResolvedMediaShare) {
    val platformId = media.platform?.id ?: "link"
    val item =
      CapturedReelItem(
        platformId = platformId,
        pageUrl = media.originalUrl,
        videoUrl = null,
        title = media.title.ifBlank { "${media.platform?.label ?: "Saved"} Reel" },
        thumbnailUrl = media.thumbnailUrl,
      )
    val saved = downloadRepo.saveReelBookmark(item)
    refreshDownloads()
    Toast.makeText(
      appContext,
      if (saved != null) "Saved to Downloads → All!" else "Already saved in Downloads → All",
      Toast.LENGTH_SHORT,
    )
      .show()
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

  fun onDeleteAllDownloads() {
    downloadRepo.deleteAllRecords()
    refreshDownloads()
    Toast.makeText(appContext, "All downloads deleted", Toast.LENGTH_SHORT).show()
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
        batchTargetCount = 0,
        batchCapturedCount = 0,
        batchPlatform = null,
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
    val snap = _uiState.value
    if (snap.activePlatform != platform) return
    if (seconds <= 0 || reelId.isBlank()) return
    // Strictly block red stars during batch auto-save and briefly after it settles
    if (snap.batchTargetCount > 0 || snap.batchPlatform != null) return
    if (lastBatchEndedAtMs > 0L && (System.currentTimeMillis() - lastBatchEndedAtMs) < 3000L) return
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

    // Optimistic atomic UI bump so every single 1-by-1 scroll instantly updates the Star counter
    val earned = (seconds / 5).coerceAtLeast(1)
    _uiState.update { state ->
      val nextBarTicks =
        if (state.isEmbeddedBarLive) {
          state.pendingBarTicks
        } else {
          (state.pendingBarTicks + event).takeLast(100)
        }
      state.copy(
        starsCount = state.starsCount + earned,
        pendingBarTicks = nextBarTicks,
        showEarnedPulse = true,
      )
    }
    pulseJob?.cancel()
    pulseJob =
      viewModelScope.launch {
        delay(1100L)
        _uiState.update { it.copy(showEarnedPulse = false) }
      }

    viewModelScope.launch {
      val outcome = rewardClient.recordReelWatch(seconds, reelId)
      _uiState.update { state ->
        val nextPortalTicks =
          if (outcome.syncedToServer) {
            state.pendingPortalTicks
          } else {
            (state.pendingPortalTicks + event).takeLast(100)
          }
        state.copy(
          starsCount = maxOf(state.starsCount, outcome.totalStars),
          pendingPortalTicks = nextPortalTicks,
        )
      }
    }
  }
}
