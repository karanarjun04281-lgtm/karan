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
              'a[href^="intent:"], a[href^="instagram:"], a[href*="play.google.com/store/apps"], a[href*="apps.apple.com"], a[href*="itunes.apple.com"], a[href*="instagram.onelink.me"], a[href*="onelink.me"], [aria-label*="Open app" i], [aria-label*="Open in app" i], [aria-label*="Open the app" i], [aria-label*="Use the app" i], [aria-label*="Get the app" i] { display: none !important; visibility: hidden !important; height: 0 !important; max-height: 0 !important; opacity: 0 !important; pointer-events: none !important; }',
              '.gv-reels-dark, .gv-reels-dark body { background-color: #000000 !important; overscroll-behavior-y: contain !important; }',
              '.gv-reels-snap-host { scroll-snap-type: y mandatory !important; overscroll-behavior-y: contain !important; }',
              '.gv-reels-snap-host.gv-animating { scroll-snap-type: none !important; }',
              '.gv-reel-slot { scroll-snap-align: start !important; scroll-snap-stop: always !important; background-color: #000000 !important; }',
              '.gv-reel-slot video { transform: translateZ(0); -webkit-transform: translateZ(0); backface-visibility: hidden; -webkit-backface-visibility: hidden; will-change: transform; }'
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
      var cachedScroller = null;
      var rafId = 0;
      var isAnimating = false;
      var wheelLockUntil = 0;
      var alignTimer = null;
      var activePlayToken = 0;
      var playRetryTimers = [];
      var userPausedCard = null;

      function markScrollBusy(ms) {
        var until = Date.now() + (ms || 1400);
        if (until > activeScrollingUntil) activeScrollingUntil = until;
      }

      function clearPlayRetries() {
        for (var i = 0; i < playRetryTimers.length; i++) {
          clearTimeout(playRetryTimers[i]);
        }
        playRetryTimers = [];
      }

      function tryPlayVideo(v) {
        if (!v || typeof v.play !== 'function') return;
        try {
          if (!v.paused && v.readyState >= 2) return;
          var p = v.play();
          if (p && typeof p.catch === 'function') {
            p.catch(function(err) {
              if (err && err.name === 'NotAllowedError' && !v.muted) {
                try {
                  v.muted = true;
                  var mp = v.play();
                  if (mp && typeof mp.catch === 'function') mp.catch(function() {});
                } catch (e2) {}
              }
            });
          }
        } catch (e) {}
      }

      function kickPlayCard(targetCard, cards, token) {
        try {
          if (token !== activePlayToken) return;
          var pauseCard = userPausedCard;
          for (var i = 0; i < cards.length; i++) {
            var card = cards[i];
            var vids = card.querySelectorAll ? card.querySelectorAll('video') : [];
            for (var j = 0; j < vids.length; j++) {
              var v = vids[j];
              if (card === targetCard) {
                if (card === pauseCard) continue;
                tryPlayVideo(v);
                var hookKey = String(token);
                if (v.dataset.gvPlayHook !== hookKey) {
                  v.dataset.gvPlayHook = hookKey;
                  (function(vid, tok, cardRef) {
                    var onReady = function() {
                      if (tok !== activePlayToken || userPausedCard === cardRef) return;
                      tryPlayVideo(vid);
                    };
                    vid.addEventListener('canplay', onReady, { once: true });
                    vid.addEventListener('loadeddata', onReady, { once: true });
                  })(v, token, card);
                }
              } else {
                if (!v.paused && typeof v.pause === 'function') v.pause();
              }
            }
          }
        } catch (e) {}
      }

      function scheduleInstantPlay(targetCard, cards) {
        clearPlayRetries();
        activePlayToken++;
        var token = activePlayToken;
        userPausedCard = null;
        kickPlayCard(targetCard, cards, token);
        var delays = [120, 320, 650];
        for (var i = 0; i < delays.length; i++) {
          (function(ms) {
            playRetryTimers.push(setTimeout(function() {
              if (token !== activePlayToken || userPausedCard === targetCard) return;
              if (!document.contains(targetCard)) return;
              kickPlayCard(targetCard, cards, token);
            }, ms));
          })(delays[i]);
        }
      }

      function notifyPlatformScroll(sc) {
        try {
          window.__gvSyntheticScroll = true;
          var evt = new Event('scroll', { bubbles: false });
          if (isDocEl(sc)) {
            window.dispatchEvent(evt);
          } else if (sc && typeof sc.dispatchEvent === 'function') {
            sc.dispatchEvent(evt);
            window.dispatchEvent(evt);
          }
        } catch (e) {
        } finally {
          window.__gvSyntheticScroll = false;
        }
      }

      function isOnReelsRoute() {
        var p = (window.location && window.location.pathname) || '';
        return p.indexOf('/reels') !== -1 || p.indexOf('/reel/') !== -1;
      }

      function isDocEl(el) {
        return !el || el === document.body || el === document.documentElement || el === document.scrollingElement;
      }

      function getScrollTop(sc) {
        if (isDocEl(sc)) {
          return window.pageYOffset || document.documentElement.scrollTop || (document.body ? document.body.scrollTop : 0) || 0;
        }
        return sc.scrollTop || 0;
      }

      function setScrollTopRaw(sc, top) {
        var safe = top < 0 ? 0 : top;
        if (isDocEl(sc)) {
          window.scrollTo(0, safe);
        } else {
          sc.scrollTop = safe;
        }
      }

      function getScroller(videos) {
        if (cachedScroller && document.contains(cachedScroller) && !isDocEl(cachedScroller) && cachedScroller.scrollHeight > cachedScroller.clientHeight + 80) {
          return cachedScroller;
        }
        var vh = window.innerHeight || 720;
        if (videos && videos.length > 0) {
          var el = videos[0].parentElement;
          while (el && el !== document.body && el !== document.documentElement) {
            var cs = window.getComputedStyle ? window.getComputedStyle(el) : null;
            var oy = cs ? cs.overflowY : '';
            if ((oy === 'auto' || oy === 'scroll' || oy === 'overlay') &&
                el.scrollHeight > el.clientHeight + 80 && el.clientHeight >= vh * 0.5) {
              cachedScroller = el;
              return el;
            }
            el = el.parentElement;
          }
        }
        cachedScroller = document.scrollingElement || document.documentElement || document.body;
        return cachedScroller;
      }

      function getQualifyingVideos() {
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

      function getCards(sc, videos) {
        var cards = [];
        var seen = [];
        for (var i = 0; i < videos.length; i++) {
          var node = videos[i].parentElement || videos[i];
          var best = node;
          while (node && node !== sc && node !== document.body && node !== document.documentElement) {
            if (node.querySelectorAll && node.querySelectorAll('video').length > 1) break;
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

      function getActiveIdx(sc, cards) {
        var cTop = isDocEl(sc) ? 0 : sc.getBoundingClientRect().top;
        var cH = isDocEl(sc) ? (window.innerHeight || 720) : (sc.clientHeight || window.innerHeight || 720);
        var cBot = cTop + cH;
        var bestIdx = 0;
        var bestOv = -1;
        for (var i = 0; i < cards.length; i++) {
          var r = cards[i].getBoundingClientRect();
          var ov = Math.min(r.bottom, cBot) - Math.max(r.top, cTop);
          if (ov > bestOv) { bestOv = ov; bestIdx = i; }
        }
        return bestIdx;
      }

      function applyVideoQualityAndLock() {
        try {
          if (!isOnReelsRoute()) {
            document.documentElement.classList.remove('gv-reels-dark');
            if (cachedScroller && cachedScroller.classList) {
              cachedScroller.classList.remove('gv-reels-snap-host');
            }
            return;
          }
          if (!document.documentElement.classList.contains('gv-reels-dark')) {
            document.documentElement.classList.add('gv-reels-dark');
          }
          var videos = getQualifyingVideos();
          for (var i = 0; i < videos.length; i++) {
            var vid = videos[i];
            if (!vid.hasAttribute('playsinline')) {
              vid.setAttribute('playsinline', '');
              vid.setAttribute('webkit-playsinline', '');
            }
            // Crisp full-screen HD framing for vertical Reels without cropping landscape videos
            if (vid.videoWidth > 0 && vid.videoHeight > 0 && vid.videoHeight >= vid.videoWidth * 1.25) {
              if (vid.style.objectFit !== 'cover') {
                vid.style.setProperty('object-fit', 'cover', 'important');
              }
            }
          }
          if (videos.length === 0) return;
          var sc = getScroller(videos);
          if (sc && sc.classList && !sc.classList.contains('gv-reels-snap-host')) {
            sc.classList.add('gv-reels-snap-host');
          }
          var cards = getCards(sc, videos);
          var cH = isDocEl(sc) ? (window.innerHeight || 720) : (sc.clientHeight || window.innerHeight || 720);
          var slotH = Math.max(360, Math.round(cH));
          for (var k = 0; k < cards.length; k++) {
            var card = cards[k];
            if (!card.classList.contains('gv-reel-slot')) {
              card.classList.add('gv-reel-slot');
            }
            var h = card.getBoundingClientRect().height;
            if (h > 80 && h < slotH * 0.88 && card.dataset.gvSlotH !== String(slotH)) {
              card.style.setProperty('min-height', slotH + 'px', 'important');
              card.dataset.gvSlotH = String(slotH);
            }
          }
        } catch (e) {}
      }

      // Facebook-inspired heavy weighted snap: easeOutQuart magnetic settle + velocity-aware timing + instant play
      function fastSnapToCard(sc, cards, idx, flickVel) {
        if (!sc || !cards || cards.length === 0) return;
        var targetIdx = Math.max(0, Math.min(cards.length - 1, idx));
        var card = cards[targetIdx];
        var cTop = isDocEl(sc) ? 0 : sc.getBoundingClientRect().top;
        var startY = getScrollTop(sc);
        var targetY = Math.max(0, Math.round(startY + (card.getBoundingClientRect().top - cTop)));
        var dist = targetY - startY;

        if (rafId) {
          cancelAnimationFrame(rafId);
          rafId = 0;
        }
        markScrollBusy(1500);
        scheduleInstantPlay(card, cards);

        if (Math.abs(dist) < 4) {
          setScrollTopRaw(sc, targetY);
          if (sc.classList) sc.classList.remove('gv-animating');
          isAnimating = false;
          notifyPlatformScroll(sc);
          return;
        }

        isAnimating = true;
        if (sc.classList) sc.classList.add('gv-animating');
        var startTs = (window.performance && performance.now) ? performance.now() : Date.now();
        var absVel = Math.abs(flickVel || 0);
        var vh = isDocEl(sc) ? (window.innerHeight || 720) : (sc.clientHeight || window.innerHeight || 720);
        var ratio = Math.min(1, Math.abs(dist) / Math.max(300, vh));
        // Heavy, authoritative magnetic lock: fast flick = 145ms crisp catch, gentle drag = 225ms solid settle
        var duration = absVel > 0.65 ? 145 : Math.round(165 + ratio * 60);

        function step(nowTs) {
          var t = Math.min(1, ((nowTs || Date.now()) - startTs) / duration);
          var eased = 1 - Math.pow(1 - t, 4);
          setScrollTopRaw(sc, startY + dist * eased);
          if (t < 1) {
            rafId = requestAnimationFrame(step);
          } else {
            rafId = 0;
            // Exact pixel lock to top of target card (zero bounce or half-reel drift)
            var finalY = document.contains(card)
              ? Math.max(0, Math.round(getScrollTop(sc) + (card.getBoundingClientRect().top - cTop)))
              : targetY;
            setScrollTopRaw(sc, finalY);
            if (sc.classList) sc.classList.remove('gv-animating');
            isAnimating = false;
            notifyPlatformScroll(sc);
            kickPlayCard(card, cards, activePlayToken);
          }
        }
        rafId = requestAnimationFrame(step);
      }

      function isOverlayTarget(target, sc) {
        if (!target || !target.closest) return false;
        if (target.closest('[role="dialog"], [aria-modal="true"], input, textarea, select, [contenteditable="true"]')) {
          return true;
        }
        var el = target;
        while (el && el !== sc && el !== document.body && el !== document.documentElement) {
          var cs = window.getComputedStyle ? window.getComputedStyle(el) : null;
          if (cs && (cs.overflowY === 'auto' || cs.overflowY === 'scroll') && el.scrollHeight > el.clientHeight + 24) {
            return true;
          }
          el = el.parentElement;
        }
        return false;
      }

      if (!window.__gvPerfScrollHook) {
        window.__gvPerfScrollHook = true;
        var g = {
          active: false, vertical: false, rejected: false,
          sx: 0, sy: 0, ly: 0, st: 0, prevY: 0, prevTs: 0, instVel: 0,
          sc: null, cards: null, startIdx: 0, startScrollY: 0,
          slotH: 720, maxScroll: 0, peekedDir: 0, dragRaf: 0, pendingY: 0
        };

        function flushDragFrame() {
          g.dragRaf = 0;
          if (!g.active || !g.vertical || !g.sc) return;
          setScrollTopRaw(g.sc, g.pendingY);
        }

        function releaseDragClass() {
          if (g.dragRaf) {
            cancelAnimationFrame(g.dragRaf);
            g.dragRaf = 0;
          }
          if (g.sc && g.sc.classList && !isAnimating) {
            g.sc.classList.remove('gv-animating');
          }
        }

        window.addEventListener('touchstart', function(e) {
          releaseDragClass();
          g.active = false; g.vertical = false; g.rejected = false; g.peekedDir = 0;
          g.sc = null; g.cards = null; g.instVel = 0;
          if (window.__gvBatchScrolling || !isOnReelsRoute()) return;
          if (!e.touches || e.touches.length !== 1) return;
          if (isOverlayTarget(e.target, cachedScroller)) return;
          var t = e.touches[0];
          var now = Date.now();
          g.active = true;
          g.sx = t.clientX;
          g.sy = t.clientY;
          g.ly = t.clientY;
          g.prevY = t.clientY;
          g.st = now;
          g.prevTs = now;
          markScrollBusy(1600);

          // Pre-cache geometry ONCE on touchstart so touchmove has ZERO layout reads (silky 60-120fps)
          var videos = getQualifyingVideos();
          if (videos.length > 0) {
            var sc = getScroller(videos);
            var cards = getCards(sc, videos);
            if (cards.length >= 2) {
              if (rafId) {
                cancelAnimationFrame(rafId);
                rafId = 0;
                isAnimating = false;
              }
              g.sc = sc;
              g.cards = cards;
              g.startIdx = getActiveIdx(sc, cards);
              g.startScrollY = getScrollTop(sc);
              g.slotH = isDocEl(sc) ? (window.innerHeight || 720) : (sc.clientHeight || window.innerHeight || 720);
              g.maxScroll = Math.max(0, (isDocEl(sc) ? document.documentElement.scrollHeight : sc.scrollHeight) - g.slotH);
            }
          }
        }, { passive: true, capture: true });

        // Respect intentional manual tap-to-pause so instant-play retries never fight the user
        document.addEventListener('click', function(e) {
          if (!isOnReelsRoute() || !e.target || !e.target.closest) return;
          if (e.target.closest('button, a, [role="button"], input, textarea')) return;
          var card = e.target.closest('.gv-reel-slot');
          if (!card) return;
          setTimeout(function() {
            var v = card.querySelector ? card.querySelector('video') : null;
            if (!v) return;
            userPausedCard = v.paused ? card : null;
          }, 90);
        }, { passive: true, capture: true });

        // Heavy weighted finger-follow drag with zero DOM layout reads + swipe-ahead pre-warming!
        window.addEventListener('touchmove', function(e) {
          markScrollBusy(1600);
          if (!g.active || g.rejected || window.__gvBatchScrolling) return;
          if (!e.touches || e.touches.length !== 1) return;
          var t = e.touches[0];
          var now = Date.now();
          var dx = t.clientX - g.sx;
          var dy = t.clientY - g.sy;
          var dt = now - g.prevTs;
          if (dt >= 8) {
            g.instVel = (t.clientY - g.prevY) / dt;
            g.prevY = t.clientY;
            g.prevTs = now;
          }
          g.ly = t.clientY;

          if (!g.vertical) {
            if (Math.abs(dx) < 6 && Math.abs(dy) < 6) return;
            if (Math.abs(dx) > Math.abs(dy) * 1.15) {
              g.rejected = true;
              return;
            }
            g.vertical = true;
            if (g.sc && g.sc.classList) g.sc.classList.add('gv-animating');
          }

          if (e.cancelable) e.preventDefault();

          if (g.sc && g.cards && g.cards.length >= 2) {
            // Subtle weighted resistance (0.82x feels solid/heavy like Facebook Reels; firmer at edges)
            var atTopEdge = g.startIdx === 0 && dy > 0;
            var atBotEdge = g.startIdx >= g.cards.length - 1 && dy < 0;
            var weight = (atTopEdge || atBotEdge) ? 0.16 : 0.82;
            var rawY = g.startScrollY - (dy * weight);
            g.pendingY = Math.max(0, Math.min(g.maxScroll, rawY));
            if (!g.dragRaf) {
              g.dragRaf = requestAnimationFrame(flushDragFrame);
            }

            // Pre-warm incoming Reel the instant user drags 18px toward it (loads BEFORE thumb lifts!)
            var dir = dy < -18 ? 1 : (dy > 18 ? -1 : 0);
            if (dir !== 0 && dir !== g.peekedDir) {
              g.peekedDir = dir;
              notifyPlatformScroll(g.sc);
            }
          }
        }, { passive: false, capture: true });

        function endGesture() {
          if (!g.active) return;
          var wasVertical = g.vertical;
          var dy = g.ly - g.sy;
          var elapsed = Math.max(1, Date.now() - g.st);
          var avgVel = dy / elapsed;
          // Combine instantaneous flick speed with average drag speed for Facebook-like responsiveness
          var vel = Math.abs(g.instVel) > Math.abs(avgVel) ? g.instVel : avgVel;
          var sc = g.sc;
          var cards = g.cards;
          var startIdx = g.startIdx;
          var slotH = g.slotH || 720;

          if (g.dragRaf) {
            cancelAnimationFrame(g.dragRaf);
            g.dragRaf = 0;
          }
          g.active = false; g.vertical = false; g.rejected = false;
          g.sc = null; g.cards = null; g.peekedDir = 0;

          if (!wasVertical || window.__gvBatchScrolling || !isOnReelsRoute()) {
            if (sc && sc.classList && !isAnimating) sc.classList.remove('gv-animating');
            return;
          }

          if (!sc || !cards || cards.length < 2) {
            var videos = getQualifyingVideos();
            if (videos.length === 0) return;
            sc = getScroller(videos);
            cards = getCards(sc, videos);
            if (cards.length < 2) return;
            startIdx = getActiveIdx(sc, cards);
          }

          // Strict 1-by-1 target relative to startIdx (never double-skips even after a long weighted drag!)
          var distThresh = Math.min(92, Math.max(24, slotH * 0.14));
          var nextIdx = startIdx;
          if (dy < -distThresh || (dy < -12 && vel < -0.15)) {
            nextIdx = Math.min(cards.length - 1, startIdx + 1);
          } else if (dy > distThresh || (dy > 12 && vel > 0.15)) {
            nextIdx = Math.max(0, startIdx - 1);
          }
          fastSnapToCard(sc, cards, nextIdx, vel);
        }
        window.addEventListener('touchend', endGesture, { passive: true, capture: true });
        window.addEventListener('touchcancel', endGesture, { passive: true, capture: true });

        window.addEventListener('wheel', function(e) {
          if (window.__gvBatchScrolling || !isOnReelsRoute()) return;
          if (Math.abs(e.deltaY || 0) < 6) return;
          var videos = getQualifyingVideos();
          if (videos.length === 0) return;
          var sc = getScroller(videos);
          if (isOverlayTarget(e.target, sc)) return;
          var cards = getCards(sc, videos);
          if (cards.length < 2) return;
          if (e.cancelable) e.preventDefault();
          var now = Date.now();
          if (now < wheelLockUntil) return;
          wheelLockUntil = now + 240;
          var curIdx = getActiveIdx(sc, cards);
          fastSnapToCard(sc, cards, curIdx + (e.deltaY > 0 ? 1 : -1), 0.7);
        }, { passive: false, capture: true });

        window.addEventListener('scroll', function() {
          if (window.__gvSyntheticScroll) return;
          markScrollBusy(1200);
          if (window.__gvBatchScrolling || isAnimating || g.active || !isOnReelsRoute()) return;
          if (alignTimer) clearTimeout(alignTimer);
          alignTimer = setTimeout(function() {
            if (window.__gvBatchScrolling || isAnimating || g.active || !isOnReelsRoute()) return;
            var videos = getQualifyingVideos();
            if (videos.length < 2) return;
            var sc = getScroller(videos);
            var cards = getCards(sc, videos);
            if (cards.length < 2) return;
            var idx = getActiveIdx(sc, cards);
            var cTop = isDocEl(sc) ? 0 : sc.getBoundingClientRect().top;
            if (Math.abs(cards[idx].getBoundingClientRect().top - cTop) > 12) {
              fastSnapToCard(sc, cards, idx, 0);
            }
          }, 180);
        }, { passive: true, capture: true });
      }

      window.__gramViewHideAppPrompts = function() {
        try {
          applyVideoQualityAndLock();
          var now = Date.now();
          if (now < activeScrollingUntil || now - lastHideScanAt < 1200) return;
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
          if (window.__gvBatchScrolling || window.__gvSyntheticScroll) return;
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
