package com.example.stars

import android.net.Uri
import com.example.BuildConfig

object StarWinConfig {
  const val SITE_BASE_URL = "https://arenainstagram.onrender.com/"
  const val REWARD_API_URL =
    "https://ais-dev-22f75icurczutgvqnbrdzb-836806406427.asia-southeast1.run.app/api/reels/reward"
  private const val PLACEHOLDER_API_KEY = "YOUR_STARWIN_API_KEY"

  fun getConfiguredApiKey(): String {
    val apiKey = BuildConfig.STARWIN_API_KEY.trim()
    return if (apiKey.isNotEmpty() && apiKey != PLACEHOLDER_API_KEY) apiKey else ""
  }

  fun buildReelBarUrl(): String {
    val apiKey = getConfiguredApiKey()
    val builder = Uri.parse(SITE_BASE_URL).buildUpon().appendQueryParameter("mode", "reel-bar")
    if (apiKey.isNotEmpty()) {
      builder.appendQueryParameter("apiKey", apiKey)
    }
    return builder.build().toString()
  }

  fun buildReelWatchTickScript(
    seconds: Int,
    reelId: String,
    eventId: String = "ev_${System.currentTimeMillis()}_${(1000..9999).random()}",
    reportToHostBridge: Boolean = false,
  ): String {
    val escapedReelId =
      reelId.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "")
    val escapedEventId =
      eventId.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "")
    return """
      (function() {
        try {
          var eventId = '$escapedEventId';
          window.__gvDispatchedEvents = window.__gvDispatchedEvents || Object.create(null);
          if (window.__gvDispatchedEvents[eventId]) return;
          window.__gvDispatchedEvents[eventId] = true;

          var beforeStorage = '';
          var beforeText = '';
          try {
            beforeStorage = JSON.stringify(window.localStorage || {});
            beforeText = (document.body && document.body.innerText) || '';
          } catch (e) {}

          var hasJsApi = !!(window.StarWinReels && typeof window.StarWinReels.trackWatchSeconds === 'function');
          var payload = {
            type: 'REEL_WATCH_TICK',
            seconds: $seconds,
            watchSeconds: $seconds,
            stars: 1,
            delta: 1,
            amount: 1,
            reelId: '$escapedReelId',
            eventId: eventId
          };
          if (hasJsApi) {
            window.StarWinReels.trackWatchSeconds($seconds, '$escapedReelId');
          } else if (window.StarWinArena && typeof window.StarWinArena.addStars === 'function') {
            window.StarWinArena.addStars(1, '$escapedReelId');
          } else {
            window.postMessage(payload, '*');
          }

          if ($reportToHostBridge && window.StarWinHostBridge && window.StarWinHostBridge.onBarTickOutcome) {
            setTimeout(function() {
              var synced = false;
              try {
                var afterStorage = JSON.stringify(window.localStorage || {});
                if (afterStorage !== beforeStorage) {
                  synced = true;
                } else {
                  var afterText = (document.body && document.body.innerText) || '';
                  var beforeNums = (beforeText.match(/\d+/g) || []).map(Number);
                  var afterNums = (afterText.match(/\d+/g) || []).map(Number);
                  if (afterNums.length > 0 && beforeNums.length === afterNums.length) {
                    for (var i = 0; i < afterNums.length; i++) {
                      if (afterNums[i] > beforeNums[i]) {
                        synced = true;
                        break;
                      }
                    }
                  }
                }
              } catch (err) {}
              window.StarWinHostBridge.onBarTickOutcome(eventId, synced);
            }, 320);
          }
        } catch (e) {}
      })();
    """.trimIndent()
  }

  fun buildBatchReelWatchTickScript(ticks: List<Triple<Int, String, String>>): String {
    val entriesJs =
      ticks.joinToString(",") { (seconds, reelId, eventId) ->
        val safeReel = reelId.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "")
        val safeEvent = eventId.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "")
        "{seconds:$seconds,reelId:'$safeReel',eventId:'$safeEvent'}"
      }
    return """
      (function() {
        var ticks = [$entriesJs];
        if (!ticks.length) return;

        function dispatchAllStaggered() {
          window.__gvDispatchedEvents = window.__gvDispatchedEvents || Object.create(null);
          ticks.forEach(function(item, idx) {
            setTimeout(function() {
              try {
                if (window.__gvDispatchedEvents[item.eventId]) return;
                window.__gvDispatchedEvents[item.eventId] = true;
                var payload = {
                  type: 'REEL_WATCH_TICK',
                  seconds: item.seconds,
                  watchSeconds: item.seconds,
                  stars: 1,
                  delta: 1,
                  amount: 1,
                  reelId: item.reelId,
                  eventId: item.eventId
                };
                if (window.StarWinReels && typeof window.StarWinReels.trackWatchSeconds === 'function') {
                  window.StarWinReels.trackWatchSeconds(item.seconds, item.reelId);
                } else if (window.StarWinArena && typeof window.StarWinArena.addStars === 'function') {
                  window.StarWinArena.addStars(1, item.reelId);
                } else {
                  window.postMessage(payload, '*');
                }
              } catch (e) {}
            }, idx * 120);
          });
        }

        var attempts = 0;
        function waitForMount() {
          var appRoot = document.getElementById('root') || document.getElementById('app') || document.body;
          var ready = appRoot && (appRoot.innerText || '').trim().length > 0;
          if (ready || attempts >= 25) {
            setTimeout(dispatchAllStaggered, 350);
          } else {
            attempts += 1;
            setTimeout(waitForMount, 150);
          }
        }
        waitForMount();
      })();
    """.trimIndent()
  }
}
