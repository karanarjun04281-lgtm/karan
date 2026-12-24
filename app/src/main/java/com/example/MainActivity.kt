package com.example

import android.content.Intent
import android.os.Bundle
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.downloads.CapturedReelItem
import com.example.downloads.DownloadQualitySheet
import com.example.downloads.DownloadsScreen
import com.example.downloads.MediaLinkResolver
import com.example.downloads.SavedReelsPlayerScreen
import com.example.share.ApkShareHelper
import com.example.share.ShareApkSheet
import com.example.stars.ArenaPortalOverlay
import com.example.stars.ReelBarWebView
import com.example.stars.StarWinConfig
import com.example.ui.theme.GramViewTheme
import com.example.webview.ConnectionErrorOverlay
import com.example.webview.GramViewViewModel
import com.example.webview.InitialSplashOverlay
import com.example.webview.InstagramWebConfig
import com.example.webview.MultiPlatformWebViewHost
import com.example.webview.PlatformSwitcherBar
import com.example.webview.SocialPlatform
import com.example.webview.TopLoadProgressBar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

class MainActivity : ComponentActivity() {
  private val incomingSharedUrl = mutableStateOf<String?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    extractShareIntent(intent)
    setContent {
      GramViewTheme(darkTheme = true) {
        GramViewApp(
          sharedUrl = incomingSharedUrl.value,
          onSharedUrlConsumed = { incomingSharedUrl.value = null },
          onExitApp = { finish() },
        )
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    extractShareIntent(intent)
  }

  private fun extractShareIntent(intent: Intent?) {
    if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
      val text = intent.getStringExtra(Intent.EXTRA_TEXT)
      val extracted = MediaLinkResolver.extractFirstUrl(text)
      if (!extracted.isNullOrBlank()) {
        incomingSharedUrl.value = extracted
      }
    }
  }
}

private const val EXTRACT_ACTIVE_VIDEO_JS =
  """
  (function() {
    try {
      var best = null;
      var bestArea = 0;
      var videos = document.querySelectorAll('video');
      for (var i = 0; i < videos.length; i++) {
        var v = videos[i];
        var sourceEl = v.querySelector && v.querySelector('source[src^="http"]');
        var src = v.currentSrc || v.src || (sourceEl ? sourceEl.src : '');
        var r = v.getBoundingClientRect();
        var area = Math.max(0, r.width) * Math.max(0, r.height);
        if (src && src.indexOf('http') === 0 && src.indexOf('googlevideo.com') === -1 && area >= bestArea) {
          bestArea = area;
          best = src;
        }
      }
      return JSON.stringify({
        pageUrl: window.location.href || '',
        title: document.title || '',
        videoUrl: best || ''
      });
    } catch (e) {
      return JSON.stringify({ pageUrl: '', title: '', videoUrl: '' });
    }
  })();
  """

private fun reelsFeedUrlFor(platform: SocialPlatform): String =
  when (platform) {
    SocialPlatform.INSTAGRAM -> "https://www.instagram.com/reels/"
    SocialPlatform.FACEBOOK -> "https://m.facebook.com/reel/"
    SocialPlatform.YOUTUBE -> "https://m.youtube.com/shorts"
    SocialPlatform.SNAPCHAT -> "https://www.snapchat.com/spotlight"
  }

