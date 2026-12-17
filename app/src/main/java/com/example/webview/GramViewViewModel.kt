package com.example.webview

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.stars.StarWinConfig
import com.example.stars.StarWinRewardClient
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

  private val _uiState =
    MutableStateFlow(
      GramViewUiState(
        starsCount = rewardClient.getSavedStars(),
        arenaPortalUrl = StarWinConfig.SITE_BASE_URL,
      )
    )
  val uiState: StateFlow<GramViewUiState> = _uiState.asStateFlow()

  private val _reelTickEvents = MutableSharedFlow<ReelWatchTickEvent>(extraBufferCapacity = 8)
  val reelTickEvents: SharedFlow<ReelWatchTickEvent> = _reelTickEvents.asSharedFlow()

  private var tickSeq = 0L
  private var pulseJob: Job? = null

  fun onProgressChanged(progress: Int) {
    _uiState.update { state ->
      val shouldFinishSplash = progress >= 55 || !state.isInitialLoading
      state.copy(
        loadProgress = progress.coerceIn(0, 100),
        isInitialLoading = !shouldFinishSplash,
      )
    }
  }

  fun onFirstContentVisible() {
    _uiState.update { it.copy(isInitialLoading = false) }
  }

  fun onPageStarted(url: String?) {
    _uiState.update { state ->
      state.copy(
        currentUrl = url ?: state.currentUrl,
        hasConnectionError = false,
      )
    }
  }

  fun onPageFinished(url: String?, canGoBack: Boolean) {
    _uiState.update { state ->
      state.copy(
        isInitialLoading = false,
        loadProgress = 100,
        currentUrl = url ?: state.currentUrl,
        canGoBack = canGoBack,
      )
    }
  }

  fun onNavigationStateChanged(canGoBack: Boolean, url: String?) {
    _uiState.update { state ->
      state.copy(
        canGoBack = canGoBack,
        currentUrl = url ?: state.currentUrl,
      )
    }
  }

  fun onMainFrameError() {
    _uiState.update { state ->
      state.copy(
        isInitialLoading = false,
        loadProgress = 100,
        hasConnectionError = true,
      )
    }
  }

  fun onRetryRequested() {
    _uiState.update { state ->
      state.copy(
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

  fun onReelStateChanged(isPlaying: Boolean) {
    _uiState.update { it.copy(isReelActivelyPlaying = isPlaying) }
  }

  fun onReelWatchTick(seconds: Int, reelId: String) {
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
