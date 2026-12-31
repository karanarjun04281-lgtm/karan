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
import com.example.downloads.MediaSniffer
import com.example.downloads.QualityOption
import com.example.downloads.ReelMovieMerger
import com.example.downloads.ResolvedMediaShare
import com.example.downloads.platformDisplayName
import com.example.stars.StarWinConfig
import com.example.stars.StarWinRewardClient
import java.io.File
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

  private val _upgradingRecordIds = MutableStateFlow<Set<Long>>(emptySet())
  val upgradingRecordIds: StateFlow<Set<Long>> = _upgradingRecordIds.asStateFlow()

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
  private val batchClipFiles = mutableListOf<File>()
  private val batchUsedVideoUrls = mutableSetOf<String>()
  private val batchProcessedKeys = mutableSetOf<String>()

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
      batchClipFiles.clear()
      batchUsedVideoUrls.clear()
      batchProcessedKeys.clear()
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
    batchClipFiles.clear()
    batchUsedVideoUrls.clear()
    batchProcessedKeys.clear()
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

  private fun isGenericFeedUrl(rawUrl: String): Boolean {
    val lower = rawUrl.lowercase().substringBefore('?').substringBefore('#').trimEnd('/')
    return lower.endsWith("/reels") ||
      lower.endsWith("/reel") ||
      lower.endsWith("/shorts") ||
      lower.endsWith("/spotlight") ||
      lower.endsWith("instagram.com") ||
      lower.endsWith("facebook.com") ||
      lower.endsWith("snapchat.com") ||
      lower.endsWith("youtube.com")
  }

  suspend fun onBatchReelsCaptured(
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

    val recentSniffed =
      if (platform != SocialPlatform.YOUTUBE) {
        MediaSniffer.getRecentVideos(platform, limit = 16)
      } else {
        emptyList()
      }

    for (item in items) {
      if (remaining <= 0) break
      val curState = _uiState.value
      if (curState.batchTargetCount <= 0 || curState.batchPlatform != platform) return newlyCaptured

      val directVideo = MediaSniffer.normalizeCandidateVideoUrl(item.videoUrl)
      val hasPermalink = item.pageUrl.isNotBlank() && !isGenericFeedUrl(item.pageUrl)
      val dedupeKey =
        when {
          hasPermalink -> item.pageUrl
          directVideo != null -> directVideo
          else -> ""
        }
      if (dedupeKey.isNotBlank()) {
        if (dedupeKey in batchProcessedKeys || downloadRepo.hasSourceUrl(dedupeKey)) continue
        batchProcessedKeys.add(dedupeKey)
      }

      val cleanTitle =
        item.title
          .replace(Regex("(?i)\\b(follow|like|comment|share|more|original audio)\\b"), " ")
          .replace(Regex("\\s+"), " ")
          .trim()
          .take(72)
          .ifBlank { "${platform.label} Reel" }

      var capturedThis = false

      if (platform != SocialPlatform.YOUTUBE) {
        // Candidate order:
        // 1. Direct HTTP MP4 URL observed in <video> or performance resource timing
        // 2. Cookie-authenticated permalink resolver (extracts Instagram video_versions / FB / Snapchat MP4)
        // 3. Freshest unmatched passive sniffed MP4 URL from WebViewClient.shouldInterceptRequest
        val candidates = mutableListOf<String>()
        if (directVideo != null && directVideo !in batchUsedVideoUrls) {
          candidates.add(directVideo)
        }

        var resolvedThumb = item.thumbnailUrl
        var resolvedTitle = cleanTitle
        var triedResolver = false

        suspend fun resolvePermalinkCandidate(): String? {
          if (triedResolver || !hasPermalink) return null
          triedResolver = true
          onBatchStatusUpdate(
            "Fetching HD ${platform.label} reel (${state.batchCapturedCount + newlyCaptured + 1} / $targetTotal)…"
          )
          val resolved =
            MediaLinkResolver.resolve(
              rawUrl = item.pageUrl,
              activeWebViewVideoUrl = directVideo,
              activeWebViewTitle = cleanTitle,
            )
          if (resolvedThumb.isNullOrBlank()) resolvedThumb = resolved.thumbnailUrl
          if (resolvedTitle == "${platform.label} Reel" && resolved.title.isNotBlank()) {
            resolvedTitle = resolved.title.take(72)
          }
          return MediaSniffer.normalizeCandidateVideoUrl(resolved.directMediaUrl)
            ?.takeIf { it !in batchUsedVideoUrls }
        }

        var downloadedPair: Pair<DownloadRecord, File>? = null
        val firstCandidate = candidates.firstOrNull() ?: resolvePermalinkCandidate()
        if (firstCandidate != null) {
          onBatchStatusUpdate(
            "Saving reel ${state.batchCapturedCount + newlyCaptured + 1} / $targetTotal offline…"
          )
          downloadedPair =
            downloadRepo.downloadSilentReelClip(
              videoUrl = firstCandidate,
              pageUrl = if (hasPermalink) item.pageUrl else firstCandidate,
              title = resolvedTitle,
              platformId = platform.id,
              thumbnailUrl = resolvedThumb,
              userAgent = InstagramWebConfig.MOBILE_CHROME_USER_AGENT,
            )
          if (downloadedPair != null) {
            batchUsedVideoUrls.add(firstCandidate)
          }
        }

        if (downloadedPair == null && !triedResolver && hasPermalink) {
          val resolvedCandidate = resolvePermalinkCandidate()
          if (resolvedCandidate != null) {
            downloadedPair =
              downloadRepo.downloadSilentReelClip(
                videoUrl = resolvedCandidate,
                pageUrl = item.pageUrl,
                title = resolvedTitle,
                platformId = platform.id,
                thumbnailUrl = resolvedThumb,
                userAgent = InstagramWebConfig.MOBILE_CHROME_USER_AGENT,
              )
            if (downloadedPair != null) {
              batchUsedVideoUrls.add(resolvedCandidate)
            }
          }
        }

        if (downloadedPair == null && recentSniffed.isNotEmpty()) {
          val sniffed = recentSniffed.firstOrNull { it !in batchUsedVideoUrls && !downloadRepo.hasSourceUrl(it) }
          if (sniffed != null) {
            downloadedPair =
              downloadRepo.downloadSilentReelClip(
                videoUrl = sniffed,
                pageUrl = if (hasPermalink) item.pageUrl else sniffed,
                title = resolvedTitle,
                platformId = platform.id,
                thumbnailUrl = resolvedThumb,
                userAgent = InstagramWebConfig.MOBILE_CHROME_USER_AGENT,
              )
            if (downloadedPair != null) {
              batchUsedVideoUrls.add(sniffed)
            }
          }
        }

        if (downloadedPair != null) {
          batchClipFiles.add(downloadedPair.second)
          capturedThis = true
        }
      }

      // If no real MP4 stream could be obtained (e.g., YouTube Shorts / protected stream), keep a bookmark
      if (!capturedThis && hasPermalink && !downloadRepo.hasSourceUrl(item.pageUrl)) {
        val saved = downloadRepo.saveReelBookmark(item.copy(title = cleanTitle))
        if (saved != null) {
          capturedThis = true
        }
      }
      if (capturedThis) {
        newlyCaptured++
        remaining--
      }
    }

    val liveCheck = _uiState.value
    if (liveCheck.batchTargetCount <= 0 || liveCheck.batchPlatform != platform) return newlyCaptured

    val updatedCaptured = (liveCheck.batchCapturedCount + newlyCaptured).coerceAtMost(targetTotal)
    val reachedGoal = updatedCaptured >= targetTotal
    val finished = reachedGoal || isFinalAttempt

    if (newlyCaptured > 0) {
      refreshDownloads()
    }

    if (isFinalAttempt && isLoginWall && updatedCaptured == 0) {
      lastBatchEndedAtMs = System.currentTimeMillis()
      batchClipFiles.clear()
      batchUsedVideoUrls.clear()
      batchProcessedKeys.clear()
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

    if (finished && (reachedGoal || updatedCaptured > 0)) {
      val clipsToExport = batchClipFiles.toList()
      batchClipFiles.clear()
      batchUsedVideoUrls.clear()
      batchProcessedKeys.clear()
      lastBatchEndedAtMs = System.currentTimeMillis()

      var exportMsg = "Saved $updatedCaptured ${platform.label} reels to Downloads → All"
      if (clipsToExport.isNotEmpty()) {
        onBatchStatusUpdate("Saving ${clipsToExport.size} reels as 1 movie in Gallery…")
        val export =
          ReelMovieMerger.exportBatchToGallery(
            context = appContext,
            clipFiles = clipsToExport,
            platformLabel = platform.label,
          )
        exportMsg =
          when {
            export.mergedIntoSingleMovie ->
              "Saved ${export.clipCountExported} reels as 1 video in Gallery → ArenaInstagram"
            export.clipCountExported > 0 ->
              "Saved ${export.clipCountExported} reels to Downloads & Gallery → ArenaInstagram"
            else ->
              "Saved ${clipsToExport.size} offline reels to Downloads → All"
          }
      }

      if (reachedGoal) {
        _uiState.update { cur ->
          cur.copy(
            batchCapturedCount = targetTotal,
            batchTargetCount = targetTotal,
            batchPlatform = platform,
            batchStatusMessage = exportMsg,
            batchCompletedHold = true,
          )
        }
        Toast.makeText(appContext, exportMsg, Toast.LENGTH_LONG).show()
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
      } else {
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
        Toast.makeText(appContext, exportMsg, Toast.LENGTH_LONG).show()
      }
      return newlyCaptured
    }

    if (finished) {
      lastBatchEndedAtMs = System.currentTimeMillis()
      batchClipFiles.clear()
      batchUsedVideoUrls.clear()
      batchProcessedKeys.clear()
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
        if (isLoginWall) {
          "Please log in to ${platform.label} first"
        } else {
          "No new ${platform.label} reels found. Scroll to Reels feed and retry."
        }
      Toast.makeText(appContext, msg, Toast.LENGTH_LONG).show()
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

  fun onDownloadOfflineForSavedReel(record: DownloadRecord) {
    if (record.platformId.equals("yt", ignoreCase = true)) {
      Toast.makeText(
        appContext,
        "YouTube Shorts can't be saved offline directly. Tap Play in YouTube.",
        Toast.LENGTH_LONG,
      )
        .show()
      return
    }
    if (record.systemId in _upgradingRecordIds.value) return
    _upgradingRecordIds.update { it + record.systemId }
    viewModelScope.launch {
      try {
        val resolved =
          MediaLinkResolver.resolve(
            rawUrl = record.sourceUrl,
            activeWebViewTitle = record.title,
          )
        val mp4Url = MediaSniffer.normalizeCandidateVideoUrl(resolved.directMediaUrl)
        if (mp4Url == null) {
          Toast.makeText(
            appContext,
            "Couldn't fetch video. Open this reel in ${platformDisplayName(record.platformId)} while logged in and retry.",
            Toast.LENGTH_LONG,
          )
            .show()
          return@launch
        }
        val pair =
          downloadRepo.downloadSilentReelClip(
            videoUrl = mp4Url,
            pageUrl = record.sourceUrl,
            title = record.title.ifBlank { resolved.title },
            platformId = record.platformId,
            thumbnailUrl = resolved.thumbnailUrl ?: record.thumbnailUrl,
            userAgent = InstagramWebConfig.MOBILE_CHROME_USER_AGENT,
            existingRecordToUpgrade = record,
          )
        if (pair != null) {
          refreshDownloads()
          ReelMovieMerger.exportBatchToGallery(
            context = appContext,
            clipFiles = listOf(pair.second),
            platformLabel = platformDisplayName(record.platformId),
          )
          Toast.makeText(
            appContext,
            "Downloaded offline! Ready to play in Downloads & Gallery.",
            Toast.LENGTH_SHORT,
          )
            .show()
        } else {
          Toast.makeText(appContext, "Download failed — check connection and retry.", Toast.LENGTH_SHORT)
            .show()
        }
      } finally {
        _upgradingRecordIds.update { it - record.systemId }
      }
    }
  }

  fun onStopBatchSilent() {
    if (_uiState.value.batchTargetCount > 0) {
      lastBatchEndedAtMs = System.currentTimeMillis()
    }
    batchClipFiles.clear()
    batchUsedVideoUrls.clear()
    batchProcessedKeys.clear()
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