private fun buildAutoCollectReelsJs(autoAdvance: Boolean): String {
  val advanceFlag = if (autoAdvance) "true" else "false"
  return """
    (function() {
      try {
        var out = [];
        var seen = Object.create(null);
        var pageUrl = window.location.href || '';
        var lowerPath = ((window.location && window.location.pathname) || '').toLowerCase();
        var pageTitle = (document.title || '').replace(/\s+/g, ' ').trim();
        var hasPassword = !!document.querySelector('input[type="password"]');
        var isLoginWall = hasPassword ||
          lowerPath.indexOf('/accounts/login') !== -1 ||
          lowerPath.indexOf('/login') === 0 ||
          lowerPath.indexOf('/checkpoint') !== -1;

        var REEL_LINK_SEL = 'a[href*="/reel/"], a[href*="/reels/"], a[href*="/shorts/"], a[href*="/spotlight/"], a[href*="/share/r/"]';

        function isReelPermalink(href) {
          if (!href || href.indexOf('http') !== 0) return false;
          var h = href.toLowerCase();
          if (h.indexOf('/reel/') !== -1) return true;
          if (h.indexOf('/shorts/') !== -1) return true;
          if (h.indexOf('/spotlight/') !== -1) return true;
          if (h.indexOf('/share/r/') !== -1) return true;
          if (h.indexOf('/reels/') !== -1) {
            var tail = h.split('/reels/')[1] || '';
            return tail.replace(/[?#].*$/, '').replace(/\//g, '').length >= 3;
          }
          return false;
        }

        function pushItem(url, videoUrl, title, thumb) {
          var cleanVideo = (videoUrl && videoUrl.indexOf('http') === 0 && videoUrl.indexOf('googlevideo.com') === -1) ? videoUrl : '';
          var cleanUrl = (url && url.indexOf('http') === 0) ? url : pageUrl;
          var key = cleanVideo || cleanUrl;
          if (!key || seen[key]) return;
          seen[key] = true;
          var cleanTitle = (title || pageTitle || '').replace(/\s+/g, ' ').trim().slice(0, 90);
          var cleanThumb = (thumb && thumb.indexOf('http') === 0) ? thumb : '';
          out.push({
            pageUrl: cleanUrl,
            videoUrl: cleanVideo,
            title: cleanTitle,
            thumbnailUrl: cleanThumb
          });
        }

        // 1. Collect all <video> elements in DOM (visible AND preloaded offscreen!)
        var videos = document.querySelectorAll('video');
        for (var i = 0; i < videos.length; i++) {
          var v = videos[i];
          var src = v.currentSrc || v.src || '';
          var poster = v.poster || '';
          var holder = v.parentElement;
          var link = isReelPermalink(pageUrl) ? pageUrl : '';
          var caption = '';
          for (var d = 0; d < 7 && holder && holder !== document.body; d++) {
            if (!link && holder.querySelector) {
              var a = holder.querySelector(REEL_LINK_SEL);
              if (a && a.href && isReelPermalink(a.href)) { link = a.href; }
            }
            if (!poster && holder.querySelector) {
              var im = holder.querySelector('img[src^="http"]');
              if (im && im.src) { poster = im.src; }
            }
            if (!caption && holder.innerText) {
              var txt = holder.innerText.replace(/\s+/g, ' ').trim();
              if (txt.length >= 6 && txt.length <= 240) caption = txt.slice(0, 75);
            }
            if (link && poster && caption) break;
            holder = holder.parentElement;
          }
          if (link || (src && src.indexOf('http') === 0)) {
            pushItem(link || pageUrl, src, caption || pageTitle, poster);
          }
        }

        // 2. Collect ALL reel / shorts / spotlight anchor cards anywhere on page (zero scroll needed!)
        var anchors = document.querySelectorAll(REEL_LINK_SEL);
        for (var j = 0; j < anchors.length; j++) {
          var anchor = anchors[j];
          var href = anchor.href || '';
          if (!isReelPermalink(href)) continue;
          var thumb = '';
          var title = anchor.getAttribute('aria-label') || anchor.getAttribute('title') || '';
          var img = anchor.querySelector ? anchor.querySelector('img') : null;
          if (!img && anchor.parentElement && anchor.parentElement.querySelector) {
            img = anchor.parentElement.querySelector('img');
          }
          if (img) {
            thumb = img.currentSrc || img.src || img.getAttribute('data-src') || '';
            if (!title) title = img.alt || '';
          }
          if (!title && anchor.innerText) {
            title = anchor.innerText.replace(/\s+/g, ' ').trim();
          }
          pushItem(href, '', title || pageTitle, thumb);
        }

        var isOnReelsRoute = lowerPath.indexOf('/reel') !== -1 ||
          lowerPath.indexOf('/shorts') !== -1 ||
          lowerPath.indexOf('/spotlight') !== -1;

        if ($advanceFlag && !isLoginWall) {
          // Mark synthetic scrolling so the star tracker never awards cheat stars
          window.__gvBatchScrolling = true;
          setTimeout(function() { window.__gvBatchScrolling = false; }, 900);
          var vh = window.innerHeight || 720;
          try { window.scrollBy({ top: vh * 1.6, behavior: 'auto' }); } catch (e) { window.scrollBy(0, vh * 1.6); }

          var scrollers = document.querySelectorAll('main, [role="feed"], ytm-reel-video-renderer, div');
          var moved = 0;
          for (var s = 0; s < scrollers.length && moved < 2; s++) {
            var el = scrollers[s];
            if (el.scrollHeight > el.clientHeight + 250 && el.clientHeight >= vh * 0.45) {
              el.scrollTop = el.scrollTop + Math.max(vh * 1.3, 600);
              moved++;
            }
          }

          var nextBtn = document.querySelector('button[aria-label*="Next" i], [role="button"][aria-label*="Next" i], button[aria-label*="next video" i]');
          if (nextBtn && typeof nextBtn.click === 'function') {
            nextBtn.click();
          }
        }

        return JSON.stringify({
          isLoginWall: isLoginWall,
          isOnReelsRoute: isOnReelsRoute,
          pageUrl: pageUrl,
          items: out
        });
      } catch (e) {
        return JSON.stringify({ isLoginWall: false, isOnReelsRoute: false, pageUrl: '', items: [] });
      }
    })();
  """.trimIndent()
}

