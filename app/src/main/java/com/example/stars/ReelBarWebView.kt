package com.example.stars

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.webview.InstagramWebConfig
import com.example.webview.ReelWatchTickEvent
import kotlinx.coroutines.delay

private val HeaderBarBg = Color(0xFF12131A)
private val HeaderPillBg = Color(0xFF232531)
private val HeaderPillBorder = Color(0xFF333646)
private val StarPink = Color(0xFFFF4D7D)
private val ActiveGreen = Color(0xFF34D399)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ReelBarWebView(
  reloadTrigger: Int,
  fallbackStarsCount: Int,
  isReelActivelyPlaying: Boolean,
  showEarnedPulse: Boolean,
  isPlatformBarExpanded: Boolean,
  onTogglePlatformBar: () -> Unit,
  onShareClick: () -> Unit,
  pendingBarTicks: List<ReelWatchTickEvent>,
  onPendingBarTicksDispatched: (List<String>) -> Unit,
  onBarTickOutcome: (String, Boolean) -> Unit,
  onEmbeddedAvailabilityChanged: (Boolean) -> Unit,
  onOpenPortal: (String) -> Unit,
  onWebViewReady: (WebView) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val barUrl = remember { StarWinConfig.buildReelBarUrl() }
  var embeddedReady by remember { mutableStateOf(false) }
  var useNativeFallback by remember { mutableStateOf(false) }
  var mainFrameFailed by remember { mutableStateOf(false) }

  val latestOnBarTickOutcome by rememberUpdatedState(onBarTickOutcome)
  val latestOnEmbeddedChanged by rememberUpdatedState(onEmbeddedAvailabilityChanged)
  val latestOnOpenPortal by rememberUpdatedState(onOpenPortal)
  val latestOnPendingBarTicksDispatched by rememberUpdatedState(onPendingBarTicksDispatched)

  LaunchedEffect(reloadTrigger, embeddedReady, useNativeFallback) {
    if (!embeddedReady && !useNativeFallback) {
      delay(6000L)
      if (!embeddedReady) {
        useNativeFallback = true
        latestOnEmbeddedChanged(false)
      }
    }
  }

  val webView = remember {
    WebView(context).apply {
      layoutParams =
        ViewGroup.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT,
        )
      setBackgroundColor(android.graphics.Color.parseColor("#12131A"))
      isVerticalScrollBarEnabled = false
      isHorizontalScrollBarEnabled = false
      overScrollMode = View.OVER_SCROLL_NEVER

      val cookieManager = CookieManager.getInstance()
      cookieManager.setAcceptCookie(true)
      cookieManager.setAcceptThirdPartyCookies(this, true)

      settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        useWideViewPort = true
        loadWithOverviewMode = true
        setSupportZoom(false)
        builtInZoomControls = false
        javaScriptCanOpenWindowsAutomatically = true
        setSupportMultipleWindows(true)
        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        cacheMode = WebSettings.LOAD_DEFAULT
        userAgentString = InstagramWebConfig.MOBILE_CHROME_USER_AGENT
      }

      addJavascriptInterface(
        object {
          @JavascriptInterface
          fun requestOpenPortal(url: String?) {
            val target =
              url?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                ?: StarWinConfig.SITE_BASE_URL
            post { latestOnOpenPortal(target) }
          }

          @JavascriptInterface
          fun onBarPageValidated(isValidCompactBar: Boolean) {
            post {
              if (isValidCompactBar && !mainFrameFailed) {
                useNativeFallback = false
                embeddedReady = true
                latestOnEmbeddedChanged(true)
              } else {
                embeddedReady = false
                useNativeFallback = true
                latestOnEmbeddedChanged(false)
              }
            }
          }

          @JavascriptInterface
          fun onBarTickOutcome(eventId: String?, stateChanged: Boolean) {
            val id = eventId?.takeIf { it.isNotBlank() } ?: return
            post { latestOnBarTickOutcome(id, stateChanged) }
          }
        },
        "StarWinHostBridge",
      )

      fun fallbackToNative() {
        mainFrameFailed = true
        embeddedReady = false
        useNativeFallback = true
        latestOnEmbeddedChanged(false)
      }

      webViewClient =
        object : WebViewClient() {
          override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
            mainFrameFailed = false
          }

          override fun onPageCommitVisible(view: WebView?, url: String?) {
            super.onPageCommitVisible(view, url)
            view?.evaluateJavascript(HIDE_NETLIFY_BADGE_JS, null)
            view?.evaluateJavascript(BAR_BRIDGE_JS, null)
          }

          override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?,
          ): WebResourceResponse? {
            if (isNetlifyOverlayRequest(request)) {
              return emptyBlockedResponse()
            }
            return super.shouldInterceptRequest(view, request)
          }

          override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?,
          ): Boolean {
            val url = request?.url?.toString() ?: return false
            if (!url.contains("mode=reel-bar")) {
              onOpenPortal(url)
              return true
            }
            return false
          }

          override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            val current = url.orEmpty()
            if (mainFrameFailed || !current.contains("mode=reel-bar")) {
              fallbackToNative()
              return
            }
            InstagramWebConfig.flushCookiesSafely()
            view?.evaluateJavascript(HIDE_NETLIFY_BADGE_JS, null)
            view?.evaluateJavascript(BAR_BRIDGE_JS, null)
          }

          override fun onReceivedHttpError(
            view: WebView?,
            request: WebResourceRequest?,
            errorResponse: WebResourceResponse?,
          ) {
            super.onReceivedHttpError(view, request, errorResponse)
            if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 400) {
              fallbackToNative()
            }
          }

          override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?,
          ) {
            super.onReceivedError(view, request, error)
            if (request?.isForMainFrame == true) {
              fallbackToNative()
            }
          }
        }

      webChromeClient =
        object : WebChromeClient() {
          override fun onCreateWindow(
            view: WebView?,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message?,
          ): Boolean {
            val hitUrl = view?.hitTestResult?.extra
            val targetUrl =
              if (!hitUrl.isNullOrBlank() && hitUrl.startsWith("http")) {
                hitUrl
              } else {
                StarWinConfig.SITE_BASE_URL
              }
            onOpenPortal(targetUrl)
            return false
          }
        }

      loadUrl(barUrl)
    }
  }

  LaunchedEffect(embeddedReady, pendingBarTicks) {
    if (embeddedReady && !useNativeFallback && pendingBarTicks.isNotEmpty()) {
      delay(250L)
      pendingBarTicks.forEach { tick ->
        webView.evaluateJavascript(
          StarWinConfig.buildReelWatchTickScript(
            seconds = tick.seconds,
            reelId = tick.reelId,
            eventId = tick.eventId,
            reportToHostBridge = true,
          ),
          null,
        )
      }
      latestOnPendingBarTicksDispatched(pendingBarTicks.map { it.eventId })
    }
  }

  LaunchedEffect(reloadTrigger) {
    if (reloadTrigger > 0) {
      embeddedReady = false
      useNativeFallback = false
      mainFrameFailed = false
      latestOnEmbeddedChanged(false)
      webView.loadUrl(barUrl)
    }
  }

  DisposableEffect(webView) {
    onWebViewReady(webView)
    onDispose {
      InstagramWebConfig.flushCookiesSafely()
      webView.stopLoading()
      webView.destroy()
    }
  }

  DisposableEffect(lifecycleOwner, webView) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> webView.onResume()
        Lifecycle.Event.ON_PAUSE -> {
          InstagramWebConfig.flushCookiesSafely()
          webView.onPause()
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  Surface(
    modifier = modifier.fillMaxWidth().height(42.dp).testTag("website_reel_bar"),
    color = if (embeddedReady && !useNativeFallback) Color.White else HeaderBarBg,
  ) {
    Box(modifier = Modifier.fillMaxSize()) {
      AndroidView(
        factory = { webView },
        modifier = Modifier.fillMaxSize().testTag("website_reel_bar_webview"),
      )

      if (!embeddedReady || useNativeFallback) {
        NativeReelStarsFallbackBar(
          starsCount = fallbackStarsCount,
          isReelActivelyPlaying = isReelActivelyPlaying,
          showEarnedPulse = showEarnedPulse,
          isPlatformBarExpanded = isPlatformBarExpanded,
          onTogglePlatformBar = onTogglePlatformBar,
          onShareClick = onShareClick,
          onOpenSiteClick = { onOpenPortal(StarWinConfig.SITE_BASE_URL) },
          onStarsClick = { onOpenPortal(StarWinConfig.SITE_BASE_URL) },
        )
      } else {
        Row(
          modifier =
            Modifier.align(Alignment.CenterEnd)
              .background(Color.White)
              .padding(start = 4.dp, end = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          PlatformBarToggleChip(
            expanded = isPlatformBarExpanded,
            onDarkBackground = false,
            onClick = onTogglePlatformBar,
          )
          ShareBarChip(
            onDarkBackground = false,
            onClick = onShareClick,
          )
        }
      }

      HorizontalDivider(
        modifier = Modifier.align(Alignment.BottomCenter),
        thickness = 1.dp,
        color = Color(0xFF232533),
      )
    }
  }
}

@Composable
private fun ShareBarChip(
  onDarkBackground: Boolean,
  onClick: () -> Unit,
) {
  Box(
    modifier =
      Modifier.height(38.dp)
        .padding(start = 2.dp, end = 2.dp)
        .clip(RoundedCornerShape(9.dp))
        .clickable(onClick = onClick)
        .testTag("top_bar_share_button"),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = RoundedCornerShape(9.dp),
      color = if (onDarkBackground) Color(0xFF1F2638) else Color(0xFF141824),
      border =
        BorderStroke(
          1.4.dp,
          if (onDarkBackground) Color(0xFF5A6585) else Color(0xFF0A0D14),
        ),
      modifier = Modifier.size(32.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Rounded.Share,
          contentDescription = stringResource(R.string.cd_share_app_link),
          tint = Color.White,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

@Composable
private fun PlatformBarToggleChip(
  expanded: Boolean,
  onDarkBackground: Boolean,
  onClick: () -> Unit,
) {
  Box(
    modifier =
      Modifier.height(38.dp)
        .width(26.dp)
        .clip(CircleShape)
        .clickable(onClick = onClick)
        .testTag("toggle_platform_bar_button"),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier =
        Modifier.size(22.dp)
          .clip(CircleShape)
          .background(if (onDarkBackground) Color(0xFF272A38) else Color(0xFFE9EBF2)),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector =
          if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
        contentDescription =
          stringResource(
            if (expanded) R.string.cd_toggle_platforms_hide else R.string.cd_toggle_platforms_show
          ),
        tint = if (onDarkBackground) Color.White else Color(0xFF1F2330),
        modifier = Modifier.size(16.dp),
      )
    }
  }
}

@Composable
private fun LiveStarCounterPill(
  starsCount: Int,
  showEarnedPulse: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val starScale by
    animateFloatAsState(
      targetValue = if (showEarnedPulse) 1.24f else 1f,
      animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
      label = "live_star_pulse",
    )

  Surface(
    shape = RoundedCornerShape(50),
    color = HeaderPillBg,
    border = BorderStroke(1.dp, if (showEarnedPulse) StarPink else HeaderPillBorder),
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(50))
        .clickable(onClick = onClick)
        .testTag("live_star_count_pill"),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.Star,
        contentDescription = stringResource(R.string.cd_star_icon),
        tint = StarPink,
        modifier = Modifier.size(15.dp).scale(starScale),
      )
      Spacer(modifier = Modifier.width(4.dp))
      Text(
        text = starsCount.toString(),
        color = Color.White,
        style =
          MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
          ),
        maxLines = 1,
      )
      AnimatedVisibility(
        visible = showEarnedPulse,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut(),
      ) {
        Text(
          text = " " + stringResource(R.string.star_earned_badge),
          color = StarPink,
          style =
            MaterialTheme.typography.labelSmall.copy(
              fontWeight = FontWeight.ExtraBold,
              fontSize = 11.sp,
            ),
        )
      }
    }
  }
}

