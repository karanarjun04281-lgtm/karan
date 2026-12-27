package com.example.webview

import android.net.Uri
import android.webkit.CookieManager

object InstagramWebConfig {
  const val HOME_URL = "https://www.instagram.com/"

  // Desktop-free Chrome Mobile Android User-Agent without "; wv" token so Instagram
  // serves the full modern mobile web experience (Reels, Stories, DMs, Login/Signup)
  // without nagging as an embedded WebView.
  const val MOBILE_CHROME_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
      "(KHTML, like Gecko) Chrome/131.0.6778.200 Mobile Safari/537.36"

  private val internalHostSuffixes =
    listOf(
      "instagram.com",
      "cdninstagram.com",
      "ig.me",
      "facebook.com",
      "fb.com",
      "fbcdn.net",
      "fbsbx.com",
      "threads.net",
      "accounts.google.com",
      "appleid.apple.com",
    )

  private val blockedSchemes =
    setOf("intent", "instagram", "fb", "fbapi", "fb-messenger", "market", "itms-apps")

  private val blockedStoreHosts =
    setOf("play.google.com", "apps.apple.com", "itunes.apple.com", "instagram.onelink.me")

  sealed class UrlAction {
    data object AllowInWebView : UrlAction()

    data class LoadRedirectUrl(val url: String) : UrlAction()

    data object BlockAppPrompt : UrlAction()

    data class OpenExternalBrowser(val url: String) : UrlAction()
  }

  fun resolveUrlAction(rawUrl: String): UrlAction {
    val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return UrlAction.BlockAppPrompt
    val scheme = uri.scheme?.lowercase().orEmpty()
    val host = uri.host?.lowercase().orEmpty()

    if (scheme == "intent") {
      val fallback = extractIntentFallbackUrl(rawUrl)
      return if (fallback != null && isInternalHost(Uri.parse(fallback).host?.lowercase().orEmpty())) {
        UrlAction.LoadRedirectUrl(fallback)
      } else {
        UrlAction.BlockAppPrompt
      }
    }

    if (scheme in blockedSchemes) {
      return UrlAction.BlockAppPrompt
    }

    if (host in blockedStoreHosts) {
      return UrlAction.BlockAppPrompt
    }

    if (scheme != "http" && scheme != "https") {
      return UrlAction.OpenExternalBrowser(rawUrl)
    }

    // Handle Instagram's external link wrapper (l.instagram.com/?u=...)
    if (host == "l.instagram.com" || host == "lm.instagram.com") {
      val target = uri.getQueryParameter("u")
      if (!target.isNullOrBlank()) {
        val targetHost = runCatching { Uri.parse(target).host?.lowercase().orEmpty() }.getOrDefault("")
        if (targetHost in blockedStoreHosts) {
          return UrlAction.BlockAppPrompt
        }
        if (!isInternalHost(targetHost)) {
          return UrlAction.OpenExternalBrowser(target)
        }
      }
      return UrlAction.AllowInWebView
    }

    return if (isInternalHost(host)) {
      UrlAction.AllowInWebView
    } else {
      UrlAction.OpenExternalBrowser(rawUrl)
    }
  }

  private fun isInternalHost(host: String): Boolean {
    if (host.isEmpty()) return false
    return internalHostSuffixes.any { suffix -> host == suffix || host.endsWith(".$suffix") }
  }

  private fun extractIntentFallbackUrl(intentUrl: String): String? {
    val marker = "S.browser_fallback_url="
    val start = intentUrl.indexOf(marker)
    if (start == -1) return null
    val valueStart = start + marker.length
    val end = intentUrl.indexOf(';', valueStart).let { if (it == -1) intentUrl.length else it }
    val encoded = intentUrl.substring(valueStart, end)
    return runCatching { Uri.decode(encoded) }.getOrNull()
  }

  fun flushCookiesSafely() {
    runCatching { CookieManager.getInstance().flush() }
  }