private data class BatchSweepResult(
  val isLoginWall: Boolean,
  val isOnReelsRoute: Boolean,
  val pageUrl: String,
  val items: List<CapturedReelItem>,
)

private suspend fun evaluateBatchSweep(
  webView: WebView,
  platformId: String,
  autoAdvance: Boolean,
): BatchSweepResult =
  suspendCancellableCoroutine { cont ->
    webView.evaluateJavascript(buildAutoCollectReelsJs(autoAdvance)) { rawResult ->
      val parsed =
        runCatching {
            val unquoted =
              if (rawResult != null && rawResult.startsWith("\"")) {
                JSONTokener(rawResult).nextValue() as String
              } else {
                rawResult.orEmpty()
              }
            val root = JSONObject(unquoted)
            val arr = root.optJSONArray("items") ?: JSONArray()
            val items =
              List(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                CapturedReelItem(
                  platformId = platformId,
                  pageUrl = obj.optString("pageUrl"),
                  videoUrl = obj.optString("videoUrl").takeIf { it.isNotBlank() },
                  title = obj.optString("title"),
                  thumbnailUrl = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                )
              }
            BatchSweepResult(
              isLoginWall = root.optBoolean("isLoginWall", false),
              isOnReelsRoute = root.optBoolean("isOnReelsRoute", false),
              pageUrl = root.optString("pageUrl"),
              items = items,
            )
          }
          .getOrDefault(BatchSweepResult(false, false, "", emptyList()))
      if (cont.isActive) cont.resume(parsed)
    }
  }