@Composable
private fun NativeReelStarsFallbackBar(
  starsCount: Int,
  isReelActivelyPlaying: Boolean,
  showEarnedPulse: Boolean,
  isPlatformBarExpanded: Boolean,
  onTogglePlatformBar: () -> Unit,
  onShareClick: () -> Unit,
  onOpenSiteClick: () -> Unit,
  onStarsClick: () -> Unit,
) {
  val starScale by
    animateFloatAsState(
      targetValue = if (showEarnedPulse) 1.24f else 1f,
      animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
      label = "fallback_star_pulse",
    )

  Row(
    modifier =
      Modifier.fillMaxSize()
        .background(HeaderBarBg)
        .padding(horizontal = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(
        imageVector = Icons.Rounded.Star,
        contentDescription = stringResource(R.string.cd_star_icon),
        tint = StarPink,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = stringResource(R.string.reel_stars_title),
        color = Color(0xFFF3F4F8),
        style =
          MaterialTheme.typography.titleSmall.copy(
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
          ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (isReelActivelyPlaying) {
        Spacer(modifier = Modifier.width(6.dp))
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(ActiveGreen))
      }
    }

    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      PlatformBarToggleChip(
        expanded = isPlatformBarExpanded,
        onDarkBackground = true,
        onClick = onTogglePlatformBar,
      )
      ShareBarChip(
        onDarkBackground = true,
        onClick = onShareClick,
      )
      Surface(
        shape = RoundedCornerShape(50),
        color = HeaderPillBg,
        border = BorderStroke(1.dp, HeaderPillBorder),
        modifier =
          Modifier.minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onOpenSiteClick)
            .testTag("open_starwin_site_button"),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = stringResource(R.string.cd_open_site_icon),
            tint = Color(0xFFD0D4E4),
            modifier = Modifier.size(14.dp),
          )
          Spacer(modifier = Modifier.width(5.dp))
          Text(
            text = stringResource(R.string.open_site_button),
            color = Color.White,
            style =
              MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.ExtraBold,
                fontSize = 10.sp,
                letterSpacing = (-0.2).sp,
              ),
            maxLines = 1,
          )
        }
      }

      Surface(
        shape = RoundedCornerShape(50),
        color = HeaderPillBg,
        border = BorderStroke(1.dp, if (showEarnedPulse) StarPink else HeaderPillBorder),
        modifier =
          Modifier.minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onStarsClick)
            .testTag("star_count_pill"),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Star,
            contentDescription = stringResource(R.string.cd_star_icon),
            tint = StarPink,
            modifier = Modifier.size(15.dp).scale(starScale),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = starsCount.toString(),
            color = Color.White,
            style =
              MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
              ),
            maxLines = 1,
          )
          AnimatedVisibility(
            visible = showEarnedPulse,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
          ) {
            Text(
              text = " " + stringResource(R.string.star_earned_badge),
              color = StarPink,
              style =
                MaterialTheme.typography.labelSmall.copy(
                  fontWeight = FontWeight.ExtraBold,
                  fontSize = 11.sp,
                ),
            )
          }
        }
      }
    }
  }
}

