package com.example.webview

import android.net.Uri

enum class SocialPlatform(
  val id: String,
  val label: String,
  val homeUrl: String,
) {
  INSTAGRAM(
    id = "ig",
    label = "Instagram",
    homeUrl = InstagramWebConfig.HOME_URL,
  ),
  FACEBOOK(
    id = "fb",
    label = "Facebook",
    homeUrl = "https://m.facebook.com/",
  ),
  YOUTUBE(
    id = "yt",
    label = "YouTube",
    homeUrl = "https://m.youtube.com/",
  ),
  SNAPCHAT(
    id = "sc",
    label = "Snapchat",
    homeUrl = "https://www.snapchat.com/spotlight",
  ),
}

object SocialPlatformConfig {

  const val PAUSE_ALL_MEDIA_JS: String =
    """
    (function() {
      try {
        var nodes = document.querySelectorAll('video, audio');
        for (var i = 0; i < nodes.length; i++) {
          if (nodes[i] && typeof nodes[i].pause === 'function') {
            nodes[i].pause();
          }
        }
      } catch (e) {}
    })();
    """

  private val facebookHostSuffixes =
    listOf(
      "facebook.com",
      "fb.com",
      "fb.me",
      "fb.watch",
      "fbcdn.net",
      "fbsbx.com",
      "messenger.com",
      "meta.com",
      "instagram.com",
      "accounts.google.com",
      "appleid.apple.com",
    )

  private val youtubeHostSuffixes =
    listOf(
      "youtube.com",
      "youtu.be",
      "youtube-nocookie.com",
      "googlevideo.com",
      "ytimg.com",
      "ggpht.com",
      "googleapis.com",
      "accounts.google.com",
      "google.com",
      "gstatic.com",
      "appleid.apple.com",
    )

  private val snapchatHostSuffixes =
    listOf(
      "snapchat.com",
      "sc-cdn.net",
      "snap.com",
      "bitmoji.com",
      "accounts.google.com",
      "google.com",
      "gstatic.com",
      "appleid.apple.com",
    )

  private val blockedSchemes =
    setOf(
      "intent",
      "instagram",
      "fb",
      "fbapi",
      "fb-messenger",
      "fb-viewapp",
      "youtube",
      "vnd.youtube",
      "vnd.youtube.launch",
      "snapchat",
      "market",
      "itms-apps",
    )

  private val blockedStoreHosts =
    setOf(
      "play.google.com",
      "apps.apple.com",
      "itunes.apple.com",
      "instagram.onelink.me",
      "snapchat.onelink.me",
      "youtube.app.goo.gl",
      "m.me",
    )

  fun resolveUrlAction(
    platform: SocialPlatform,
    rawUrl: String,
  ): InstagramWebConfig.UrlAction {
    if (platform == SocialPlatform.INSTAGRAM) {
      return InstagramWebConfig.resolveUrlAction(rawUrl)
    }

    val uri = runCatching { Uri.parse(rawUrl) }.getOrNull()
      ?: return InstagramWebConfig.UrlAction.BlockAppPrompt
    val scheme = uri.scheme?.lowercase().orEmpty()
    val host = uri.host?.lowercase().orEmpty()

    if (scheme == "intent") {
      val fallback = extractIntentFallbackUrl(rawUrl)
      return if (
        fallback != null &&
          isInternalHost(
            platform,
            runCatching { Uri.parse(fallback).host?.lowercase().orEmpty() }.getOrDefault(""),
          )
      ) {
        InstagramWebConfig.UrlAction.LoadRedirectUrl(fallback)
      } else {
        InstagramWebConfig.UrlAction.BlockAppPrompt
      }
    }

    if (scheme in blockedSchemes || host in blockedStoreHosts) {
      return InstagramWebConfig.UrlAction.BlockAppPrompt
    }

    if (scheme != "http" && scheme != "https") {
      return InstagramWebConfig.UrlAction.OpenExternalBrowser(rawUrl)
    }

    // Handle Facebook external link wrapper (l.facebook.com / lm.facebook.com)
    if (
      platform == SocialPlatform.FACEBOOK &&
        (host == "l.facebook.com" || host == "lm.facebook.com")
    ) {
      val target = uri.getQueryParameter("u")
      if (!target.isNullOrBlank()) {
        val targetHost =
          runCatching { Uri.parse(target).host?.lowercase().orEmpty() }.getOrDefault("")
        if (targetHost in blockedStoreHosts) {
          return InstagramWebConfig.UrlAction.BlockAppPrompt
        }
        if (!isInternalHost(platform, targetHost)) {
          return InstagramWebConfig.UrlAction.OpenExternalBrowser(target)
        }
      }
      return InstagramWebConfig.UrlAction.AllowInWebView
    }

    return if (isInternalHost(platform, host)) {
      InstagramWebConfig.UrlAction.AllowInWebView
    } else {
      InstagramWebConfig.UrlAction.OpenExternalBrowser(rawUrl)
    }
  }