@Composable
fun GramViewApp(
  sharedUrl: String?,
  onSharedUrlConsumed: () -> Unit,
  onExitApp: () -> Unit,
  viewModel: GramViewViewModel = viewModel(),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  var activeWebViewRef by remember { mutableStateOf<WebView?>(null) }
  var reelBarWebViewRef by remember { mutableStateOf<WebView?>(null) }
  var showShareSheet by remember { mutableStateOf(false) }
  var lastBackPressMs by remember { mutableLongStateOf(0L) }

  LaunchedEffect(Unit) {
    delay(2500L)
    viewModel.onFirstContentVisible()
  }

  LaunchedEffect(sharedUrl) {
    if (!sharedUrl.isNullOrBlank()) {
      viewModel.onResolveMediaLink(rawUrl = sharedUrl)
      onSharedUrlConsumed()
    }
  }

  // Refresh live DownloadManager progress while the Downloads screen or Reels player is visible
  LaunchedEffect(uiState.showDownloadsScreen, uiState.activeReelsPlayerIndex) {
    while (uiState.showDownloadsScreen || uiState.activeReelsPlayerIndex != null) {
      viewModel.refreshDownloads()
      delay(1000L)
    }
  }

  // Automatic zero-scroll batch reel collector (sweeps DOM + auto-advances without awarding fake stars)
  LaunchedEffect(uiState.batchTargetCount, uiState.batchPlatform) {
    val targetCount = uiState.batchTargetCount
    val targetPlatform = uiState.batchPlatform ?: return@LaunchedEffect
    if (targetCount <= 0) return@LaunchedEffect

    var navigatedToReels = false
    var emptyRounds = 0
    val maxRounds = 14

    activeWebViewRef?.evaluateJavascript("window.__gvBatchScrolling = true;", null)
    try {
      for (round in 0 until maxRounds) {
        val cur = viewModel.uiState.value
        if (cur.batchTargetCount <= 0 || cur.batchPlatform != targetPlatform) return@LaunchedEffect
        val wv = activeWebViewRef
        if (wv == null) {
          delay(500L)
          continue
        }
        wv.evaluateJavascript("window.__gvBatchScrolling = true;", null)

        val isFinalRound = round == maxRounds - 1
        val shouldAdvance = round > 0
        val sweep = evaluateBatchSweep(wv, targetPlatform.id, autoAdvance = shouldAdvance)

        if (sweep.isLoginWall && sweep.items.isEmpty()) {
          viewModel.onBatchReelsCaptured(
            platform = targetPlatform,
            items = emptyList(),
            isFinalAttempt = true,
            isLoginWall = true,
          )
          return@LaunchedEffect
        }

        // If no reels are on the current screen yet and we're not on the Reels/Shorts tab, navigate there once
        if (sweep.items.isEmpty() && !sweep.isOnReelsRoute && !navigatedToReels) {
          navigatedToReels = true
          wv.loadUrl(reelsFeedUrlFor(targetPlatform))
          delay(2200L)
          continue
        }

        val added =
          viewModel.onBatchReelsCaptured(
            platform = targetPlatform,
            items = sweep.items,
            isFinalAttempt = isFinalRound,
            isLoginWall = sweep.isLoginWall,
          )

        if (viewModel.uiState.value.batchTargetCount <= 0) return@LaunchedEffect

        if (added == 0) {
          emptyRounds++
        } else {
          emptyRounds = 0
        }

        if (emptyRounds >= 4) {
          viewModel.onBatchReelsCaptured(
            platform = targetPlatform,
            items = emptyList(),
            isFinalAttempt = true,
            isLoginWall = sweep.isLoginWall,
          )
          return@LaunchedEffect
        }

        delay(1100L)
      }
    } finally {
      val wv = activeWebViewRef
      wv?.postDelayed(
        { wv.evaluateJavascript("window.__gvBatchScrolling = false;", null) },
        1500L,
      )
    }
  }

  LaunchedEffect(viewModel) {
    viewModel.reelTickEvents.collect { tick ->
      reelBarWebViewRef?.evaluateJavascript(
        StarWinConfig.buildReelWatchTickScript(
          seconds = tick.seconds,
          reelId = tick.reelId,
          eventId = tick.eventId,
          reportToHostBridge = true,
        ),
        null,
      )
    }
  }

  BackHandler(
    enabled =
      !showShareSheet &&
        !uiState.showArenaPortal &&
        !uiState.showDownloadsScreen &&
        uiState.activeReelsPlayerIndex == null &&
        uiState.pendingQualityMedia == null
  ) {
    val wv = activeWebViewRef
    if (wv != null && wv.canGoBack()) {
      wv.goBack()
    } else if (uiState.activePlatform != SocialPlatform.INSTAGRAM) {
      viewModel.onSelectPlatform(SocialPlatform.INSTAGRAM)
    } else {
      val now = System.currentTimeMillis()
      if (now - lastBackPressMs < 2000L) {
        InstagramWebConfig.flushCookiesSafely()
        onExitApp()
      } else {
        lastBackPressMs = now
        Toast.makeText(context, context.getString(R.string.exit_hint), Toast.LENGTH_SHORT).show()
      }
    }
  }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .windowInsetsPadding(WindowInsets.safeDrawing)
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      ReelBarWebView(
        reloadTrigger = uiState.barReloadTrigger,
        fallbackStarsCount = uiState.starsCount,
        isReelActivelyPlaying = uiState.isReelActivelyPlaying,
        showEarnedPulse = uiState.showEarnedPulse,
        isPlatformBarExpanded = uiState.isPlatformBarExpanded,
        onTogglePlatformBar = viewModel::onTogglePlatformBar,
        onShareClick = { showShareSheet = true },
        pendingBarTicks = uiState.pendingBarTicks,
        onPendingBarTicksDispatched = viewModel::onPendingBarTicksDispatched,
        onBarTickOutcome = viewModel::onBarTickOutcome,
        onEmbeddedAvailabilityChanged = viewModel::onEmbeddedBarAvailabilityChanged,
        onOpenPortal = viewModel::onOpenArenaPortal,
        onWebViewReady = { reelBarWebViewRef = it },
        modifier = Modifier.fillMaxWidth(),
      )

      AnimatedVisibility(
        visible = uiState.isPlatformBarExpanded,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
      ) {
        PlatformSwitcherBar(
          activePlatform = uiState.activePlatform,
          isReelActivelyPlaying = uiState.isReelActivelyPlaying,
          downloadsCount = uiState.downloads.size,
          batchQuantityText = uiState.batchQuantityText,
          batchTargetCount = uiState.batchTargetCount,
          batchCapturedCount = uiState.batchCapturedCount,
          onBatchQuantityChanged = viewModel::onBatchQuantityChanged,
          onStartOrCancelBatchDownload = viewModel::onStartOrCancelBatchDownload,
          onSelectPlatform = viewModel::onSelectPlatform,
          onOpenDownloads = viewModel::onOpenDownloads,
          modifier = Modifier.fillMaxWidth(),
        )
      }

      Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
        MultiPlatformWebViewHost(
          activePlatform = uiState.activePlatform,
          visitedPlatforms = uiState.visitedPlatforms,
          pendingLoadRequest = uiState.pendingLoadRequest,
          viewModel = viewModel,
          onActiveWebViewChanged = { activeWebViewRef = it },
          modifier = Modifier.fillMaxSize(),
        )

        TopLoadProgressBar(
          progress = uiState.loadProgress,
          modifier = Modifier.align(Alignment.TopCenter),
        )

        ConnectionErrorOverlay(
          visible = uiState.hasConnectionError,
          onRetry = {
            viewModel.onRetryRequested()
            activeWebViewRef?.reload()
          },
          modifier = Modifier.fillMaxSize(),
        )
      }
    }

    AnimatedVisibility(
      visible = uiState.showDownloadsScreen,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.fillMaxSize(),
    ) {
      DownloadsScreen(
        downloads = uiState.downloads,
        onBack = viewModel::onCloseDownloads,
        onGrabCurrentVideo = {
          val wv = activeWebViewRef
          if (wv == null) {
            viewModel.onResolveMediaLink(uiState.currentUrl)
          } else {
            wv.evaluateJavascript(EXTRACT_ACTIVE_VIDEO_JS) { rawResult ->
              val cleaned =
                runCatching {
                    val unquoted =
                      if (rawResult != null && rawResult.startsWith("\"")) {
                        JSONTokener(rawResult).nextValue() as String
                      } else {
                        rawResult.orEmpty()
                      }
                    JSONObject(unquoted)
                  }
                  .getOrNull()
              val pageUrl = cleaned?.optString("pageUrl").orEmpty().ifBlank { uiState.currentUrl }
              val title = cleaned?.optString("title").orEmpty().ifBlank { null }
              val videoUrl = cleaned?.optString("videoUrl").orEmpty().ifBlank { null }
              viewModel.onResolveMediaLink(
                rawUrl = pageUrl,
                activeWebViewVideoUrl = videoUrl,
                activeWebViewTitle = title,
              )
            }
          }
        },
        onSubmitLink = { url -> viewModel.onResolveMediaLink(rawUrl = url) },
        onOpenReelsPlayer = viewModel::onOpenReelsPlayer,
        onOpenFile = viewModel::onOpenDownloadRecord,
        onShareFile = viewModel::onShareDownloadRecord,
        onDeleteFile = viewModel::onDeleteDownloadRecord,
        onDeleteAllFiles = viewModel::onDeleteAllDownloads,
        modifier = Modifier.fillMaxSize(),
      )
    }

    val playerIndex = uiState.activeReelsPlayerIndex
    if (playerIndex != null) {
      SavedReelsPlayerScreen(
        reels = uiState.activeReelsPlayerList,
        startIndex = playerIndex,
        getLocalUri = viewModel::getLocalPlayableUri,
        onBack = viewModel::onCloseReelsPlayer,
        onOpenInPlatformTab = viewModel::onOpenRecordInPlatformTab,
        onShare = viewModel::onShareDownloadRecord,
        onDelete = viewModel::onDeleteDownloadRecord,
        modifier = Modifier.fillMaxSize(),
      )
    }

    ArenaPortalOverlay(
      visible = uiState.showArenaPortal,
      initialUrl = uiState.arenaPortalUrl,
      pendingTicks = uiState.pendingPortalTicks,
      onPendingTicksDispatched = viewModel::onPendingTicksDispatched,
      onClose = viewModel::onCloseArenaPortal,
      modifier = Modifier.fillMaxSize(),
    )

    uiState.pendingQualityMedia?.let { media ->
      DownloadQualitySheet(
        media = media,
        onDismiss = viewModel::onDismissQualitySheet,
        onConfirmDownload = viewModel::onConfirmQualityDownload,
        onSaveBookmark = viewModel::onSaveMediaBookmark,
        onOpenInApp = viewModel::onOpenSharedMediaInApp,
        modifier = Modifier.fillMaxSize(),
      )
    }

    if (showShareSheet) {
      val inviteUrl = StarWinConfig.SITE_BASE_URL
      ShareApkSheet(
        inviteUrl = inviteUrl,
        onSelectTarget = { target, shareAsApk ->
          showShareSheet = false
          coroutineScope.launch {
            ApkShareHelper.shareToTarget(
              context = context,
              target = target,
              shareAsApk = shareAsApk,
              inviteUrl = inviteUrl,
            )
          }
        },
        onSendFullApk = {
          showShareSheet = false
          coroutineScope.launch {
            ApkShareHelper.shareCurrentApk(context, inviteUrl)
          }
        },
        onCopyLink = {
          ApkShareHelper.copyInviteLink(context, inviteUrl)
        },
        onDismiss = { showShareSheet = false },
        modifier = Modifier.fillMaxSize(),
      )
    }

    InitialSplashOverlay(
      visible = uiState.isInitialLoading,
      progress = uiState.loadProgress,
      modifier = Modifier.fillMaxSize(),
    )
  }
}
