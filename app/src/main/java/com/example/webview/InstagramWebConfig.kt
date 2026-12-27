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
              '.gv-reels-dark, .gv-reels-dark body { background-color: #000000 !important; overscroll-behavior-y: contain !important; }',
              '.gv-reels-snap-container { scroll-snap-type: y mandatory !important; overscroll-behavior-y: contain !important; -webkit-overflow-scrolling: touch !important; }',
              '.gv-reels-snap-container.gv-reels-dragging { scroll-snap-type: none !important; }',
              '.gv-reel-card { scroll-snap-align: start !important; scroll-snap-stop: always !important; scroll-margin-top: 0px !important; background-color: #000000 !important; box-sizing: border-box !important; }'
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
      var lastSnapContainer = null;

      function markScrollBusy() {
        activeScrollingUntil = Date.now() + 700;
      }

      function isOnReelsRoute() {
        var p = (window.location && window.location.pathname) || '';
        return p.indexOf('/reels') !== -1 || p.indexOf('/reel/') !== -1;
      }

      function isDocScroller(el) {
        return !el || el === document.body || el === document.documentElement || el === document.scrollingElement;
      }

      function getContainerScrollTop(container) {
        if (isDocScroller(container)) {
          return window.pageYOffset || document.documentElement.scrollTop || (document.body ? document.body.scrollTop : 0) || 0;
        }
        return container.scrollTop || 0;
      }

      function setContainerScrollTopInstant(container, top) {
        var safeTop = Math.max(0, Math.round(top));
        if (isDocScroller(container)) {
          window.scrollTo(0, safeTop);
        } else {
          container.scrollTop = safeTop;
        }
      }

      function getContainerTopInViewport(container) {
        if (isDocScroller(container)) return 0;
        return container.getBoundingClientRect().top || 0;
      }

      function getContainerVisibleHeight(container) {
        if (isDocScroller(container)) return window.innerHeight || document.documentElement.clientHeight || 720;
        return container.clientHeight || window.innerHeight || 720;
      }

      function getCardOffsetInContainer(card, container) {
        var cur = getContainerScrollTop(container);
        var cardRect = card.getBoundingClientRect();
        var contTop = getContainerTopInViewport(container);
        return Math.max(0, Math.round(cur + (cardRect.top - contTop)));
      }

      function getFeedVideos() {
        var all = document.querySelectorAll('video');
        var vw = window.innerWidth || 360;
        var out = [];
        for (var i = 0; i < all.length; i++) {
          var v = all[i];
          var r = v.getBoundingClientRect();
          if (r.width >= Math.min(180, vw * 0.42) && r.height >= 120) {
            out.push(v);
          }
        }
        return out;
      }

      function findReelsScrollContainer(videos) {
        var vh = window.innerHeight || 720;
        if (videos && videos.length > 0) {
          var el = videos[0].parentElement;
          while (el && el !== document.body && el !== document.documentElement) {
            var cs = window.getComputedStyle ? window.getComputedStyle(el) : null;
            var oy = cs ? cs.overflowY : '';
            var isScrollable = (oy === 'auto' || oy === 'scroll' || oy === 'overlay') &&
              el.scrollHeight > el.clientHeight + 80 &&
              el.clientHeight >= vh * 0.50;
            if (isScrollable) {
              return el;
            }
            el = el.parentElement;
          }
        }
        return document.scrollingElement || document.documentElement || document.body;
      }

      function findBottomNavHeight() {
        var vh = window.innerHeight || 720;
        var navs = document.querySelectorAll('nav, [role="tablist"]');
        var maxH = 0;
        for (var i = 0; i < navs.length; i++) {
          var el = navs[i];
          var r = el.getBoundingClientRect();
          if (r.height >= 36 && r.height <= 96 && r.bottom >= vh - 8 && r.top > vh * 0.72) {
            var cs = window.getComputedStyle ? window.getComputedStyle(el) : null;
            var pos = cs ? cs.position : '';
            if (pos === 'fixed' || pos === 'sticky' || (el.parentElement && window.getComputedStyle(el.parentElement).position === 'fixed')) {
              if (r.height > maxH) maxH = r.height;
            }
          }
        }
        return maxH;
      }

      function findReelCards(container, videos) {
        var cards = [];
        var seen = [];
        for (var i = 0; i < videos.length; i++) {
          var v = videos[i];
          var node = v.parentElement || v;
          var best = node;
          while (node && node !== container && node !== document.body && node !== document.documentElement) {
            var vidsInside = node.querySelectorAll ? node.querySelectorAll('video').length : 0;
            if (vidsInside > 1) break;
            best = node;
            node = node.parentElement;
          }
          if (seen.indexOf(best) === -1) {
            seen.push(best);
            cards.push(best);
          }
        }
        cards.sort(function(a, b) {
          return a.getBoundingClientRect().top - b.getBoundingClientRect().top;
        });
        return cards;
      }

      function discoverReelsFeed() {
        var videos = getFeedVideos();
        if (videos.length === 0) return null;
        var container = findReelsScrollContainer(videos);
        var cards = findReelCards(container, videos);
        if (cards.length === 0) return null;
        return { container: container, cards: cards, videos: videos };
      }

      function isInsideInteractiveOverlay(target, container) {
        if (!target || !target.closest) return false;
        if (target.closest('[role="dialog"], [aria-modal="true"], [contenteditable="true"], input, textarea, select')) {
          return true;
        }
        // Respect inner scrollable areas (e.g., comment drawers or expanded captions)
        var el = target;
        while (el && el !== container && el !== document.body && el !== document.documentElement) {
          var cs = window.getComputedStyle ? window.getComputedStyle(el) : null;
          if (cs && (cs.overflowY === 'auto' || cs.overflowY === 'scroll') && el.scrollHeight > el.clientHeight + 24) {
            return true;
          }
          el = el.parentElement;
        }
        return false;
      }

      function applyReelsSnapLock() {
        try {
          if (!isOnReelsRoute()) {
            document.documentElement.classList.remove('gv-reels-dark');
            if (lastSnapContainer) {
              lastSnapContainer.classList.remove('gv-reels-snap-container');
              lastSnapContainer = null;
            }
            return;
          }

          if (!document.documentElement.classList.contains('gv-reels-dark')) {
            document.documentElement.classList.add('gv-reels-dark');
          }

          var allVideos = document.querySelectorAll('video');
          for (var j = 0; j < allVideos.length; j++) {
            var vid = allVideos[j];
            if (!vid.hasAttribute('playsinline')) {
              vid.setAttribute('playsinline', '');
              vid.setAttribute('webkit-playsinline', '');
            }
          }

          var feed = discoverReelsFeed();
          if (!feed) return;
          var container = feed.container;
          var cards = feed.cards;

          if (lastSnapContainer !== container) {
            if (lastSnapContainer) {
              lastSnapContainer.classList.remove('gv-reels-snap-container');
            }
            if (container && container.classList) {
              container.classList.add('gv-reels-snap-container');
            }
            lastSnapContainer = container;
          }

          var ch = getContainerVisibleHeight(container);
          var navH = isDocScroller(container) ? findBottomNavHeight() : 0;
          var slotH = Math.max(360, Math.round(ch - navH));
          for (var k = 0; k < cards.length; k++) {
            var card = cards[k];
            if (!card.classList.contains('gv-reel-card')) {
              card.classList.add('gv-reel-card');
            }
            // Only expand cards that are noticeably shorter than the viewport so the next Reel never peeks underneath
            var cHeight = card.getBoundingClientRect().height;
            if (cHeight > 80 && cHeight < slotH * 0.90 && card.dataset.gvSizedH !== String(slotH)) {
              card.style.setProperty('min-height', slotH + 'px', 'important');
              card.dataset.gvSizedH = String(slotH);
            }
          }
        } catch (e) {}
      }

      function getActiveCardIndex(container, cards) {
        var contTop = getContainerTopInViewport(container);
        var ch = getContainerVisibleHeight(container);
        var contBottom = contTop + ch;
        var bestIdx = 0;
        var bestScore = -1;
        for (var i = 0; i < cards.length; i++) {
          var r = cards[i].getBoundingClientRect();
          var overlap = Math.min(r.bottom, contBottom) - Math.max(r.top, contTop);
          if (overlap > bestScore) {
            bestScore = overlap;
            bestIdx = i;
          }
        }
        return bestIdx;
      }

      function syncPlaybackForCard(activeCard, cards) {
        try {
          for (var i = 0; i < cards.length; i++) {
            var vids = cards[i].querySelectorAll ? cards[i].querySelectorAll('video') : [];
            for (var j = 0; j < vids.length; j++) {
              var v = vids[j];
              if (cards[i] === activeCard) {
                if (v.paused && typeof v.play === 'function') {
                  var p = v.play();
                  if (p && typeof p.catch === 'function') p.catch(function() {});
                }
              } else {
                if (!v.paused && typeof v.pause === 'function') {
                  v.pause();
                }
              }
            }
          }
        } catch (e) {}
      }

      var isPagerAnimating = false;
      var pagerAnimTimer = null;
      var pagerFixTimer = null;
      var settleAlignTimer = null;
      var wheelGateUntil = 0;

      function snapToReelIndex(container, cards, targetIdx, smooth) {
        if (!container || !cards || cards.length === 0) return;
        var clamped = Math.max(0, Math.min(cards.length - 1, targetIdx));
        var card = cards[clamped];
        var targetTop = getCardOffsetInContainer(card, container);

        isPagerAnimating = true;
        markScrollBusy();
        if (pagerAnimTimer) clearTimeout(pagerAnimTimer);
        if (pagerFixTimer) clearTimeout(pagerFixTimer);

        try {
          if (isDocScroller(container)) {
            window.scrollTo({ top: targetTop, behavior: smooth ? 'smooth' : 'auto' });
          } else if (typeof container.scrollTo === 'function') {
            container.scrollTo({ top: targetTop, behavior: smooth ? 'smooth' : 'auto' });
          } else {
            container.scrollTop = targetTop;
          }
        } catch (err) {
          setContainerScrollTopInstant(container, targetTop);
        }

        // Exact pixel alignment safeguard in case smooth scroll stops slightly off target
        pagerFixTimer = setTimeout(function() {
          try {
            var currentTop = getContainerScrollTop(container);
            var exactTarget = document.body.contains(card) ? getCardOffsetInContainer(card, container) : targetTop;
            if (Math.abs(currentTop - exactTarget) > 6) {
              setContainerScrollTopInstant(container, exactTarget);
            }
            syncPlaybackForCard(card, cards);
          } catch (e) {}
        }, smooth ? 400 : 60);

        pagerAnimTimer = setTimeout(function() {
          isPagerAnimating = false;
        }, smooth ? 460 : 120);
      }

      function scheduleSettleAlign() {
        if (window.__gvBatchScrolling || isPagerAnimating || !isOnReelsRoute()) return;
        if (settleAlignTimer) clearTimeout(settleAlignTimer);
        settleAlignTimer = setTimeout(function() {
          if (window.__gvBatchScrolling || isPagerAnimating || touchState.active || mouseState.active || !isOnReelsRoute()) return;
          var feed = discoverReelsFeed();
          if (!feed || feed.cards.length === 0) return;
          var idx = getActiveCardIndex(feed.container, feed.cards);
          var card = feed.cards[idx];
          var contTop = getContainerTopInViewport(feed.container);
          var delta = card.getBoundingClientRect().top - contTop;
          // Never allow two Reels to rest half-and-half
          if (Math.abs(delta) > 10) {
            snapToReelIndex(feed.container, feed.cards, idx, true);
          }
        }, 180);
      }

      var touchState = {
        active: false,
        locked: false,
        rejected: false,
        startX: 0,
        startY: 0,
        lastY: 0,
        startTime: 0,
        startScrollTop: 0,
        startIdx: 0,
        slotH: 640,
        feed: null
      };

      var mouseState = {
        active: false,
        locked: false,
        startX: 0,
        startY: 0,
        lastY: 0,
        startTime: 0,
        startScrollTop: 0,
        startIdx: 0,
        slotH: 640,
        feed: null
      };

      if (!window.__gvPerfScrollHook) {
        window.__gvPerfScrollHook = true;
        window.addEventListener('touchmove', markScrollBusy, { passive: true, capture: true });
        window.addEventListener('scroll', function() {
          markScrollBusy();
          scheduleSettleAlign();
        }, { passive: true, capture: true });
        window.addEventListener('scrollend', scheduleSettleAlign, { passive: true, capture: true });

        // 1-Swipe = 1-Full-Screen-Reel Touch Controller (prevents runaway multi-Reel flings!)
        window.addEventListener('touchstart', function(e) {
          touchState.active = false;
          touchState.locked = false;
          touchState.rejected = false;
          touchState.feed = null;
          if (window.__gvBatchScrolling || !isOnReelsRoute()) return;
          if (!e.touches || e.touches.length !== 1) return;
          var feed = discoverReelsFeed();
          if (!feed || feed.cards.length < 2) return;
          if (isInsideInteractiveOverlay(e.target, feed.container)) return;
          applyReelsSnapLock();
          var t = e.touches[0];
          touchState.active = true;
          touchState.startX = t.clientX;
          touchState.startY = t.clientY;
          touchState.lastY = t.clientY;
          touchState.startTime = Date.now();
          touchState.feed = feed;
          touchState.startScrollTop = getContainerScrollTop(feed.container);
          touchState.startIdx = getActiveCardIndex(feed.container, feed.cards);
          touchState.slotH = Math.max(360, getContainerVisibleHeight(feed.container));
        }, { passive: true, capture: true });

        window.addEventListener('touchmove', function(e) {
          if (!touchState.active || touchState.rejected || !touchState.feed) return;
          if (window.__gvBatchScrolling || !e.touches || e.touches.length !== 1) return;
          var t = e.touches[0];
          var dx = t.clientX - touchState.startX;
          var dy = t.clientY - touchState.startY;
          touchState.lastY = t.clientY;

          if (!touchState.locked) {
            if (Math.abs(dx) < 8 && Math.abs(dy) < 8) return;
            if (Math.abs(dx) > Math.abs(dy) * 1.15) {
              touchState.rejected = true;
              return;
            }
            touchState.locked = true;
            if (touchState.feed.container && touchState.feed.container.classList) {
              touchState.feed.container.classList.add('gv-reels-dragging');
            }
            if (pagerAnimTimer) clearTimeout(pagerAnimTimer);
            if (pagerFixTimer) clearTimeout(pagerFixTimer);
            isPagerAnimating = false;
          }

          if (e.cancelable) e.preventDefault();
          var maxDrag = touchState.slotH * 0.92;
          var clampedDy = Math.max(-maxDrag, Math.min(maxDrag, dy));
          setContainerScrollTopInstant(touchState.feed.container, touchState.startScrollTop - clampedDy * 0.85);
        }, { passive: false, capture: true });

        function finishTouchSwipe() {
          if (!touchState.active) return;
          var wasLocked = touchState.locked;
          var feed = touchState.feed;
          var dy = touchState.lastY - touchState.startY;
          var elapsed = Math.max(1, Date.now() - touchState.startTime);
          var vel = dy / elapsed;
          var startIdx = touchState.startIdx;
          touchState.active = false;
          touchState.locked = false;
          touchState.feed = null;

          if (feed && feed.container && feed.container.classList) {
            feed.container.classList.remove('gv-reels-dragging');
          }
          if (!wasLocked || !feed || window.__gvBatchScrolling) return;
          var liveFeed = discoverReelsFeed() || feed;
          var targetIdx = startIdx;
          if (dy < -36 || (dy < -16 && vel < -0.22)) {
            targetIdx = Math.min(liveFeed.cards.length - 1, startIdx + 1);
          } else if (dy > 36 || (dy > 16 && vel > 0.22)) {
            targetIdx = Math.max(0, startIdx - 1);
          }
          snapToReelIndex(liveFeed.container, liveFeed.cards, targetIdx, true);
        }
        window.addEventListener('touchend', finishTouchSwipe, { passive: true, capture: true });
        window.addEventListener('touchcancel', finishTouchSwipe, { passive: true, capture: true });

        // Mouse wheel 1-scroll = 1-Reel (emulator, desktop, trackpad)
        window.addEventListener('wheel', function(e) {
          if (window.__gvBatchScrolling || !isOnReelsRoute()) return;
          if (Math.abs(e.deltaY || 0) < 8) return;
          var feed = discoverReelsFeed();
          if (!feed || feed.cards.length < 2) return;
          if (isInsideInteractiveOverlay(e.target, feed.container)) return;
          if (e.cancelable) e.preventDefault();
          var now = Date.now();
          if (now < wheelGateUntil) return;
          wheelGateUntil = now + 420;
          applyReelsSnapLock();
          var curIdx = getActiveCardIndex(feed.container, feed.cards);
          var dir = e.deltaY > 0 ? 1 : -1;
          snapToReelIndex(feed.container, feed.cards, curIdx + dir, true);
        }, { passive: false, capture: true });

        // Mouse drag 1-drag = 1-Reel (strictly pointerType === 'mouse' so touch is never duplicated)
        window.addEventListener('pointerdown', function(e) {
          mouseState.active = false;
          mouseState.locked = false;
          mouseState.feed = null;
          if (!e || e.pointerType !== 'mouse' || e.button !== 0) return;
          if (window.__gvBatchScrolling || !isOnReelsRoute()) return;
          var feed = discoverReelsFeed();
          if (!feed || feed.cards.length < 2) return;
          if (isInsideInteractiveOverlay(e.target, feed.container)) return;
          applyReelsSnapLock();
          mouseState.active = true;
          mouseState.startX = e.clientX;
          mouseState.startY = e.clientY;
          mouseState.lastY = e.clientY;
          mouseState.startTime = Date.now();
          mouseState.feed = feed;
          mouseState.startScrollTop = getContainerScrollTop(feed.container);
          mouseState.startIdx = getActiveCardIndex(feed.container, feed.cards);
          mouseState.slotH = Math.max(360, getContainerVisibleHeight(feed.container));
        }, { passive: true, capture: true });

        window.addEventListener('pointermove', function(e) {
          if (!mouseState.active || !mouseState.feed || !e || e.pointerType !== 'mouse') return;
          var dx = e.clientX - mouseState.startX;
          var dy = e.clientY - mouseState.startY;
          mouseState.lastY = e.clientY;
          if (!mouseState.locked) {
            if (Math.abs(dy) < 12 || Math.abs(dx) > Math.abs(dy) * 1.2) return;
            mouseState.locked = true;
            if (mouseState.feed.container && mouseState.feed.container.classList) {
              mouseState.feed.container.classList.add('gv-reels-dragging');
            }
          }
          var maxDrag = mouseState.slotH * 0.92;
          var clampedDy = Math.max(-maxDrag, Math.min(maxDrag, dy));
          setContainerScrollTopInstant(mouseState.feed.container, mouseState.startScrollTop - clampedDy * 0.85);
        }, { passive: true, capture: true });

        function finishMouseDrag() {
          if (!mouseState.active) return;
          var wasLocked = mouseState.locked;
          var feed = mouseState.feed;
          var dy = mouseState.lastY - mouseState.startY;
          var elapsed = Math.max(1, Date.now() - mouseState.startTime);
          var vel = dy / elapsed;
          var startIdx = mouseState.startIdx;
          mouseState.active = false;
          mouseState.locked = false;
          mouseState.feed = null;
          if (feed && feed.container && feed.container.classList) {
            feed.container.classList.remove('gv-reels-dragging');
          }
          if (!wasLocked || !feed || window.__gvBatchScrolling) return;
          var liveFeed = discoverReelsFeed() || feed;
          var targetIdx = startIdx;
          if (dy < -36 || (dy < -16 && vel < -0.22)) {
            targetIdx = Math.min(liveFeed.cards.length - 1, startIdx + 1);
          } else if (dy > 36 || (dy > 16 && vel > 0.22)) {
            targetIdx = Math.max(0, startIdx - 1);
          }
          snapToReelIndex(liveFeed.container, liveFeed.cards, targetIdx, true);
        }
        window.addEventListener('pointerup', finishMouseDrag, { passive: true, capture: true });
        window.addEventListener('pointercancel', finishMouseDrag, { passive: true, capture: true });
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
