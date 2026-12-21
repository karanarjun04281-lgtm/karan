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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.downloads.DownloadQualitySheet
import com.example.downloads.DownloadsScreen
import com.example.downloads.MediaLinkResolver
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
import org.json.JSONObject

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
        var src = v.currentSrc || v.src || '';
        var r = v.getBoundingClientRect();
        var area = Math.max(0, r.width) * Math.max(0, r.height);
        if (src && src.indexOf('http') === 0 && area >= bestArea) {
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

@Composable
fun GramViewApp(
  sharedUrl: String?,
  onSharedUrlConsumed: () -> Unit,
  onExitApp: () -> Unit,
  viewModel: GramViewViewModel = viewModel(),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  var activeWebViewRef by remember { mutableStateOf<WebView?>(null) }
  var reelBarWebViewRef by remember { mutableStateOf<WebView?>(null) }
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

  // Refresh live DownloadManager progress while the Downloads screen is visible
  LaunchedEffect(uiState.showDownloadsScreen) {
    while (uiState.showDownloadsScreen) {
      viewModel.refreshDownloads()
      delay(1000L)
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
      !uiState.showArenaPortal &&
        !uiState.showDownloadsScreen &&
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
        onShareClick = {
          val shareUrl = uiState.currentUrl.ifBlank { StarWinConfig.SITE_BASE_URL }
          val shareIntent =
            Intent(Intent.ACTION_SEND).apply {
              type = "text/plain"
              putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.app_name))
              putExtra(Intent.EXTRA_TEXT, shareUrl)
            }
          runCatching {
            context.startActivity(Intent.createChooser(shareIntent, "Share via"))
          }
        },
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
                        org.json.JSONTokener(rawResult).nextValue() as String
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
        onOpenFile = viewModel::onOpenDownloadRecord,
        onShareFile = viewModel::onShareDownloadRecord,
        onDeleteFile = viewModel::onDeleteDownloadRecord,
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
        onOpenInApp = viewModel::onOpenSharedMediaInApp,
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
