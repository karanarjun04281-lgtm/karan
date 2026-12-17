package com.example

import android.os.Bundle
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import com.example.stars.ArenaPortalOverlay
import com.example.stars.ReelBarWebView
import com.example.stars.StarWinConfig
import com.example.ui.theme.GramViewTheme
import com.example.webview.ConnectionErrorOverlay
import com.example.webview.GramViewViewModel
import com.example.webview.InitialSplashOverlay
import com.example.webview.InstagramWebConfig
import com.example.webview.InstagramWebViewContainer
import com.example.webview.TopLoadProgressBar

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      GramViewTheme(darkTheme = true) {
        GramViewApp(onExitApp = { finish() })
      }
    }
  }
}

@Composable
fun GramViewApp(
  onExitApp: () -> Unit,
  viewModel: GramViewViewModel = viewModel(),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  var instagramWebViewRef by remember { mutableStateOf<WebView?>(null) }
  var reelBarWebViewRef by remember { mutableStateOf<WebView?>(null) }
  var lastBackPressMs by remember { mutableLongStateOf(0L) }

  LaunchedEffect(Unit) {
    kotlinx.coroutines.delay(2500L)
    viewModel.onFirstContentVisible()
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

  BackHandler(enabled = !uiState.showArenaPortal) {
    val wv = instagramWebViewRef
    if (wv != null && wv.canGoBack()) {
      wv.goBack()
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
        pendingBarTicks = uiState.pendingBarTicks,
        onPendingBarTicksDispatched = viewModel::onPendingBarTicksDispatched,
        onBarTickOutcome = viewModel::onBarTickOutcome,
        onEmbeddedAvailabilityChanged = viewModel::onEmbeddedBarAvailabilityChanged,
        onOpenPortal = viewModel::onOpenArenaPortal,
        onWebViewReady = { reelBarWebViewRef = it },
        modifier = Modifier.fillMaxWidth(),
      )

      Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
        InstagramWebViewContainer(
          viewModel = viewModel,
          onWebViewReady = { instagramWebViewRef = it },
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
            instagramWebViewRef?.reload()
          },
          modifier = Modifier.fillMaxSize(),
        )
      }
    }

    ArenaPortalOverlay(
      visible = uiState.showArenaPortal,
      initialUrl = uiState.arenaPortalUrl,
      pendingTicks = uiState.pendingPortalTicks,
      onPendingTicksDispatched = viewModel::onPendingTicksDispatched,
      onClose = viewModel::onCloseArenaPortal,
      modifier = Modifier.fillMaxSize(),
    )

    InitialSplashOverlay(
      visible = uiState.isInitialLoading,
      progress = uiState.loadProgress,
      modifier = Modifier.fillMaxSize(),
    )
  }
}