  // Lightweight, non-blocking CSS + MutationObserver script:
  // 1. Ensures viewport-fit=cover & smooth vertical touch scrolling for Reels.
  // 2. Hides "Open app" / "Open Instagram" / Play Store banners and deep-link buttons
  //    without touching login forms, dialogs, or scroll/touch handlers.
  val ENHANCEMENT_JS: String =
    """
    (function() {
      if (window.__gramViewStyleInjected && window.__gramViewReelTracker) {
        return;
      }
      if (!window.__gramViewStyleInjected) {
        window.__gramViewStyleInjected = true;
        try {
          var meta = document.querySelector('meta[name="viewport"]');
          if (meta) {
            var content = meta.getAttribute('content') || '';
            if (content.indexOf('width=') === -1) {
              content = 'width=device-width, initial-scale=1.0' + (content ? ', ' + content : '');
            }
            if (content.indexOf('viewport-fit=cover') === -1) {
              content = content + ', viewport-fit=cover';
            }
            meta.setAttribute('content', content);
          }
        } catch (e) {}

        try {
          var styleId = 'gramview-smooth-style';
          if (!document.getElementById(styleId)) {
            var style = document.createElement('style');
            style.id = styleId;
            style.textContent = [
              'html, body { overscroll-behavior-y: contain !important; -webkit-overflow-scrolling: touch !important; }',
              'a[href^="intent:"], a[href^="instagram:"], a[href*="play.google.com/store/apps"], a[href*="apps.apple.com"], a[href*="itunes.apple.com"], a[href*="instagram.onelink.me"], a[href*="onelink.me"], [aria-label*="Open app" i], [aria-label*="Open in app" i], [aria-label*="Open the app" i], [aria-label*="Use the app" i], [aria-label*="Get the app" i] { display: none !important; visibility: hidden !important; height: 0 !important; max-height: 0 !important; opacity: 0 !important; pointer-events: none !important; }',
              '.gv-reels-dark, .gv-reels-dark body { background-color: #000000 !important; }',
              '.gv-reels-snap-container { scroll-snap-type: y mandatory !important; overscroll-behavior-y: contain !important; -webkit-overflow-scrolling: touch !important; }',
              '.gv-reels-snap-container > * { scroll-snap-align: start !important; scroll-snap-stop: always !important; }'
            ].join('\n');
            (document.head || document.documentElement).appendChild(style);
          }
        } catch (e) {}
      }

      var exactPromptTexts = {
        'open app': true,
        'open the app': true,
        'open in app': true,
        'open in the app': true,
        'open instagram': true,
        'use app': true,
        'use the app': true,
        'get app': true,
        'get the app': true,
        'download app': true,
        'download the app': true,
        'install app': true,
        'install the app': true,
        'download instagram': true,
        'get instagram': true,
        'install instagram': true,
        'use the instagram app': true,
        'get the instagram app': true,
        'switch to app': true,
        'switch to the app': true,
        'continue in app': true,
        'continue in the app': true,
        'view in app': true,
        'watch in app': true,
        'get it on google play': true,
        'download on the app store': true
      };

      var igPromoRegex = /\b(open|get|download|install|use|switch to|continue in|watch in|view in|try)\s+(the\s+|in\s+|in the\s+)?(app|instagram app|mobile app)\b|\bdownload instagram\b|\bget instagram\b|\binstall instagram\b|\bget it on google play\b|\bdownload on the app store\b|\bfaster in the app\b|\bfull experience in the app\b/i;

      function hidePromptContainer(el) {
        if (!el || el.dataset.gvHidden === '1') return;
        if (el.closest('form') || el.closest('[role="tablist"]')) return;
        if (el.closest('main') && el.closest('article')) {
          el.style.setProperty('display', 'none', 'important');
          el.dataset.gvHidden = '1';
          return;
        }
        var target = el;
        var current = el.parentElement;
        for (var i = 0; i < 4 && current && current !== document.body; i++) {
          var tag = (current.tagName || '').toLowerCase();
          var role = (current.getAttribute && current.getAttribute('role')) || '';
          if (tag === 'nav' || tag === 'header' || tag === 'footer' || tag === 'main' ||
              role === 'navigation' || role === 'banner' || role === 'tablist') {
            break;
          }
          if (current.querySelector && current.querySelector('input, textarea, video, main')) {
            break;
          }
          if (current.querySelectorAll('a, button, [role="button"]').length > 3) {
            break;
          }
          var rect = current.getBoundingClientRect();
          var textLen = (current.textContent || '').trim().length;
          if (rect.height > 0 && rect.height <= 120 && textLen <= 130) {
            target = current;
            current = current.parentElement;
          } else {
            break;
          }
        }
        if (target.querySelector && target.querySelector('input, textarea, video')) return;
        target.style.setProperty('display', 'none', 'important');
        target.style.setProperty('visibility', 'hidden', 'important');
        target.style.setProperty('height', '0px', 'important');
        target.style.setProperty('margin', '0px', 'important');
        target.style.setProperty('padding', '0px', 'important');
        target.style.setProperty('pointer-events', 'none', 'important');
        target.dataset.gvHidden = '1';
      }

      var lastHideScanAt = 0;
      var activeScrollingUntil = 0;
      var snapTimer = null;
      var lastSnapContainer = null;

      function markScrollBusy() {
        activeScrollingUntil = Date.now() + 700;
      }

      function applyReelsSnapLock() {
        try {
          var p = (window.location && window.location.pathname) || '';
          var onReels = p.indexOf('/reels') !== -1 || p.indexOf('/reel/') !== -1;
          if (onReels) {
            if (!document.documentElement.classList.contains('gv-reels-dark')) {
              document.documentElement.classList.add('gv-reels-dark');
            }
          } else {
            document.documentElement.classList.remove('gv-reels-dark');
            if (lastSnapContainer) {
              lastSnapContainer.classList.remove('gv-reels-snap-container');
              lastSnapContainer = null;
            }
            return;
          }

          var videos = document.querySelectorAll('video');
          for (var j = 0; j < videos.length; j++) {
            var vid = videos[j];
            if (!vid.hasAttribute('playsinline')) {
              vid.setAttribute('playsinline', '');
              vid.setAttribute('webkit-playsinline', '');
            }
          }

          // Locate the real vertical scroll container holding the Reels feed and enforce 1-swipe 1-reel snap!
          if (videos.length > 0 && (!lastSnapContainer || !document.body.contains(lastSnapContainer))) {
            var vh = window.innerHeight || 720;
            var el = videos[0].parentElement;
            while (el && el !== document.body && el !== document.documentElement) {
              var cs = window.getComputedStyle ? window.getComputedStyle(el) : null;
              var scrollable = el.scrollHeight > el.clientHeight + 120 &&
                el.clientHeight >= vh * 0.6 &&
                (!cs || cs.overflowY === 'auto' || cs.overflowY === 'scroll' || cs.overflowY === 'overlay');
              if (scrollable) {
                el.classList.add('gv-reels-snap-container');
                lastSnapContainer = el;
                break;
              }
              el = el.parentElement;
            }
          }
        } catch (e) {}
      }

      if (!window.__gvPerfScrollHook) {
        window.__gvPerfScrollHook = true;
        window.addEventListener('touchmove', markScrollBusy, { passive: true, capture: true });
        window.addEventListener('scroll', markScrollBusy, { passive: true, capture: true });
        // Guarantee crisp single-Reel alignment after user lifts finger (no half-and-half stops!)
        window.addEventListener('touchend', function() {
          if (snapTimer) clearTimeout(snapTimer);
          snapTimer = setTimeout(function() {
            try {
              var p = (window.location && window.location.pathname) || '';
              if (p.indexOf('/reels') === -1 && p.indexOf('/reel/') === -1) return;
              var videos = document.querySelectorAll('video');
              var vh = window.innerHeight || 720;
              var best = null;
              var bestOv = 0;
              for (var i = 0; i < videos.length; i++) {
                var r = videos[i].getBoundingClientRect();
                var ov = Math.min(r.bottom, vh) - Math.max(r.top, 0);
                if (ov > bestOv) { bestOv = ov; best = videos[i]; }
              }
              if (best && bestOv > vh * 0.25 && bestOv < vh * 0.72) {
                var card = best.parentElement;
                while (card && card !== document.body && card.getBoundingClientRect().height < vh * 0.7) {
                  card = card.parentElement;
                }
                if (card && card !== document.body && typeof card.scrollIntoView === 'function') {
                  card.scrollIntoView({ behavior: 'smooth', block: 'start' });
                }
              }
            } catch (e) {}
          }, 420);
        }, { passive: true, capture: true });
      }

      window.__gramViewHideAppPrompts = function() {
        try {
          applyReelsSnapLock();
          var now = Date.now();
          if (now < activeScrollingUntil || now - lastHideScanAt < 1000) return;
          lastHideScanAt = now;

          var storeLinks = document.querySelectorAll('a[href^="intent:"], a[href^="instagram:"], a[href*="play.google.com/store/apps"], a[href*="apps.apple.com"], a[href*="itunes.apple.com"], a[href*="instagram.onelink.me"], a[href*="onelink.me"]');
          for (var s = 0; s < storeLinks.length; s++) {
            hidePromptContainer(storeLinks[s]);
          }
          var dialogs = document.querySelectorAll('[role="dialog"]');
          for (var d = 0; d < dialogs.length; d++) {
            var dlg = dialogs[d];
            if (dlg.dataset.gvHidden === '1') continue;
            if (dlg.querySelector && dlg.querySelector('input, textarea, video')) continue;
            var dText = (dlg.textContent || '').replace(/\s+/g, ' ').trim();
            if (dText.length > 0 && dText.length <= 240 && igPromoRegex.test(dText)) {
              var dl = dText.toLowerCase();
              if (dl.indexOf('log in') === -1 && dl.indexOf('sign in') === -1 && dl.indexOf('password') === -1) {
                dlg.style.setProperty('display', 'none', 'important');
                dlg.dataset.gvHidden = '1';
              }
            }
          }
          var candidates = document.querySelectorAll('a, button, [role="button"], [role="link"]');
          for (var i = 0; i < candidates.length; i++) {
            var el = candidates[i];
            if (el.dataset.gvHidden === '1') continue;
            var raw = (el.textContent || '').replace(/\s+/g, ' ').trim();
            if (raw.length === 0 || raw.length > 75) continue;
            var text = raw.toLowerCase();
            if (exactPromptTexts[text] || igPromoRegex.test(raw)) {
              hidePromptContainer(el);
            }
          }
        } catch (e) {}
      };

      window.__gramViewHideAppPrompts();

      if (!window.__gramViewObserverInstalled && document.body) {
        window.__gramViewObserverInstalled = true;
        var timer = null;
        var observer = new MutationObserver(function() {
          if (timer) return;
          timer = setTimeout(function() {
            timer = null;
            window.__gramViewHideAppPrompts();
          }, 700);
        });
        observer.observe(document.body, { childList: true, subtree: true });
      }

      // Scroll-based Reel-only star tracker: awards strictly +1 Star ONLY when the user
      // scrolls to a new Reel on /reels/ or /reel/. Never awards on Home feed, Explore,
      // Profile, DMs, or while idle.
      if (!window.__gramViewReelTracker) {
        window.__gramViewReelTracker = true;
        var vidSeq = 0;
        var rewardedKeys = Object.create(null);
        var rewardedCount = 0;
        var lastActiveKey = null;
        var wasOnReelsRoute = false;
        var lastUserScrollAt = 0;
        var settleTimer = null;
        var touchStartY = null;
        var lastTouchY = null;
        var pointerDown = false;
        var lastPointerY = null;
        var lastAwardAt = 0;

        function isReelsPath() {
          var path = (window.location && window.location.pathname) || '';
          return path.indexOf('/reels') !== -1 || path.indexOf('/reel/') !== -1;
        }

        function hasRecentUserScroll() {
          return lastUserScrollAt > 0 && (Date.now() - lastUserScrollAt) <= 8000;
        }

        function awardOneReelStar(key) {
          if (window.__gvBatchScrolling) return false;
          var now = Date.now();
          if (!hasRecentUserScroll() || now - lastAwardAt < 450) return false;
          lastAwardAt = now;
          if (window.GramViewBridge && window.GramViewBridge.onReelWatchTick) {
            window.GramViewBridge.onReelWatchTick(5, key);
          }
          return true;
        }

        function scheduleReelCheck() {
          if (settleTimer) clearTimeout(settleTimer);
          settleTimer = setTimeout(evaluateCenteredReel, 120);
          setTimeout(evaluateCenteredReel, 420);
          setTimeout(evaluateCenteredReel, 850);
          setTimeout(evaluateCenteredReel, 1400);
        }

        function markReelUserScrolled() {
          if (window.__gvBatchScrolling) return;
          if (!isReelsPath()) {
            lastUserScrollAt = 0;
            return;
          }
          lastUserScrollAt = Date.now();
          scheduleReelCheck();
        }

        window.addEventListener('scroll', markReelUserScrolled, { passive: true, capture: true });
        window.addEventListener('scrollend', function() {
          if (isReelsPath()) scheduleReelCheck();
        }, { passive: true, capture: true });
        window.addEventListener('wheel', function(e) {
          var dy = e && typeof e.deltaY === 'number' ? Math.abs(e.deltaY) : 60;
          if (dy > 5) markReelUserScrolled();
        }, { passive: true, capture: true });

        window.addEventListener('touchstart', function(e) {
          if (e.touches && e.touches.length > 0) {
            touchStartY = e.touches[0].clientY;
            lastTouchY = touchStartY;
          }
        }, { passive: true, capture: true });

        window.addEventListener('touchmove', function(e) {
          if (e.touches && e.touches.length > 0) {
            var y = e.touches[0].clientY;
            var step = lastTouchY !== null ? Math.abs(y - lastTouchY) : 0;
            lastTouchY = y;
            if (touchStartY === null) touchStartY = y;
            if (step > 6 || Math.abs(y - touchStartY) > 14) {
              markReelUserScrolled();
            }
          }
        }, { passive: true, capture: true });

        window.addEventListener('touchend', function() {
          var moved = touchStartY !== null && lastTouchY !== null && Math.abs(lastTouchY - touchStartY) > 14;
          touchStartY = null;
          lastTouchY = null;
          if (moved && isReelsPath()) {
            lastUserScrollAt = Date.now();
            scheduleReelCheck();
          }
        }, { passive: true, capture: true });

        window.addEventListener('pointerdown', function(e) {
          pointerDown = true;
          lastPointerY = e ? e.clientY : null;
        }, { passive: true, capture: true });

        window.addEventListener('pointermove', function(e) {
          if (!pointerDown || !e) return;
          var y = e.clientY;
          var step = lastPointerY !== null ? Math.abs(y - lastPointerY) : 0;
          lastPointerY = y;
          if (step > 8) markReelUserScrolled();
        }, { passive: true, capture: true });

        window.addEventListener('pointerup', function() {
          pointerDown = false;
          lastPointerY = null;
        }, { passive: true, capture: true });

        // Hook SPA URL updates (Instagram Reels updates /reels/SHORTCODE/ via pushState/replaceState)
        try {
          var igOrigPush = history.pushState;
          if (typeof igOrigPush === 'function') {
            history.pushState = function() {
              var ret = igOrigPush.apply(this, arguments);
              scheduleReelCheck();
              return ret;
            };
          }
          var igOrigReplace = history.replaceState;
          if (typeof igOrigReplace === 'function') {
            history.replaceState = function() {
              var ret = igOrigReplace.apply(this, arguments);
              scheduleReelCheck();
              return ret;
            };
          }
        } catch (e) {}
        window.addEventListener('popstate', scheduleReelCheck, { passive: true });
        window.addEventListener('hashchange', scheduleReelCheck, { passive: true });

        function findCenteredReelVideo() {
          var videos = document.querySelectorAll('video');
          var vh = window.innerHeight || 800;
          var bestVideo = null;
          var bestOverlap = 0;

          for (var i = 0; i < videos.length; i++) {
            var v = videos[i];
            if (!v.dataset.gvVidId) {
              v.dataset.gvVidId = 'v' + (++vidSeq);
            }
            var rect = v.getBoundingClientRect();
            var visibleHeight = Math.min(rect.bottom, vh) - Math.max(rect.top, 0);
            if (visibleHeight <= 0) continue;
            var minRequired = Math.min(120, vh * 0.18);
            if (visibleHeight >= minRequired && visibleHeight > bestOverlap) {
              bestOverlap = visibleHeight;
              bestVideo = v;
            }
          }
          return bestVideo;
        }

        function resolveReelKey(video) {
          var path = (window.location && window.location.pathname) || '';
          var match = path.match(/\/reels?\/([^\/?#]+)/i);
          if (match && match[1] && match[1].toLowerCase() !== 'videos') {
            return 'reel_' + match[1];
          }
          if (!video) return null;

          var vh = window.innerHeight || 800;
          var holder = video.parentElement;
          while (holder && holder !== document.body) {
            var hRect = holder.getBoundingClientRect ? holder.getBoundingClientRect() : null;
            if (hRect && hRect.height >= vh * 0.50) break;
            holder = holder.parentElement;
          }

          // Prefer any reel permalink inside the active reel container (stable even if URL stays /reels/)
          if (holder && holder.querySelectorAll) {
            var reelLinks = holder.querySelectorAll('a[href*="/reel/"], a[href*="/reels/"]');
            for (var r = 0; r < reelLinks.length; r++) {
              var rh = reelLinks[r].getAttribute('href') || '';
              var rm = rh.match(/\/reels?\/([^\/?#]+)/i);
              if (rm && rm[1] && rm[1].toLowerCase() !== 'videos') {
                return 'reel_' + rm[1];
              }
            }
          }

          // Next prefer stable media poster/source URL (before query string) so lazy captions never double-count
          var mediaRaw = video.poster || video.currentSrc || video.src || '';
          if (mediaRaw && mediaRaw.indexOf('blob:') !== 0) {
            mediaRaw = mediaRaw.split('?')[0];
          }
          var authorHref = '';
          if (holder && holder.querySelectorAll) {
            var links = holder.querySelectorAll('a[href^="/"]');
            for (var l = 0; l < links.length; l++) {
              var href = links[l].getAttribute('href') || '';
              if (href !== '/' && href.indexOf('/reels') !== 0 && href.indexOf('/explore') !== 0) {
                authorHref = href.split('?')[0];
                break;
              }
            }
          }

          var rawKey = mediaRaw.length > 5 ? mediaRaw : authorHref;
          if (rawKey.length > 1) {
            var hash = 0;
            for (var i = 0; i < rawKey.length; i++) {
              hash = ((hash << 5) - hash) + rawKey.charCodeAt(i);
              hash |= 0;
            }
            return 'reel_item_' + Math.abs(hash);
          }
          return 'reel_node_' + (video.dataset.gvVidId || '0');
        }

        function evaluateCenteredReel() {
          try {
            var onReels = isReelsPath();
            if (!onReels) {
              wasOnReelsRoute = false;
              lastActiveKey = null;
              lastUserScrollAt = 0;
              if (window.GramViewBridge && window.GramViewBridge.onReelStateChanged) {
                window.GramViewBridge.onReelStateChanged(false);
              }
              return;
            }

            if (!wasOnReelsRoute) {
              wasOnReelsRoute = true;
              lastActiveKey = null;
            }

            var video = findCenteredReelVideo();
            var urlHasId = /\/reels?\/([^\/?#]+)/i.test((window.location && window.location.pathname) || '');
            var activePlayer = !!video || urlHasId;
            if (window.GramViewBridge && window.GramViewBridge.onReelStateChanged) {
              window.GramViewBridge.onReelStateChanged(activePlayer);
            }
            if (!activePlayer) return;

            var key = resolveReelKey(video);
            if (!key) return;

            // Establish the initial Reel when opening Reels tab without awarding until user scrolls
            if (lastActiveKey === null) {
              lastActiveKey = key;
              rewardedKeys[key] = true;
              rewardedCount++;
              return;
            }

            if (key !== lastActiveKey) {
              if (!hasRecentUserScroll()) {
                lastActiveKey = key;
                return;
              }
              if (!rewardedKeys[key]) {
                if (awardOneReelStar(key)) {
                  lastActiveKey = key;
                  if (rewardedCount > 400) {
                    rewardedKeys = Object.create(null);
                    rewardedCount = 0;
                  }
                  rewardedKeys[key] = true;
                  rewardedCount++;
                }
              } else {
                lastActiveKey = key;
              }
            }
          } catch (e) {}
        }

        setInterval(evaluateCenteredReel, 350);
      }
    })();
    """.trimIndent()
}