fun isNetlifyOverlayRequest(request: WebResourceRequest?): Boolean {
  val uri = request?.url ?: return false
  val host = uri.host?.lowercase().orEmpty()
  val path = uri.path?.lowercase().orEmpty()
  return host == "netlify.com" ||
    host.endsWith(".netlify.com") ||
    host.contains("netlify-cdp") ||
    path.startsWith("/.netlify/scripts") ||
    path.startsWith("/.netlify/drawer")
}

fun emptyBlockedResponse(): WebResourceResponse =
  WebResourceResponse("text/javascript", "UTF-8", ByteArrayInputStream(ByteArray(0)))

// Hides Netlify's injected "Powered by Netlify" floating badge (including Shadow DOM, closed hosts,
// and iframes) so it never covers the StarWin red star button in the top bar or website corner.
val HIDE_NETLIFY_BADGE_JS =
  """
  (function() {
    if (window.__gvNetlifyHiderInstalled) {
      if (window.__gvHideNetlifyBadges) window.__gvHideNetlifyBadges();
      return;
    }
    window.__gvNetlifyHiderInstalled = true;

    try {
      var style = document.createElement('style');
      style.id = 'gv-hide-netlify-style';
      style.textContent = [
        'a[href*="netlify.com"], [id*="netlify"], [class*="netlify"], iframe[src*="netlify"], netlify-drawer, [data-netlify-drawer] { display: none !important; visibility: hidden !important; opacity: 0 !important; width: 0 !important; height: 0 !important; pointer-events: none !important; }'
      ].join('\n');
      (document.head || document.documentElement).appendChild(style);
    } catch (e) {}

    function hideEl(el, hostEl) {
      try {
        el.style.setProperty('display', 'none', 'important');
        el.style.setProperty('visibility', 'hidden', 'important');
        el.style.setProperty('opacity', '0', 'important');
        el.style.setProperty('width', '0px', 'important');
        el.style.setProperty('height', '0px', 'important');
        el.style.setProperty('pointer-events', 'none', 'important');
        if (hostEl) {
          hostEl.style.setProperty('display', 'none', 'important');
          hostEl.style.setProperty('pointer-events', 'none', 'important');
        }
      } catch (e) {}
    }

    function scanRoot(root) {
      if (!root || !root.querySelectorAll) return;
      var els = root.querySelectorAll('*');
      for (var i = 0; i < els.length; i++) {
        var el = els[i];
        if (el.shadowRoot) {
          scanRoot(el.shadowRoot);
        }
        var tag = (el.tagName || '').toLowerCase();
        if (tag === 'html' || tag === 'body' || tag === 'head' || tag === 'script' || tag === 'style' || tag === 'link') continue;

        var href = (el.getAttribute && (el.getAttribute('href') || el.getAttribute('src'))) || '';
        var id = (el.id || '') + ' ' + (typeof el.className === 'string' ? el.className : '');
        var txt = (el.innerText || el.textContent || '').trim().toLowerCase();

        var isNetlifyBadge =
          tag.indexOf('netlify') !== -1 ||
          href.toLowerCase().indexOf('netlify.com') !== -1 ||
          id.toLowerCase().indexOf('netlify') !== -1 ||
          txt === 'powered by netlify' ||
          (txt.indexOf('powered by netlify') !== -1 && txt.length <= 45);

        if (isNetlifyBadge) {
          hideEl(el, root.host);
        }
      }

      // Catch closed-Shadow-DOM Netlify Drawer host injected outside #root / #app
      try {
        var appRoot = document.getElementById('root') || document.getElementById('app') || document.getElementById('__next');
        if (appRoot) {
          var parents = [document.documentElement, document.body];
          for (var p = 0; p < parents.length; p++) {
            var parent = parents[p];
            if (!parent || !parent.children) continue;
            for (var c = 0; c < parent.children.length; c++) {
              var child = parent.children[c];
              var cTag = (child.tagName || '').toLowerCase();
              if (cTag === 'head' || cTag === 'body' || cTag === 'script' || cTag === 'style' || cTag === 'link') continue;
              if (child === appRoot || child.contains(appRoot)) continue;
              var cText = (child.textContent || '').toLowerCase();
              if (cText.indexOf('starwin') !== -1) continue;
              var cs = window.getComputedStyle ? window.getComputedStyle(child) : null;
              var isFixedOverlay = cs && cs.position === 'fixed';
              var isNetlifyEl = cTag.indexOf('netlify') !== -1 || cText.indexOf('powered by netlify') !== -1;
              var isEmptyClosedShadowHost = cTag.indexOf('-') !== -1 && child.innerHTML === '' && cText.trim() === '';
              if (isNetlifyEl || (isFixedOverlay && isEmptyClosedShadowHost)) {
                hideEl(child, null);
              }
            }
          }
        }
      } catch (e) {}
    }

    window.__gvHideNetlifyBadges = function() {
      try {
        scanRoot(document);
      } catch (e) {}
    };

    window.__gvHideNetlifyBadges();
    setTimeout(window.__gvHideNetlifyBadges, 100);
    setTimeout(window.__gvHideNetlifyBadges, 400);
    setTimeout(window.__gvHideNetlifyBadges, 1000);
    setTimeout(window.__gvHideNetlifyBadges, 2000);

    var nTimer = null;
    var nObserver = new MutationObserver(function() {
      if (nTimer) return;
      nTimer = setTimeout(function() {
        nTimer = null;
        window.__gvHideNetlifyBadges();
      }, 150);
    });
    if (document.documentElement) {
      nObserver.observe(document.documentElement, { childList: true, subtree: true });
    }
  })();
  """.trimIndent()

