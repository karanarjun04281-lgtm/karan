package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.downloads.CapturedReelItem
import com.example.downloads.DownloadQualitySheet
import com.example.downloads.DownloadsScreen
import com.example.downloads.MediaLinkResolver
import com.example.downloads.MediaSniffer
import com.example.downloads.SavedReelsPlayerScreen
import com.example.share.ApkShareHelper
import com.example.share.ShareApkSheet
import com.example.stars.ArenaPortalOverlay
import com.example.stars.ReelBarWebView
import com.example.stars.StarWinConfig
import com.example.ui.theme.GramViewTheme
import com.example.webview.BatchDownloadOverlay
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
      if (!best && window.performance && window.performance.getEntriesByType) {
        var entries = window.performance.getEntriesByType('resource') || [];
        for (var p = entries.length - 1; p >= 0; p--) {
          var n = (entries[p] && entries[p].name) || '';
          var nl = n.toLowerCase();
          if (nl.indexOf('http') !== 0 || nl.indexOf('googlevideo.com') !== -1) continue;
          if (nl.indexOf('heaac') !== -1 || nl.indexOf('audio_only') !== -1 || nl.indexOf('.m4a') !== -1 || nl.indexOf('.mp3') !== -1) continue;
          if (nl.indexOf('.jpg') !== -1 || nl.indexOf('.jpeg') !== -1 || nl.indexOf('.png') !== -1 || nl.indexOf('.webp') !== -1) continue;
          if (nl.indexOf('.mp4') !== -1 && (nl.indexOf('cdninstagram.com') !== -1 || nl.indexOf('fbcdn.net/v/') !== -1 || nl.indexOf('fbcdn.net/o1/v/') !== -1 || nl.indexOf('sc-cdn.net/') !== -1)) {
            best = n.replace(/([?&])(bytestart|byteend)=[^&]*/gi, '').replace(/[?&]$/, '').replace(/\?&/, '?');
            break;
          }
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
        var bodyTxt = ((document.body && document.body.innerText) || '').toLowerCase();
        var looksLikeLoginSplash = (bodyTxt.indexOf('log in or sign up') !== -1 ||
            bodyTxt.indexOf('sign in to continue') !== -1 ||
            bodyTxt.indexOf('log in to instagram') !== -1) &&
          document.querySelectorAll('video').length === 0;
        var isLoginWall = hasPassword ||
          lowerPath.indexOf('/accounts/login') !== -1 ||
          lowerPath.indexOf('/login') === 0 ||
          lowerPath.indexOf('/checkpoint') !== -1 ||
          looksLikeLoginSplash;

        var REEL_LINK_SEL = 'a[href*="/reel/"], a[href*="/reels/"], a[href*="/shorts/"], a[href*="/spotlight/"], a[href*="/share/r/"], a[href*="/share/v/"], a[href*="/s/"], a[href*="/t/"]';

        function collectDeep(root, selector, outArr) {
          if (!root || !root.querySelectorAll) return;
          var list = root.querySelectorAll(selector);
          for (var k = 0; k < list.length; k++) outArr.push(list[k]);
          var all = root.querySelectorAll('*');
          for (var m = 0; m < all.length; m++) {
            if (all[m].shadowRoot) collectDeep(all[m].shadowRoot, selector, outArr);
          }
        }

        function isReelPermalink(href) {
          if (!href || href.indexOf('http') !== 0) return false;
          var h = href.toLowerCase();
          if (h.indexOf('/reel/') !== -1) return true;
          if (h.indexOf('/shorts/') !== -1) return true;
          if (h.indexOf('/spotlight/') !== -1) return true;
          if (h.indexOf('/share/r/') !== -1) return true;
          if (h.indexOf('/share/v/') !== -1) return true;
          if (h.indexOf('/reels/') !== -1) {
            var tail = h.split('/reels/')[1] || '';
            return tail.replace(/[?#].*$/, '').replace(/\//g, '').length >= 3;
          }
          if (h.indexOf('snapchat.com/s/') !== -1 || h.indexOf('snapchat.com/t/') !== -1) return true;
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

        function cleanMp4Url(raw) {
          if (!raw || raw.indexOf('http') !== 0) return '';
          var l = raw.toLowerCase();
          if (l.indexOf('googlevideo.com') !== -1) return '';
          if (l.indexOf('heaac') !== -1 || l.indexOf('audio_only') !== -1 || l.indexOf('.m4a') !== -1 || l.indexOf('.mp3') !== -1 || l.indexOf('/audio/') !== -1) return '';
          if (l.indexOf('.jpg') !== -1 || l.indexOf('.jpeg') !== -1 || l.indexOf('.png') !== -1 || l.indexOf('.webp') !== -1 || l.indexOf('.m3u8') !== -1 || l.indexOf('.mpd') !== -1) return '';
          return raw.replace(/([?&])(bytestart|byteend)=[^&]*/gi, '').replace(/[?&]+$/, '').replace(/\?&/, '?');
        }

        function collectPerfVideos() {
          var list = [];
          var seenP = Object.create(null);
          try {
            if (!window.performance || !window.performance.getEntriesByType) return list;
            var entries = window.performance.getEntriesByType('resource') || [];
            for (var p = entries.length - 1; p >= 0; p--) {
              var n = (entries[p] && entries[p].name) || '';
              var nl = n.toLowerCase();
              if (nl.indexOf('.mp4') === -1 && nl.indexOf('/v/t') === -1) continue;
              if (nl.indexOf('cdninstagram.com') === -1 && nl.indexOf('fbcdn.net/v/') === -1 && nl.indexOf('fbcdn.net/o1/v/') === -1 && nl.indexOf('sc-cdn.net/') === -1) continue;
              var c = cleanMp4Url(n);
              if (c && !seenP[c]) {
                seenP[c] = true;
                list.push(c);
                if (list.length >= 10) break;
              }
            }
          } catch (e) {}
          return list;
        }

        function extractScriptMp4() {
          try {
            var scripts = document.querySelectorAll('script');
            for (var s = 0; s < scripts.length; s++) {
              var txt = scripts[s].textContent || '';
              if (txt.length < 40 || txt.length > 500000) continue;
              if (txt.indexOf('video_versions') === -1 && txt.indexOf('playable_url') === -1 && txt.indexOf('browser_native_hd_url') === -1) continue;
              var m = txt.match(/"(?:url|browser_native_hd_url|browser_native_sd_url|playable_url_quality_hd|playable_url)"\s*:\s*"(https:[^"]+?\.mp4[^"]*)"/i);
              if (m && m[1]) {
                var unescaped = m[1].replace(/\\\//g, '/').replace(/\\u0026/gi, '&').replace(/\\u0025/gi, '%').replace(/\\u003d/gi, '=');
                var cleaned = cleanMp4Url(unescaped);
                if (cleaned) return cleaned;
              }
            }
          } catch (e) {}
          return '';
        }

        var perfVideos = collectPerfVideos();
        var perfCursor = 0;
        var scriptMp4 = perfVideos.length === 0 ? extractScriptMp4() : '';

        // 1. Collect all <video> elements in DOM AND Shadow DOM (crucial for Snapchat Spotlight & Shorts!)
        var videos = [];
        collectDeep(document, 'video', videos);
        var vh = window.innerHeight || 720;
        var activeVideo = null;
        var bestOverlap = 0;

        for (var i = 0; i < videos.length; i++) {
          var v = videos[i];
          var rect = v.getBoundingClientRect ? v.getBoundingClientRect() : null;
          var isVisible = false;
          if (rect) {
            var ov = Math.min(rect.bottom, vh) - Math.max(rect.top, 0);
            isVisible = ov > vh * 0.25;
            if (ov > bestOverlap) { bestOverlap = ov; activeVideo = v; }
          }
          var srcEl = v.querySelector && v.querySelector('source[src^="http"]');
          var rawSrc = v.currentSrc || v.src || (srcEl ? srcEl.src : '');
          var src = cleanMp4Url(rawSrc);
          if (!src && isVisible && perfCursor < perfVideos.length) {
            src = perfVideos[perfCursor++];
          } else if (!src && isVisible && scriptMp4) {
            src = scriptMp4;
            scriptMp4 = '';
          }
          var poster = v.poster || '';
          var holder = v.parentElement;
          var link = isReelPermalink(pageUrl) ? pageUrl : '';
          var caption = '';
          for (var d = 0; d < 8 && holder && holder !== document.body; d++) {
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

        // 2. Collect ALL reel / shorts / spotlight anchor cards anywhere on page AND Shadow DOM
        var anchors = [];
        collectDeep(document, REEL_LINK_SEL, anchors);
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
          lowerPath.indexOf('/spotlight') !== -1 ||
          lowerPath.indexOf('/share/r') !== -1 ||
          lowerPath.indexOf('/s/') === 0;

        if ($advanceFlag && !isLoginWall) {
          window.__gvBatchScrolling = true;
          setTimeout(function() { window.__gvBatchScrolling = false; }, 1200);

          // A. Scroll the true scrollable ancestor of the active video first
          var scrolledAncestor = false;
          if (activeVideo) {
            var p = activeVideo.parentElement;
            while (p && p !== document.documentElement) {
              var st = window.getComputedStyle ? window.getComputedStyle(p) : null;
              var canScroll = p.scrollHeight > p.clientHeight + 80 &&
                (!st || st.overflowY === 'auto' || st.overflowY === 'scroll' || st.overflowY === 'overlay');
              if (canScroll) {
                p.scrollTop = p.scrollTop + Math.max(p.clientHeight * 0.95, 500);
                scrolledAncestor = true;
                break;
              }
              p = p.parentElement;
            }
          }

          // B. Also advance window & click Next button + dispatch ArrowDown key
          try { window.scrollBy({ top: vh * 1.15, behavior: 'auto' }); } catch (e) { window.scrollBy(0, vh * 1.15); }
          if (!scrolledAncestor) {
            var nextYt = document.querySelectorAll('ytm-reel-video-renderer');
            for (var ny = 0; ny < nextYt.length; ny++) {
              var nr = nextYt[ny].getBoundingClientRect();
              if (nr.top > vh * 0.4) {
                try { nextYt[ny].scrollIntoView({ behavior: 'auto', block: 'center' }); } catch (e) {}
                break;
              }
            }
          }
          try {
            var downEvt = new KeyboardEvent('keydown', { key: 'ArrowDown', code: 'ArrowDown', keyCode: 40, which: 40, bubbles: true });
            document.dispatchEvent(downEvt);
            window.dispatchEvent(downEvt);
          } catch (e) {}

          var nextBtn = document.querySelector('button[aria-label*="Next" i], [role="button"][aria-label*="Next" i], button[aria-label*="next video" i], button[aria-label*="next reel" i], button[aria-label*="next short" i]');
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

private suspend fun dispatchNativeVerticalSwipe(webView: WebView) {
  val width = webView.width.toFloat()
  val height = webView.height.toFloat()
  if (width < 50f || height < 100f) return
  val x = width * 0.5f
  val startY = height * 0.80f
  val endY = height * 0.16f
  val steps = 8
  val downTime = SystemClock.uptimeMillis()

  val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, startY, 0)
  webView.dispatchTouchEvent(down)
  down.recycle()

  for (i in 1..steps) {
    delay(20L)
    val frac = i.toFloat() / steps.toFloat()
    val y = startY + (endY - startY) * frac
    val moveTime = SystemClock.uptimeMillis()
    val move = MotionEvent.obtain(downTime, moveTime, MotionEvent.ACTION_MOVE, x, y, 0)
    webView.dispatchTouchEvent(move)
    move.recycle()
  }

  delay(20L)
  val upTime = SystemClock.uptimeMillis()
  val up = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, x, endY, 0)
  webView.dispatchTouchEvent(up)
  up.recycle()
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
  val upgradingRecordIds by viewModel.upgradingRecordIds.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val focusManager = LocalFocusManager.current
  val keyboardController = LocalSoftwareKeyboardController.current
  val coroutineScope = rememberCoroutineScope()
  var activeWebViewRef by remember { mutableStateOf<WebView?>(null) }
  var reelBarWebViewRef by remember { mutableStateOf<WebView?>(null) }
  var showShareSheet by remember { mutableStateOf(false) }
  var lastBackPressMs by remember { mutableLongStateOf(0L) }
  val legacyStoragePermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
      // Start batch download whether granted or denied (app-private offline Reels always work!)
      viewModel.onStartOrCancelBatchDownload()
    }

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

  // Automatic batch reel collector (sweeps DOM + auto-advances until exact requested quantity is saved)
  LaunchedEffect(uiState.batchTargetCount, uiState.batchPlatform, uiState.batchCompletedHold) {
    val curSnap = viewModel.uiState.value
    if (curSnap.batchCompletedHold) return@LaunchedEffect
    val targetCount = uiState.batchTargetCount
    val targetPlatform = uiState.batchPlatform ?: return@LaunchedEffect
    if (targetCount <= 0) return@LaunchedEffect

    var navigatedToReels = false
    var emptyRounds = 0
    val maxRounds = (targetCount * 6).coerceIn(24, 120)

    activeWebViewRef?.evaluateJavascript("window.__gvBatchScrolling = true;", null)
    try {
      for (round in 0 until maxRounds) {
        val cur = viewModel.uiState.value
        if (cur.batchTargetCount <= 0 || cur.batchCompletedHold || cur.batchPlatform != targetPlatform) {
          return@LaunchedEffect
        }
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

        // If no reels are visible yet and we aren't on the Reels/Shorts/Spotlight feed, navigate there & wait patiently
        if (sweep.items.isEmpty() && !sweep.isOnReelsRoute && !navigatedToReels) {
          navigatedToReels = true
          viewModel.onBatchStatusUpdate("Opening ${targetPlatform.label} Reels feed…")
          wv.loadUrl(reelsFeedUrlFor(targetPlatform))
          var waited = 0
          while (waited < 10) {
            delay(1000L)
            waited++
            val latest = viewModel.uiState.value
            if (latest.batchTargetCount <= 0 || latest.batchPlatform != targetPlatform) return@LaunchedEffect
            if ((latest.platformProgress[targetPlatform] ?: 0) >= 85) break
          }
          continue
        }

        val added =
          viewModel.onBatchReelsCaptured(
            platform = targetPlatform,
            items = sweep.items,
            isFinalAttempt = isFinalRound,
            isLoginWall = sweep.isLoginWall,
          )

        val after = viewModel.uiState.value
        if (after.batchTargetCount <= 0 || after.batchCompletedHold) return@LaunchedEffect

        val pageReady = (after.platformProgress[targetPlatform] ?: 100) >= 80
        if (added == 0 && pageReady) {
          emptyRounds++
          // Force a real Android finger-swipe gesture so CSS scroll-snap players ALWAYS advance
          viewModel.onBatchStatusUpdate(
            "Swiping next ${targetPlatform.label} reel (${after.batchCapturedCount} / $targetCount)…"
          )
          wv.evaluateJavascript("window.__gvBatchScrolling = true;", null)
          dispatchNativeVerticalSwipe(wv)
        } else if (added > 0) {
          emptyRounds = 0
        }

        if (emptyRounds >= 10) {
          viewModel.onBatchReelsCaptured(
            platform = targetPlatform,
            items = emptyList(),
            isFinalAttempt = true,
            isLoginWall = sweep.isLoginWall,
          )
          return@LaunchedEffect
        }

        delay(1250L)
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
        !uiState.isBatchOverlayVisible &&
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
          onStartOrCancelBatchDownload = {
            focusManager.clearFocus()
            keyboardController?.hide()
            val cur = viewModel.uiState.value
            val startingNew =
              cur.batchTargetCount <= 0 &&
                cur.batchLoginWallPlatform == null &&
                !cur.batchCompletedHold
            val needsLegacyStorage =
              startingNew &&
                Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                ContextCompat.checkSelfPermission(
                  context,
                  Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ) != PackageManager.PERMISSION_GRANTED
            if (needsLegacyStorage) {
              legacyStoragePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
              viewModel.onStartOrCancelBatchDownload()
            }
          },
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
              val extractedVideo = cleaned?.optString("videoUrl").orEmpty().ifBlank { null }
              val videoUrl =
                extractedVideo ?: MediaSniffer.getRecentVideos(uiState.activePlatform, limit = 3).firstOrNull()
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
        upgradingRecordIds = upgradingRecordIds,
        onDownloadOffline = viewModel::onDownloadOfflineForSavedReel,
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

    BatchDownloadOverlay(
      visible = uiState.isBatchOverlayVisible,
      platformLabel = (uiState.batchLoginWallPlatform ?: uiState.batchPlatform ?: uiState.activePlatform).label,
      capturedCount = uiState.batchCapturedCount,
      targetCount = uiState.batchTargetCount.coerceAtLeast(1),
      statusMessage = uiState.batchStatusMessage,
      isLoginWall = uiState.batchLoginWallPlatform != null,
      isCompleted = uiState.batchCompletedHold,
      onCancelOrDismiss = viewModel::onStartOrCancelBatchDownload,
      modifier = Modifier.fillMaxSize(),
    )

    InitialSplashOverlay(
      visible = uiState.isInitialLoading,
      progress = uiState.loadProgress,
      modifier = Modifier.fillMaxSize(),
    )
  }
}