  private fun isInternalHost(platform: SocialPlatform, host: String): Boolean {
    if (host.isEmpty()) return false
    val suffixes =
      when (platform) {
        SocialPlatform.FACEBOOK -> facebookHostSuffixes
        SocialPlatform.YOUTUBE -> youtubeHostSuffixes
        SocialPlatform.SNAPCHAT -> snapchatHostSuffixes
        SocialPlatform.INSTAGRAM -> return false
      }
    return suffixes.any { suffix -> host == suffix || host.endsWith(".$suffix") }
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

  fun buildEnhancementJs(platform: SocialPlatform): String {
    if (platform == SocialPlatform.INSTAGRAM) {
      return InstagramWebConfig.ENHANCEMENT_JS
    }

    val platformId = platform.id
    val extraCssSelectors =
      when (platform) {
        SocialPlatform.FACEBOOK ->
          "a[href^=\"fb:\"], a[href^=\"fb-messenger:\"], a[href^=\"fb-viewapp:\"], " +
            "[data-sigil*=\"m-app-banner\"], [data-sigil*=\"app-upsell\"], " +
            "[data-sigil*=\"smartbanner\"], [id*=\"m_smart_banner\"], " +
            "[class*=\"smartBanner\"], [data-testid*=\"app_banner\"], " +
            "[data-testid*=\"open_in_app\"], [data-testid*=\"download_app\"]"
        SocialPlatform.YOUTUBE ->
          "ytm-mealbar-promo-renderer, ytm-open-in-app-button, ytm-smart-app-banner, " +
            "ytm-interstitial-promo-renderer, ytm-app-upsell, ytm-upsell-dialog-renderer, " +
            "a[href^=\"vnd.youtube\"], a[href^=\"youtube:\"], a[href*=\"youtube.app.goo.gl\"], " +
            "[data-yt-open-in-app], [aria-label=\"Open app\"], [aria-label=\"Get YouTube\"]"
        SocialPlatform.SNAPCHAT ->
          "a[href^=\"snapchat:\"], a[href*=\"snapchat.onelink.me\"], " +
            "[class*=\"AppBanner\"], [class*=\"DownloadBanner\"], [class*=\"GetAppBanner\"], " +
            "[data-testid*=\"download-app\"], [data-testid*=\"app-banner\"], [data-testid*=\"get-app\"]"
        SocialPlatform.INSTAGRAM -> ""
      }

    return """
      (function() {
        var PLATFORM_ID = '$platformId';
        if (!window.__gvStyleInjected_$platformId) {
          window.__gvStyleInjected_$platformId = true;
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
            var styleId = 'gv-smooth-style-' + PLATFORM_ID;
            if (!document.getElementById(styleId)) {
              var style = document.createElement('style');
              style.id = styleId;
              style.textContent = [
                'html, body { overscroll-behavior-y: contain !important; -webkit-overflow-scrolling: touch !important; }',
                'a[href^="intent:"], a[href*="play.google.com/store/apps"], a[href*="apps.apple.com"], a[href*="itunes.apple.com"], a[href*="onelink.me"] { display: none !important; visibility: hidden !important; pointer-events: none !important; }',
                '.gv-fb-reels-dark, .gv-fb-reels-dark body { background-color: #000000 !important; overscroll-behavior-y: contain !important; }',
                '.gv-fb-reels-snap-host { scroll-snap-type: y mandatory !important; overscroll-behavior-y: contain !important; }',
                '.gv-fb-reels-snap-host.gv-animating { scroll-snap-type: none !important; }',
                '.gv-fb-reel-slot { scroll-snap-align: start !important; scroll-snap-stop: always !important; background-color: #000000 !important; }',
                '$extraCssSelectors { display: none !important; visibility: hidden !important; height: 0 !important; max-height: 0 !important; opacity: 0 !important; pointer-events: none !important; }'
              ].join('\n');
              (document.head || document.documentElement).appendChild(style);
            }
          } catch (e) {}
        }

        // Strict app-download / open-in-app banner suppression (never touches forms, login, comments, or nav)
        var exactPromptTexts = {
          'open app': true,
          'open in app': true,
          'open in the app': true,
          'use app': true,
          'use the app': true,
          'get app': true,
          'get the app': true,
          'download app': true,
          'download the app': true,
          'install app': true,
          'install the app': true,
          'switch to app': true,
          'switch to the app': true,
          'continue in app': true,
          'continue in the app': true,
          'watch in app': true,
          'watch on app': true,
          'view in app': true,
          'try the app': true,
          'open facebook': true,
          'get facebook': true,
          'download facebook': true,
          'install facebook': true,
          'use facebook': true,
          'open in facebook': true,
          'use the facebook app': true,
          'get the facebook app': true,
          'watch in facebook': true,
          'open youtube': true,
          'get youtube': true,
          'download youtube': true,
          'install youtube': true,
          'use youtube': true,
          'open in youtube': true,
          'try the youtube app': true,
          'get the youtube app': true,
          'watch in youtube app': true,
          'watch on the app': true,
          'open snapchat': true,
          'get snapchat': true,
          'download snapchat': true,
          'install snapchat': true,
          'use snapchat': true,
          'open in snapchat': true,
          'get the snapchat app': true,
          'download snapchat app': true,
          'get it on google play': true,
          'download on the app store': true
        };

        var promoPhraseRegex = /\b(open|get|download|install|use|switch to|continue in|watch in|view in|try)\s+(the\s+|in\s+|in the\s+|on\s+|on the\s+)?(app|facebook app|youtube app|snapchat app|instagram app|mobile app)\b|\bdownload\s+(facebook|youtube|snapchat|instagram)\b|\binstall\s+(facebook|youtube|snapchat|instagram)\b|\bget\s+(facebook|youtube|snapchat|instagram)\b|\bget it on google play\b|\bdownload on the app store\b|\bfaster in the app\b|\bfull experience in the app\b|\bapp is better\b|\bopen this in\s+(facebook|youtube|snapchat|the app)\b/i;

        function isProtectedNode(node) {
          if (!node || !node.closest) return false;
          if (node.closest('form')) return true;
          if (node.closest('[role="tablist"]')) return true;
          return false;
        }

        function hasUserInputs(el) {
          return !!(el && el.querySelector && el.querySelector('input, textarea, select, video'));
        }

        function hidePrompt(el) {
          if (!el || el.dataset.gvHidden === '1') return;
          if (isProtectedNode(el)) return;
          var target = el;
          var current = el.parentElement;
          for (var i = 0; i < 4 && current && current !== document.body && current !== document.documentElement; i++) {
            var tag = (current.tagName || '').toLowerCase();
            var role = (current.getAttribute && current.getAttribute('role')) || '';
            if (tag === 'nav' || tag === 'header' || tag === 'footer' || tag === 'main' ||
                role === 'navigation' || role === 'banner' || role === 'tablist') {
              break;
            }
            if (hasUserInputs(current)) break;
            var interactiveCount = current.querySelectorAll('a, button, [role="button"]').length;
            if (interactiveCount > 3) break;
            var rect = current.getBoundingClientRect ? current.getBoundingClientRect() : { height: 0 };
            var textLen = (current.innerText || '').trim().length;
            if (rect.height > 0 && rect.height <= 128 && textLen <= 140) {
              target = current;
              current = current.parentElement;
            } else {
              break;
            }
          }
          if (hasUserInputs(target)) return;
          target.style.setProperty('display', 'none', 'important');
          target.style.setProperty('visibility', 'hidden', 'important');
          target.style.setProperty('height', '0px', 'important');
          target.style.setProperty('min-height', '0px', 'important');
          target.style.setProperty('margin', '0px', 'important');
          target.style.setProperty('padding', '0px', 'important');
          target.style.setProperty('pointer-events', 'none', 'important');
          target.dataset.gvHidden = '1';
        }

        function hidePromoDialogs() {
          var dialogs = document.querySelectorAll('[role="dialog"], ytm-mealbar-promo-renderer, ytm-interstitial-promo-renderer, ytm-smart-app-banner, ytm-open-in-app-button');
          for (var i = 0; i < dialogs.length; i++) {
            var d = dialogs[i];
            if (d.dataset.gvHidden === '1') continue;
            if (hasUserInputs(d)) continue;
            var txt = (d.innerText || d.textContent || '').replace(/\s+/g, ' ').trim();
            if (d.tagName && d.tagName.toLowerCase().indexOf('ytm-') === 0) {
              d.style.setProperty('display', 'none', 'important');
              d.dataset.gvHidden = '1';
              continue;
            }
            if (txt.length > 0 && txt.length <= 260 && promoPhraseRegex.test(txt)) {
              var lower = txt.toLowerCase();
              if (lower.indexOf('log in') === -1 && lower.indexOf('sign in') === -1 &&
                  lower.indexOf('password') === -1 && lower.indexOf('comment') === -1) {
                d.style.setProperty('display', 'none', 'important');
                d.dataset.gvHidden = '1';
              }
            }
          }
        }

        function hideAppStoreLinks() {
          var links = document.querySelectorAll('a[href^="intent:"], a[href^="fb:"], a[href^="fb-messenger:"], a[href^="vnd.youtube"], a[href^="youtube:"], a[href^="snapchat:"], a[href*="play.google.com/store/apps"], a[href*="apps.apple.com"], a[href*="itunes.apple.com"], a[href*="onelink.me"], a[href*="youtube.app.goo.gl"]');
          for (var i = 0; i < links.length; i++) {
            hidePrompt(links[i]);
          }
        }

        var lastOptScanAt = 0;
        var optScrollBusyUntil = 0;

        function markOptScrollBusy(ms) {
          var until = Date.now() + (ms || 1400);
          if (until > optScrollBusyUntil) optScrollBusyUntil = until;
        }

        // Dedicated crisp 1-swipe = 1-Reel lock + instant playback engine for Facebook Reels
        if (PLATFORM_ID === 'fb' && !window.__gvFbReelsEngine) {
          window.__gvFbReelsEngine = true;
          var fbCachedScroller = null;
          var fbRafId = 0;
          var fbIsAnimating = false;
          var fbWheelLockUntil = 0;
          var fbAlignTimer = null;
          var fbPlayToken = 0;
          var fbRetryTimers = [];
          var fbUserPausedCard = null;

          function fbClearRetries() {
            for (var i = 0; i < fbRetryTimers.length; i++) clearTimeout(fbRetryTimers[i]);
            fbRetryTimers = [];
          }

          function fbIsDocEl(el) {
            return !el || el === document.body || el === document.documentElement || el === document.scrollingElement;
          }

          function fbGetScrollTop(sc) {
            if (fbIsDocEl(sc)) {
              return window.pageYOffset || document.documentElement.scrollTop || (document.body ? document.body.scrollTop : 0) || 0;
            }
            return sc.scrollTop || 0;
          }

          function fbSetScrollTopRaw(sc, top) {
            var safe = top < 0 ? 0 : top;
            if (fbIsDocEl(sc)) {
              window.scrollTo(0, safe);
            } else {
              sc.scrollTop = safe;
            }
          }

          function fbHasTallVerticalVideo() {
            var vh = window.innerHeight || 720;
            var videos = document.querySelectorAll('video');
            for (var i = 0; i < videos.length; i++) {
              var r = videos[i].getBoundingClientRect();
              if (r.height >= vh * 0.48 && r.height >= r.width * 1.05 && r.bottom > vh * 0.2 && r.top < vh * 0.8) {
                return true;
              }
            }
            return false;
          }

          function isFbReelsRoute() {
            var path = ((window.location && window.location.pathname) || '').toLowerCase();
            var host = ((window.location && window.location.hostname) || '').toLowerCase();
            if (path.indexOf('/reel') !== -1 || path.indexOf('/share/r/') !== -1 || path.indexOf('/share/v/') !== -1 || host === 'fb.watch') {
              return true;
            }
            if (path.indexOf('/watch') !== -1 || path.indexOf('/videos/') !== -1) {
              return fbHasTallVerticalVideo();
            }
            return false;
          }

          function fbGetQualifyingVideos() {
            var all = document.querySelectorAll('video');
            var vw = window.innerWidth || 360;
            var out = [];
            for (var i = 0; i < all.length; i++) {
              var v = all[i];
              var r = v.getBoundingClientRect();
              if (r.width >= Math.min(180, vw * 0.42) && r.height >= 140) {
                out.push(v);
              }
            }
            return out;
          }

          function fbGetScroller(videos) {
            if (fbCachedScroller && document.contains(fbCachedScroller) && !fbIsDocEl(fbCachedScroller) && fbCachedScroller.scrollHeight > fbCachedScroller.clientHeight + 80) {
              return fbCachedScroller;
            }
            var vh = window.innerHeight || 720;
            if (videos && videos.length > 0) {
              var el = videos[0].parentElement;
              while (el && el !== document.body && el !== document.documentElement) {
                var cs = window.getComputedStyle ? window.getComputedStyle(el) : null;
                var oy = cs ? cs.overflowY : '';
                if ((oy === 'auto' || oy === 'scroll' || oy === 'overlay') &&
                    el.scrollHeight > el.clientHeight + 80 && el.clientHeight >= vh * 0.5) {
                  fbCachedScroller = el;
                  return el;
                }
                el = el.parentElement;
              }
            }
            fbCachedScroller = document.scrollingElement || document.documentElement || document.body;
            return fbCachedScroller;
          }

          function fbGetCards(sc, videos) {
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

          function fbGetActiveIdx(sc, cards) {
            var cTop = fbIsDocEl(sc) ? 0 : sc.getBoundingClientRect().top;
            var cH = fbIsDocEl(sc) ? (window.innerHeight || 720) : (sc.clientHeight || window.innerHeight || 720);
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

          function fbTryPlayVideo(v) {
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

          function fbKickPlayCard(targetCard, cards, token) {
            try {
              if (token !== fbPlayToken) return;
              var pausedCard = fbUserPausedCard;
              for (var i = 0; i < cards.length; i++) {
                var card = cards[i];
                var vids = card.querySelectorAll ? card.querySelectorAll('video') : [];
                for (var j = 0; j < vids.length; j++) {
                  var v = vids[j];
                  if (card === targetCard) {
                    if (card === pausedCard) continue;
                    fbTryPlayVideo(v);
                    var hookKey = String(token);
                    if (v.dataset.gvFbPlayHook !== hookKey) {
                      v.dataset.gvFbPlayHook = hookKey;
                      (function(vid, tok, cardRef) {
                        var onReady = function() {
                          if (tok !== fbPlayToken || fbUserPausedCard === cardRef) return;
                          fbTryPlayVideo(vid);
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

          function fbScheduleInstantPlay(targetCard, cards) {
            fbClearRetries();
            fbPlayToken++;
            var token = fbPlayToken;
            fbUserPausedCard = null;
            fbKickPlayCard(targetCard, cards, token);
            var delays = [120, 320, 650];
            for (var i = 0; i < delays.length; i++) {
              (function(ms) {
                fbRetryTimers.push(setTimeout(function() {
                  if (token !== fbPlayToken || fbUserPausedCard === targetCard) return;
                  if (!document.contains(targetCard)) return;
                  fbKickPlayCard(targetCard, cards, token);
                }, ms));
              })(delays[i]);
            }
          }

          function fbNotifyPlatformScroll(sc) {
            try {
              window.__gvSyntheticScroll = true;
              var evt = new Event('scroll', { bubbles: false });
              if (fbIsDocEl(sc)) {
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

          function fbApplyVideoQualityAndLock() {
            try {
              if (!isFbReelsRoute()) {
                document.documentElement.classList.remove('gv-fb-reels-dark');
                if (fbCachedScroller && fbCachedScroller.classList) {
                  fbCachedScroller.classList.remove('gv-fb-reels-snap-host');
                }
                return;
              }
              if (!document.documentElement.classList.contains('gv-fb-reels-dark')) {
                document.documentElement.classList.add('gv-fb-reels-dark');
              }
              var videos = fbGetQualifyingVideos();
              for (var i = 0; i < videos.length; i++) {
                var vid = videos[i];
                if (!vid.hasAttribute('playsinline')) {
                  vid.setAttribute('playsinline', '');
                  vid.setAttribute('webkit-playsinline', '');
                }
                if (vid.videoWidth > 0 && vid.videoHeight > 0 && vid.videoHeight >= vid.videoWidth * 1.25) {
                  if (vid.style.objectFit !== 'cover') {
                    vid.style.setProperty('object-fit', 'cover', 'important');
                  }
                }
              }
              if (videos.length < 2) return;
              var sc = fbGetScroller(videos);
              if (sc && sc.classList && !sc.classList.contains('gv-fb-reels-snap-host')) {
                sc.classList.add('gv-fb-reels-snap-host');
              }
              var cards = fbGetCards(sc, videos);
              var cH = fbIsDocEl(sc) ? (window.innerHeight || 720) : (sc.clientHeight || window.innerHeight || 720);
              var slotH = Math.max(360, Math.round(cH));
              for (var k = 0; k < cards.length; k++) {
                var card = cards[k];
                if (!card.classList.contains('gv-fb-reel-slot')) {
                  card.classList.add('gv-fb-reel-slot');
                }
                var h = card.getBoundingClientRect().height;
                if (h > 80 && h < slotH * 0.88 && card.dataset.gvSlotH !== String(slotH)) {
                  card.style.setProperty('min-height', slotH + 'px', 'important');
                  card.dataset.gvSlotH = String(slotH);
                }
              }
            } catch (e) {}
          }

          window.__gvFbApplyLock = fbApplyVideoQualityAndLock;

          function fbFastSnapToCard(sc, cards, idx) {
            if (!sc || !cards || cards.length === 0) return;
            var targetIdx = Math.max(0, Math.min(cards.length - 1, idx));
            var card = cards[targetIdx];
            var cTop = fbIsDocEl(sc) ? 0 : sc.getBoundingClientRect().top;
            var startY = fbGetScrollTop(sc);
            var targetY = Math.max(0, Math.round(startY + (card.getBoundingClientRect().top - cTop)));
            var dist = targetY - startY;

            if (fbRafId) {
              cancelAnimationFrame(fbRafId);
              fbRafId = 0;
            }
            markOptScrollBusy(1500);
            fbScheduleInstantPlay(card, cards);

            if (Math.abs(dist) < 4) {
              fbSetScrollTopRaw(sc, targetY);
              fbIsAnimating = false;
              fbNotifyPlatformScroll(sc);
              return;
            }

            fbIsAnimating = true;
            if (sc.classList) sc.classList.add('gv-animating');
            var startTs = (window.performance && performance.now) ? performance.now() : Date.now();
            var duration = 195;

            function step(nowTs) {
              var t = Math.min(1, ((nowTs || Date.now()) - startTs) / duration);
              var eased = 1 - Math.pow(1 - t, 3);
              fbSetScrollTopRaw(sc, startY + dist * eased);
              if (t < 1) {
                fbRafId = requestAnimationFrame(step);
              } else {
                fbRafId = 0;
                var finalY = document.contains(card)
                  ? Math.max(0, Math.round(fbGetScrollTop(sc) + (card.getBoundingClientRect().top - cTop)))
                  : targetY;
                fbSetScrollTopRaw(sc, finalY);
                if (sc.classList) sc.classList.remove('gv-animating');
                fbIsAnimating = false;
                fbNotifyPlatformScroll(sc);
                fbKickPlayCard(card, cards, fbPlayToken);
              }
            }
            fbRafId = requestAnimationFrame(step);
          }

          function fbIsOverlayTarget(target, sc) {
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

          var fg = { active: false, vertical: false, rejected: false, sx: 0, sy: 0, ly: 0, st: 0 };

          window.addEventListener('touchstart', function(e) {
            fg.active = false; fg.vertical = false; fg.rejected = false;
            if (window.__gvBatchScrolling || !isFbReelsRoute()) return;
            if (!e.touches || e.touches.length !== 1) return;
            if (fbIsOverlayTarget(e.target, fbCachedScroller)) return;
            var t = e.touches[0];
            fg.active = true;
            fg.sx = t.clientX;
            fg.sy = t.clientY;
            fg.ly = t.clientY;
            fg.st = Date.now();
            markOptScrollBusy(1500);
          }, { passive: true, capture: true });

          document.addEventListener('click', function(e) {
            if (!isFbReelsRoute() || !e.target || !e.target.closest) return;
            if (e.target.closest('button, a, [role="button"], input, textarea')) return;
            var card = e.target.closest('.gv-fb-reel-slot');
            if (!card) return;
            setTimeout(function() {
              var v = card.querySelector ? card.querySelector('video') : null;
              if (!v) return;
              fbUserPausedCard = v.paused ? card : null;
            }, 90);
          }, { passive: true, capture: true });

          // Zero DOM layout reads in touchmove = silky smooth Facebook Reels scrolling!
          window.addEventListener('touchmove', function(e) {
            markOptScrollBusy(1500);
            if (!fg.active || fg.rejected || window.__gvBatchScrolling) return;
            if (!e.touches || e.touches.length !== 1) return;
            var t = e.touches[0];
            var dx = t.clientX - fg.sx;
            var dy = t.clientY - fg.sy;
            fg.ly = t.clientY;
            if (!fg.vertical) {
              if (Math.abs(dx) < 6 && Math.abs(dy) < 6) return;
              if (Math.abs(dx) > Math.abs(dy) * 1.15) {
                fg.rejected = true;
                return;
              }
              fg.vertical = true;
            }
            if (e.cancelable) e.preventDefault();
          }, { passive: false, capture: true });

          function fbEndGesture() {
            if (!fg.active) return;
            var wasVertical = fg.vertical;
            var dy = fg.ly - fg.sy;
            var elapsed = Math.max(1, Date.now() - fg.st);
            var vel = dy / elapsed;
            fg.active = false; fg.vertical = false; fg.rejected = false;
            if (!wasVertical || window.__gvBatchScrolling || !isFbReelsRoute()) return;

            var videos = fbGetQualifyingVideos();
            if (videos.length === 0) return;
            var sc = fbGetScroller(videos);
            var cards = fbGetCards(sc, videos);
            if (cards.length < 2) return;
            var curIdx = fbGetActiveIdx(sc, cards);
            var nextIdx = curIdx;
            if (dy < -20 || (dy < -10 && vel < -0.14)) {
              nextIdx = Math.min(cards.length - 1, curIdx + 1);
            } else if (dy > 20 || (dy > 10 && vel > 0.14)) {
              nextIdx = Math.max(0, curIdx - 1);
            }
            fbFastSnapToCard(sc, cards, nextIdx);
          }
          window.addEventListener('touchend', fbEndGesture, { passive: true, capture: true });
          window.addEventListener('touchcancel', fbEndGesture, { passive: true, capture: true });

          window.addEventListener('wheel', function(e) {
            if (window.__gvBatchScrolling || !isFbReelsRoute()) return;
            if (Math.abs(e.deltaY || 0) < 6) return;
            var videos = fbGetQualifyingVideos();
            if (videos.length === 0) return;
            var sc = fbGetScroller(videos);
            if (fbIsOverlayTarget(e.target, sc)) return;
            var cards = fbGetCards(sc, videos);
            if (cards.length < 2) return;
            if (e.cancelable) e.preventDefault();
            var now = Date.now();
            if (now < fbWheelLockUntil) return;
            fbWheelLockUntil = now + 240;
            var curIdx = fbGetActiveIdx(sc, cards);
            fbFastSnapToCard(sc, cards, curIdx + (e.deltaY > 0 ? 1 : -1));
          }, { passive: false, capture: true });

          window.addEventListener('scroll', function() {
            if (window.__gvSyntheticScroll) return;
            markOptScrollBusy(1200);
            if (window.__gvBatchScrolling || fbIsAnimating || fg.active || !isFbReelsRoute()) return;
            if (fbAlignTimer) clearTimeout(fbAlignTimer);
            fbAlignTimer = setTimeout(function() {
              if (window.__gvBatchScrolling || fbIsAnimating || fg.active || !isFbReelsRoute()) return;
              var videos = fbGetQualifyingVideos();
              if (videos.length < 2) return;
              var sc = fbGetScroller(videos);
              var cards = fbGetCards(sc, videos);
              if (cards.length < 2) return;
              var idx = fbGetActiveIdx(sc, cards);
              var cTop = fbIsDocEl(sc) ? 0 : sc.getBoundingClientRect().top;
              if (Math.abs(cards[idx].getBoundingClientRect().top - cTop) > 12) {
                fbFastSnapToCard(sc, cards, idx);
              }
            }, 180);
          }, { passive: true, capture: true });
        }

        window.__gvOptimizePlatform = function() {
          try {
            if (window.__gvFbApplyLock) window.__gvFbApplyLock();
            var now = Date.now();
            if (now < optScrollBusyUntil || now - lastOptScanAt < 1100) return;
            lastOptScanAt = now;

            hideAppStoreLinks();
            hidePromoDialogs();

            var candidates = document.querySelectorAll('a, button, [role="button"], [role="link"]');
            for (var i = 0; i < candidates.length; i++) {
              var el = candidates[i];
              if (el.dataset.gvHidden === '1') continue;
              if (el.children && el.children.length > 2) continue;
              var raw = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
              if (raw.length === 0 || raw.length > 90) continue;
              var lower = raw.toLowerCase();
              if (exactPromptTexts[lower] || promoPhraseRegex.test(raw)) {
                hidePrompt(el);
              }
            }

            // Ensure inline playback without thrashing preload=auto on background Reels videos
            var videos = document.querySelectorAll('video');
            for (var j = 0; j < videos.length; j++) {
              var vid = videos[j];
              if (!vid.hasAttribute('playsinline')) {
                vid.setAttribute('playsinline', '');
                vid.setAttribute('webkit-playsinline', '');
              }
              if (PLATFORM_ID !== 'fb' && !vid.hasAttribute('preload')) {
                vid.setAttribute('preload', 'auto');
                try { vid.preload = 'auto'; } catch (err) {}
              }
            }
          } catch (e) {}
        };

        window.__gvOptimizePlatform();

        if (!window.__gvObserver_$platformId && document.body) {
          window.__gvObserver_$platformId = true;
          var oTimer = null;
          new MutationObserver(function() {
            if (oTimer) return;
            oTimer = setTimeout(function() {
              oTimer = null;
              window.__gvOptimizePlatform();
            }, 650);
          }).observe(document.body, { childList: true, subtree: true });
        }

        // Strict Reel / Shorts / Spotlight scroll-only star tracker
        if (!window.__gvReelTracker_$platformId) {
          window.__gvReelTracker_$platformId = true;
          var vidSeq = 0;
          var rewardedKeys = Object.create(null);
          var rewardedCount = 0;
          var lastActiveKey = null;
          var wasOnShortForm = false;
          var lastUserScrollAt = 0;
          var lastAwardAt = 0;
          var touchStartY = null;
          var lastTouchY = null;
          var pointerDown = false;
          var lastPointerY = null;

          function getLocationParts() {
            var path = ((window.location && window.location.pathname) || '').toLowerCase();
            var host = ((window.location && window.location.hostname) || '').toLowerCase();
            var search = (window.location && window.location.search) || '';
            return { path: path, host: host, search: search };
          }

          function hasTallVerticalVideo() {
            var vh = window.innerHeight || 800;
            var videos = document.querySelectorAll('video');
            for (var i = 0; i < videos.length; i++) {
              var r = videos[i].getBoundingClientRect();
              if (r.height >= vh * 0.50 && r.height >= r.width * 1.05 && r.bottom > vh * 0.2 && r.top < vh * 0.8) {
                return true;
              }
            }
            return false;
          }

          function isShortFormPath() {
            var loc = getLocationParts();
            if (PLATFORM_ID === 'yt') {
              return loc.path.indexOf('/shorts') === 0 || loc.path.indexOf('/shorts/') !== -1;
            }
            if (PLATFORM_ID === 'fb') {
              if (
                loc.path.indexOf('/reel') !== -1 ||
                loc.path.indexOf('/share/r/') !== -1 ||
                loc.path.indexOf('/share/v/') !== -1 ||
                loc.host === 'fb.watch'
              ) {
                return true;
              }
              if (loc.path.indexOf('/watch') !== -1 || loc.path.indexOf('/videos/') !== -1) {
                return hasTallVerticalVideo();
              }
              return false;
            }
            if (PLATFORM_ID === 'sc') {
              return loc.path.indexOf('/spotlight') === 0 ||
                loc.path.indexOf('/spotlight/') !== -1 ||
                loc.path.indexOf('/s/') === 0 ||
                loc.path.indexOf('/t/') === 0;
            }
            return loc.path.indexOf('/reels') !== -1 || loc.path.indexOf('/reel/') !== -1;
          }

          function hasRecentUserScroll() {
            return lastUserScrollAt > 0 && (Date.now() - lastUserScrollAt) <= 8000;
          }

          function awardOneStar(key) {
            if (window.__gvBatchScrolling) return false;
            var now = Date.now();
            if (!hasRecentUserScroll() || now - lastAwardAt < 450) return false;
            lastAwardAt = now;
            if (window.GramViewBridge && window.GramViewBridge.onReelWatchTick) {
              window.GramViewBridge.onReelWatchTick(5, key);
            }
            return true;
          }

          function scheduleChecks() {
            setTimeout(evaluateCenteredShort, 120);
            setTimeout(evaluateCenteredShort, 420);
            setTimeout(evaluateCenteredShort, 850);
            setTimeout(evaluateCenteredShort, 1400);
          }

          function markUserScrolled() {
            if (window.__gvBatchScrolling || window.__gvSyntheticScroll) return;
            if (!isShortFormPath()) return;
            lastUserScrollAt = Date.now();
            scheduleChecks();
          }

          window.addEventListener('scroll', markUserScrolled, { passive: true, capture: true });
          window.addEventListener('scrollend', function() {
            if (isShortFormPath()) scheduleChecks();
          }, { passive: true, capture: true });
          window.addEventListener('wheel', function(e) {
            var dy = e && typeof e.deltaY === 'number' ? Math.abs(e.deltaY) : 60;
            if (dy > 5) markUserScrolled();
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
                markUserScrolled();
              }
            }
          }, { passive: true, capture: true });
          window.addEventListener('touchend', function() {
            var moved = touchStartY !== null && lastTouchY !== null && Math.abs(lastTouchY - touchStartY) > 14;
            touchStartY = null;
            lastTouchY = null;
            if (moved && isShortFormPath()) {
              lastUserScrollAt = Date.now();
              scheduleChecks();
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
            if (step > 8) markUserScrolled();
          }, { passive: true, capture: true });
          window.addEventListener('pointerup', function() {
            pointerDown = false;
            lastPointerY = null;
          }, { passive: true, capture: true });

          // Support Next/Previous reel button taps inside Shorts/Reels players
          document.addEventListener('click', function(e) {
            if (!isShortFormPath()) return;
            var btn = e.target && e.target.closest ? e.target.closest('button, [role="button"]') : null;
            if (!btn) return;
            var label = ((btn.getAttribute('aria-label') || '') + ' ' + (btn.innerText || '')).toLowerCase();
            if (label.indexOf('next') !== -1 || label.indexOf('previous') !== -1 || label.indexOf('down') !== -1) {
              lastUserScrollAt = Date.now();
              scheduleChecks();
            }
          }, { passive: true, capture: true });

          // Hook SPA route changes (crucial for YouTube Shorts & Facebook Reels!)
          try {
            var origPush = history.pushState;
            if (typeof origPush === 'function') {
              history.pushState = function() {
                var ret = origPush.apply(this, arguments);
                scheduleChecks();
                if (window.__gvOptimizePlatform) setTimeout(window.__gvOptimizePlatform, 180);
                return ret;
              };
            }
            var origReplace = history.replaceState;
            if (typeof origReplace === 'function') {
              history.replaceState = function() {
                var ret = origReplace.apply(this, arguments);
                scheduleChecks();
                if (window.__gvOptimizePlatform) setTimeout(window.__gvOptimizePlatform, 180);
                return ret;
              };
            }
          } catch (e) {}

          window.addEventListener('popstate', scheduleChecks, { passive: true });
          window.addEventListener('hashchange', scheduleChecks, { passive: true });
          window.addEventListener('yt-navigate-finish', function() {
            scheduleChecks();
            if (window.__gvOptimizePlatform) setTimeout(window.__gvOptimizePlatform, 150);
          }, { passive: true });

          function collectAllVideos(root, out) {
            if (!root || !root.querySelectorAll) return;
            var list = root.querySelectorAll('video');
            for (var i = 0; i < list.length; i++) out.push(list[i]);
            var all = root.querySelectorAll('*');
            for (var j = 0; j < all.length; j++) {
              if (all[j].shadowRoot) collectAllVideos(all[j].shadowRoot, out);
            }
          }

          function findCenteredVideo() {
            var videos = [];
            collectAllVideos(document, videos);
            var vh = window.innerHeight || 800;
            var bestVideo = null;
            var bestOverlap = 0;
            for (var i = 0; i < videos.length; i++) {
              var v = videos[i];
              if (!v.dataset.gvVidId) v.dataset.gvVidId = 'v' + (++vidSeq);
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

          function getQueryParam(search, name) {
            try {
              var params = new URLSearchParams(search || '');
              return params.get(name) || '';
            } catch (e) {
              return '';
            }
          }

          function resolveUrlShortId() {
            var loc = getLocationParts();
            if (PLATFORM_ID === 'yt') {
              var ytMatch = (window.location.pathname || '').match(/\/shorts\/([^\/?#]+)/i);
              if (ytMatch && ytMatch[1]) return 'yt_reel_' + ytMatch[1];
            } else if (PLATFORM_ID === 'fb') {
              var path = window.location.pathname || '';
              var fbMatch = path.match(/\/reels?\/([^\/?#]+)/i) || path.match(/\/share\/r\/([^\/?#]+)/i) || path.match(/\/videos\/([^\/?#]+)/i);
              if (fbMatch && fbMatch[1] && fbMatch[1].toLowerCase() !== 'videos') {
                return 'fb_reel_' + fbMatch[1];
              }
              var qv = getQueryParam(loc.search, 'v') || getQueryParam(loc.search, 'reel_id') || getQueryParam(loc.search, 'fbid');
              if (qv) return 'fb_reel_' + qv;
            } else if (PLATFORM_ID === 'sc') {
              var scMatch = (window.location.pathname || '').match(/\/(?:spotlight|s|t)\/([^\/?#]+)/i);
              if (scMatch && scMatch[1]) return 'sc_reel_' + scMatch[1];
            }
            return null;
          }

          function resolveShortKey(video) {
            // 1. Prefer stable URL ID (reliable even while YouTube/Facebook video buffers during swipe!)
            var urlId = resolveUrlShortId();
            if (urlId) return urlId;

            if (!video) return null;

            // 2. Look for a nearby reel permalink inside the active reel container (great for Facebook & Snapchat!)
            var vh = window.innerHeight || 800;
            var holder = video.parentElement;
            while (holder && holder !== document.body && holder !== document.documentElement) {
              var hRect = holder.getBoundingClientRect ? holder.getBoundingClientRect() : null;
              if (hRect && hRect.height >= vh * 0.45) break;
              holder = holder.parentElement;
            }

            if (holder && holder.querySelectorAll) {
              var sel = PLATFORM_ID === 'fb'
                ? 'a[href*="/reel/"], a[href*="/share/r/"], a[href*="/share/v/"]'
                : 'a[href*="/spotlight/"], a[href*="/shorts/"], a[href*="/reel/"]';
              var reelLinks = holder.querySelectorAll(sel);
              for (var r = 0; r < reelLinks.length; r++) {
                var href = reelLinks[r].getAttribute('href') || '';
                var m = href.match(/\/(?:reels?|shorts|spotlight)\/([^\/?#]+)/i) || href.match(/\/share\/[rv]\/([^\/?#]+)/i);
                if (m && m[1]) return PLATFORM_ID + '_reel_' + m[1];
              }
            }

            // 3. Prefer stable media poster/source URL (strip query string) to avoid lazy caption double-counts
            var mediaRaw = video.poster || video.currentSrc || video.src || '';
            if (mediaRaw && mediaRaw.indexOf('blob:') !== 0) {
              mediaRaw = mediaRaw.split('?')[0];
            }
            if (mediaRaw.length > 5) {
              var hash = 0;
              for (var i = 0; i < mediaRaw.length; i++) {
                hash = ((hash << 5) - hash) + mediaRaw.charCodeAt(i);
                hash |= 0;
              }
              return PLATFORM_ID + '_item_' + Math.abs(hash);
            }
            return PLATFORM_ID + '_node_' + (video.dataset.gvVidId || '0');
          }

          function hasShortPlayerPresent() {
            if (findCenteredVideo()) return true;
            if (PLATFORM_ID === 'yt') {
              return !!(document.querySelector('ytm-reel-video-renderer, #player-container-id, ytm-shorts-player-controls') && resolveUrlShortId());
            }
            if (PLATFORM_ID === 'fb') {
              return !!resolveUrlShortId();
            }
            return false;
          }

          function evaluateCenteredShort() {
            try {
              var onShort = isShortFormPath();
              if (!onShort) {
                wasOnShortForm = false;
                lastActiveKey = null;
                if (window.GramViewBridge && window.GramViewBridge.onReelStateChanged) {
                  window.GramViewBridge.onReelStateChanged(false);
                }
                return;
              }

              if (!wasOnShortForm) {
                wasOnShortForm = true;
                lastActiveKey = null;
              }

              var video = findCenteredVideo();
              var playerPresent = !!video || hasShortPlayerPresent();
              if (window.GramViewBridge && window.GramViewBridge.onReelStateChanged) {
                window.GramViewBridge.onReelStateChanged(playerPresent);
              }
              if (!playerPresent) return;

              var key = resolveShortKey(video);
              if (!key) return;

              // First reel seen on entering Shorts/Reels/Spotlight establishes baseline (no free idle star)
              if (lastActiveKey === null) {
                lastActiveKey = key;
                rewardedKeys[key] = true;
                rewardedCount++;
                return;
              }

              if (key !== lastActiveKey) {
                if (!hasRecentUserScroll()) {
                  // URL/DOM shifted without user scrolling: update baseline without awarding
                  lastActiveKey = key;
                  return;
                }
                if (!rewardedKeys[key]) {
                  if (awardOneStar(key)) {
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

          setInterval(evaluateCenteredShort, 350);
        }
      })();
    """.trimIndent()
  }
}