private val BAR_BRIDGE_JS =
  """
  (function() {
    function injectCompactHeaderStyle() {
      try {
        if (!document.getElementById('gv-compact-bar-style')) {
          var s = document.createElement('style');
          s.id = 'gv-compact-bar-style';
          s.textContent = [
            'html, body { box-sizing: border-box !important; margin: 0 !important; padding: 0 !important; width: 100% !important; max-width: 100% !important; height: 42px !important; min-height: 0 !important; max-height: 42px !important; overflow: hidden !important; background: #FFFFFF !important; }',
            '#root, #app { box-sizing: border-box !important; margin: 0 !important; padding-top: 0 !important; padding-bottom: 0 !important; padding-right: 76px !important; min-height: 0 !important; max-height: 42px !important; max-width: 100% !important; overflow: hidden !important; background: #FFFFFF !important; }',
            'main, header, header > div, #root > div, #app > div { box-sizing: border-box !important; min-height: 0 !important; padding-top: 0 !important; padding-bottom: 0 !important; max-height: 42px !important; max-width: 100% !important; }'
          ].join('\n');
          (document.head || document.documentElement).appendChild(s);
        }
      } catch (e) {}
    }

    function updatePlayGamesLabel(root) {
      try {
        if (!root) return;
        var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, null);
        var node;
        while ((node = walker.nextNode())) {
          var val = (node.nodeValue || '').trim();
          if (val === 'Play Games' || val === 'Tap Play Games & Earn') {
            if (val !== 'Tap Play Games & Earn') {
              node.nodeValue = 'Tap Play Games & Earn';
            }
            var parent = node.parentElement;
            if (parent) {
              parent.style.setProperty('font-weight', '800', 'important');
              parent.style.setProperty('color', '#0F172A', 'important');
              parent.style.setProperty('font-size', '10.5px', 'important');
              parent.style.setProperty('letter-spacing', '-0.25px', 'important');
              parent.style.setProperty('white-space', 'nowrap', 'important');
            }
            var btn = parent && parent.closest ? parent.closest('a, button, [role="button"]') : parent;
            if (btn) {
              btn.style.setProperty('padding-left', '6px', 'important');
              btn.style.setProperty('padding-right', '6px', 'important');
              btn.style.setProperty('gap', '3px', 'important');
              btn.style.setProperty('white-space', 'nowrap', 'important');
              btn.style.setProperty('flex', '0 0 auto', 'important');
            }
          }
        }
      } catch (e) {}
    }

    function repositionStarButtonNextToTitle() {
      try {
        injectCompactHeaderStyle();
        if (window.__gvHideNetlifyBadges) window.__gvHideNetlifyBadges();
        var appRoot = document.getElementById('root') || document.getElementById('app') || document.body;
        if (!appRoot) return;
        updatePlayGamesLabel(appRoot);

        // Find the element containing "StarWin Arena" or "Reel Stars"
        var titleEl = null;
        var all = appRoot.querySelectorAll('*');
        for (var i = 0; i < all.length; i++) {
          var el = all[i];
          var txt = (el.textContent || '').trim();
          if ((txt.toLowerCase().indexOf('starwin') !== -1 || txt.toLowerCase().indexOf('reel stars') !== -1) &&
              txt.length <= 28 && el.children.length <= 2) {
            if (!titleEl || txt.length <= (titleEl.textContent || '').trim().length) {
              titleEl = el;
            }
          }
        }
        if (!titleEl) return;

        // Walk up from titleEl to find the top bar flex container
        var barRow = titleEl.parentElement;
        while (barRow && barRow !== document.body && barRow !== document.documentElement) {
          var cs = window.getComputedStyle(barRow);
          var rect = barRow.getBoundingClientRect();
          if (cs && (cs.display.indexOf('flex') !== -1 || cs.justifyContent === 'space-between') &&
              rect.width >= window.innerWidth * 0.65 && barRow.children.length >= 2) {
            break;
          }
          barRow = barRow.parentElement;
        }

        if (barRow && barRow !== document.body && barRow !== document.documentElement) {
          barRow.style.setProperty('display', 'flex', 'important');
          barRow.style.setProperty('align-items', 'center', 'important');
          barRow.style.setProperty('justify-content', 'flex-start', 'important');
          barRow.style.setProperty('gap', '6px', 'important');
          barRow.style.setProperty('padding-left', '6px', 'important');
          barRow.style.setProperty('padding-right', '4px', 'important');
          barRow.style.setProperty('padding-top', '0px', 'important');
          barRow.style.setProperty('padding-bottom', '0px', 'important');
          barRow.style.setProperty('height', '42px', 'important');
          barRow.style.setProperty('min-height', '0px', 'important');

          for (var c = 0; c < barRow.children.length; c++) {
            var child = barRow.children[c];
            var childRect = child.getBoundingClientRect();
            // Collapse empty flex spacers if any
            if ((child.textContent || '').trim() === '' && child.querySelectorAll('svg, img, button, a').length === 0) {
              child.style.setProperty('display', 'none', 'important');
              continue;
            }
            child.style.setProperty('margin-left', '0px', 'important');
            child.style.setProperty('margin-right', '0px', 'important');
            child.style.setProperty('flex', '0 0 auto', 'important');
            var ccs = window.getComputedStyle(child);
            if (ccs && (ccs.position === 'fixed' || ccs.position === 'absolute')) {
              child.style.setProperty('position', 'relative', 'important');
              child.style.setProperty('right', 'auto', 'important');
              child.style.setProperty('left', 'auto', 'important');
              child.style.setProperty('top', 'auto', 'important');
              child.style.setProperty('bottom', 'auto', 'important');
              child.style.setProperty('transform', 'none', 'important');
            }
            if (childRect.width > window.innerWidth * 0.45 && child.contains(titleEl)) {
              child.style.setProperty('width', 'auto', 'important');
            }
          }
        }

        // Fallback: if the red Star button itself is fixed/absolute on the right edge, pull it right next to StarWin Arena
        var titleRect = titleEl.getBoundingClientRect();
        var candidates = appRoot.querySelectorAll('a, button, [role="button"]');
        for (var k = 0; k < candidates.length; k++) {
          var btn = candidates[k];
          if (btn === titleEl || btn.contains(titleEl)) continue;
          var btnRect = btn.getBoundingClientRect();
          if (btnRect.width <= 0 || btnRect.height <= 0) continue;
          var bcs = window.getComputedStyle(btn);
          if (bcs && (bcs.position === 'fixed' || bcs.position === 'absolute') && btnRect.right > window.innerWidth * 0.55) {
            var targetLeft = Math.min(Math.round(titleRect.right + 12), Math.max(120, Math.round(window.innerWidth * 0.42)));
            btn.style.setProperty('right', 'auto', 'important');
            btn.style.setProperty('left', targetLeft + 'px', 'important');
            btn.style.setProperty('top', '50%', 'important');
            btn.style.setProperty('bottom', 'auto', 'important');
            btn.style.setProperty('transform', 'translateY(-50%)', 'important');
            btn.style.setProperty('z-index', '999999', 'important');
          }
        }
      } catch (e) {}
    }

    setTimeout(function() {
      try {
        repositionStarButtonNextToTitle();
        setTimeout(repositionStarButtonNextToTitle, 150);
        setTimeout(repositionStarButtonNextToTitle, 500);
        setTimeout(repositionStarButtonNextToTitle, 1200);

        var bodyText = (document.body && document.body.innerText ? document.body.innerText : '').toLowerCase();
        var scrollH = document.documentElement ? document.documentElement.scrollHeight : 0;
        var isErrorPage =
          bodyText.indexOf('error: page not found') !== -1 ||
          bodyText.indexOf('requested url was not found') !== -1 ||
          bodyText.indexOf('page not found') !== -1 ||
          (bodyText.indexOf('404') !== -1 && bodyText.length < 150) ||
          bodyText.trim().length === 0;

        var isCompactBar = !isErrorPage && scrollH > 0 && scrollH <= 240;

        if (window.StarWinHostBridge && window.StarWinHostBridge.onBarPageValidated) {
          window.StarWinHostBridge.onBarPageValidated(isCompactBar);
        }
        if (!isCompactBar) return;

        if (!window.__gvBarBridgeInstalled) {
          window.__gvBarBridgeInstalled = true;

          var rootEl = document.getElementById('root') || document.getElementById('app') || document.body;
          if (rootEl) {
            var rTimer = null;
            new MutationObserver(function() {
              if (rTimer) return;
              rTimer = setTimeout(function() {
                rTimer = null;
                repositionStarButtonNextToTitle();
              }, 120);
            }).observe(rootEl, { childList: true, subtree: true });
          }

          document.addEventListener('click', function(e) {
            var raw = e.target;
            var target = raw && raw.closest ? raw.closest('a, button, [role="button"]') : null;
            var href = target ? (target.getAttribute('href') || '') : '';
            if (href && href.indexOf('mode=reel-bar') === -1) {
              e.preventDefault();
              e.stopPropagation();
              var absUrl = href.indexOf('http') === 0 ? href : (window.location.origin + (href.indexOf('/') === 0 ? href : '/' + href));
              window.StarWinHostBridge && window.StarWinHostBridge.requestOpenPortal(absUrl);
              return;
            }

            // Let React handle any local action briefly; if we're still in mode=reel-bar, open the full site inside the APK
            if (target || (raw && rootEl && rootEl.contains(raw))) {
              setTimeout(function() {
                if (window.location.href.indexOf('mode=reel-bar') !== -1) {
                  window.StarWinHostBridge && window.StarWinHostBridge.requestOpenPortal('${StarWinConfig.SITE_BASE_URL}');
                }
              }, 90);
            }
          }, true);
        }
      } catch (e) {
        if (window.StarWinHostBridge && window.StarWinHostBridge.onBarPageValidated) {
          window.StarWinHostBridge.onBarPageValidated(false);
        }
      }
    }, 150);
  })();
  """.trimIndent()
