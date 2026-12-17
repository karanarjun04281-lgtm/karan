package com.example.stars

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.webview.ConnectionErrorOverlay
import com.example.webview.InstagramWebConfig
import com.example.webview.ReelWatchTickEvent
import kotlinx.coroutines.delay

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ArenaPortalOverlay(
  visible: Boolean,
  initialUrl: String,
  pendingTicks: List<ReelWatchTickEvent>,
  onPendingTicksDispatched: () -> Unit,
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = visible,
    enter = fadeIn() + slideInVertically { it / 8 },
    exit = fadeOut() + slideOutVertically { it / 8 },
    modifier = modifier,
  ) {
    val context = LocalContext.current
    var portalWebView by remember { mutableStateOf<WebView?>(null) }
    var popupWebView by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember(initialUrl) { mutableStateOf(initialUrl) }
    var progress by remember { mutableIntStateOf(0) }
    var hasNetworkError by remember { mutableStateOf(false) }
    var pageLoaded by remember { mutableStateOf(false) }

    val latestPendingTicks by rememberUpdatedState(pendingTicks)
    val latestOnPendingTicksDispatched by rememberUpdatedState(onPendingTicksDispatched)

    BackHandler(enabled = visible) {
      val popup = popupWebView
      if (popup != null) {
        popup.destroy()
        popupWebView = null
        return@BackHandler
      }
      val wv = portalWebView
      if (wv != null && wv.canGoBack()) {
        wv.goBack()
      } else {
        onClose()
      }
    }

    Surface(
      modifier = Modifier.fillMaxSize().testTag("arena_portal_overlay"),
      color = Color(0xFF0E0E12),
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = Color(0xFF12131A), modifier = Modifier.fillMaxWidth()) {
          Column {
            Row(
              modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              IconButton(
                onClick = {
                  if (popupWebView != null) {
                    popupWebView?.destroy()
                    popupWebView = null
                  } else {
                    onClose()
                  }
                },
                modifier = Modifier.testTag("close_arena_portal_button"),
              ) {
                Icon(
                  imageVector =
                    if (popupWebView != null) {
                      Icons.Rounded.Close
                    } else {
                      Icons.AutoMirrored.Rounded.ArrowBack
                    },
                  contentDescription = stringResource(R.string.cd_close_portal),
                  tint = Color.White,
                )
              }

              Spacer(modifier = Modifier.width(4.dp))

              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = stringResource(R.string.arena_portal_title),
                  color = Color.White,
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = currentUrl,
                  color = Color(0xFF9CA3AF),
                  style = MaterialTheme.typography.labelSmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }

              IconButton(
                onClick = {
                  hasNetworkError = false
                  portalWebView?.reload()
                },
                modifier = Modifier.testTag("reload_arena_portal_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Refresh,
                  contentDescription = stringResource(R.string.cd_reload_portal),
                  tint = Color(0xFFD0D4E4),
                )
              }
            }
            if (progress in 1..99) {
              LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = Color(0xFFFF4D7D),
                trackColor = Color.Transparent,
              )
            } else {
              HorizontalDivider(thickness = 1.dp, color = Color(0xFF232533))
            }
          }
        }

        Box(modifier = Modifier.fillMaxSize()) {
          val webView = remember {
            WebView(context).apply {
              layoutParams =
                ViewGroup.LayoutParams(
                  ViewGroup.LayoutParams.MATCH_PARENT,
                  ViewGroup.LayoutParams.MATCH_PARENT,
                )
              setBackgroundColor(android.graphics.Color.parseColor("#0E0E12"))
              CookieManager.getInstance().setAcceptCookie(true)
              CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

              settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                allowFileAccess = true
                allowContentAccess = true
                useWideViewPort = true
                loadWithOverviewMode = true
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(true)
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                userAgentString = InstagramWebConfig.MOBILE_CHROME_USER_AGENT
              }

              webViewClient =
                object : WebViewClient() {
                  override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    hasNetworkError = false
                    pageLoaded = false
                  }

                  override fun onPageCommitVisible(view: WebView?, url: String?) {
                    super.onPageCommitVisible(view, url)
                    view?.evaluateJavascript(HIDE_NETLIFY_BADGE_JS, null)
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
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                      currentUrl = url
                      return false
                    }
                    return true
                  }

                  override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (!url.isNullOrBlank()) currentUrl = url
                    InstagramWebConfig.flushCookiesSafely()
                    view?.evaluateJavascript(HIDE_NETLIFY_BADGE_JS, null)
                    pageLoaded = true
                  }

                  override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                  ) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true) {
                      hasNetworkError = true
                    }
                  }
                }

              webChromeClient =
                object : WebChromeClient() {
                  override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    progress = newProgress
                  }

                  override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: Message?,
                  ): Boolean {
                    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                    val popup =
                      WebView(context).apply {
                        layoutParams =
                          ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                          )
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.apply {
                          javaScriptEnabled = true
                          domStorageEnabled = true
                          mediaPlaybackRequiresUserGesture = false
                          useWideViewPort = true
                          loadWithOverviewMode = true
                          javaScriptCanOpenWindowsAutomatically = true
                          mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                          userAgentString = InstagramWebConfig.MOBILE_CHROME_USER_AGENT
                        }
                        webViewClient = object : WebViewClient() {}
                        webChromeClient =
                          object : WebChromeClient() {
                            override fun onCloseWindow(window: WebView?) {
                              popupWebView?.destroy()
                              popupWebView = null
                            }
                          }
                      }
                    popupWebView = popup
                    transport.webView = popup
                    resultMsg.sendToTarget()
                    return true
                  }
                }

              setDownloadListener(
                DownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                  if (url.isNullOrBlank()) return@DownloadListener
                  runCatching {
                      val fileName = URLUtil.guessFileName(url, contentDisposition, mimetype)
                      val req =
                        DownloadManager.Request(Uri.parse(url)).apply {
                          setMimeType(mimetype)
                          val cookie = CookieManager.getInstance().getCookie(url)
                          if (!cookie.isNullOrBlank()) addRequestHeader("Cookie", cookie)
                          if (!userAgent.isNullOrBlank()) addRequestHeader("User-Agent", userAgent)
                          setTitle(fileName)
                          setNotificationVisibility(
                            DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                          )
                          setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                        }
                      val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                      dm.enqueue(req)
                      Toast.makeText(
                          context,
                          context.getString(R.string.download_started),
                          Toast.LENGTH_SHORT,
                        )
                        .show()
                    }
                    .onFailure {
                      Toast.makeText(
                          context,
                          context.getString(R.string.download_failed),
                          Toast.LENGTH_SHORT,
                        )
                        .show()
                    }
                }
              )

              loadUrl(initialUrl)
            }
          }

          LaunchedEffect(initialUrl) {
            hasNetworkError = false
            if (webView.url != initialUrl) {
              pageLoaded = false
              webView.loadUrl(initialUrl)
            }
          }

          LaunchedEffect(visible, pageLoaded, latestPendingTicks) {
            if (visible && pageLoaded && latestPendingTicks.isNotEmpty()) {
              val batch =
                latestPendingTicks.map { Triple(it.seconds, it.reelId, it.eventId) }
              webView.evaluateJavascript(
                StarWinConfig.buildBatchReelWatchTickScript(batch),
                null,
              )
              delay((batch.size * 120L) + 600L)
              latestOnPendingTicksDispatched()
            }
          }

          DisposableEffect(webView) {
            portalWebView = webView
            onDispose {
              InstagramWebConfig.flushCookiesSafely()
              popupWebView?.destroy()
              popupWebView = null
              webView.stopLoading()
              webView.destroy()
            }
          }

          AndroidView(
            factory = { webView },
            modifier = Modifier.fillMaxSize().testTag("arena_portal_webview"),
          )

          popupWebView?.let { popup ->
            AndroidView(
              factory = { popup },
              modifier = Modifier.fillMaxSize().testTag("arena_popup_webview"),
            )
          }

          ConnectionErrorOverlay(
            visible = hasNetworkError,
            onRetry = {
              hasNetworkError = false
              webView.reload()
            },
            modifier = Modifier.fillMaxSize(),
          )
        }
      }
    }
  }
}
