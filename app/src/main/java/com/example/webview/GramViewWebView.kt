package com.example.webview

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.downloads.MediaSniffer
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MultiPlatformWebViewHost(
  activePlatform: SocialPlatform,
  visitedPlatforms: Set<SocialPlatform>,
  pendingLoadRequest: PlatformLoadRequest?,
  viewModel: GramViewViewModel,
  onActiveWebViewChanged: (WebView?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val webViewCache = remember { mutableStateMapOf<SocialPlatform, WebView>() }

  var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
  var fullscreenCustomView by remember { mutableStateOf<View?>(null) }
  var fullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

  // Zero-permission Android Photo Picker for uploads across Instagram, Facebook, YouTube, Snapchat
  val singleMediaPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      pendingFileCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
      pendingFileCallback = null
    }

  val multiMediaPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
      pendingFileCallback?.onReceiveValue(if (uris.isNotEmpty()) uris.toTypedArray() else null)
      pendingFileCallback = null
    }

  val documentPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
      pendingFileCallback?.onReceiveValue(if (uris.isNotEmpty()) uris.toTypedArray() else null)
      pendingFileCallback = null
    }

  fun launchFilePicker(
    filePathCallback: ValueCallback<Array<Uri>>?,
    fileChooserParams: WebChromeClient.FileChooserParams?,
  ): Boolean {
    pendingFileCallback?.onReceiveValue(null)
    pendingFileCallback = filePathCallback

    val acceptTypes = fileChooserParams?.acceptTypes.orEmpty().joinToString(",").lowercase()
    val allowMultiple =
      fileChooserParams?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE

    return runCatching {
        when {
          acceptTypes.contains("image") && !acceptTypes.contains("video") -> {
            val req = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            if (allowMultiple) multiMediaPicker.launch(req) else singleMediaPicker.launch(req)
          }
          acceptTypes.contains("video") && !acceptTypes.contains("image") -> {
            val req = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
            if (allowMultiple) multiMediaPicker.launch(req) else singleMediaPicker.launch(req)
          }
          acceptTypes.isEmpty() || acceptTypes.contains("image") || acceptTypes.contains("video") -> {
            val req =
              PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
            if (allowMultiple) multiMediaPicker.launch(req) else singleMediaPicker.launch(req)
          }
          else -> documentPicker.launch(arrayOf("*/*"))
        }
        true
      }
      .getOrElse {
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = null
        false
      }
  }

  // Pause media and WebViews for inactive platforms whenever the active tab changes
  LaunchedEffect(activePlatform, webViewCache.size) {
    webViewCache.forEach { (platform, wv) ->
      if (platform == activePlatform) {
        wv.visibility = View.VISIBLE
        wv.onResume()
        wv.resumeTimers()
        wv.requestFocus()
        onActiveWebViewChanged(wv)
      } else {
        wv.evaluateJavascript(SocialPlatformConfig.PAUSE_ALL_MEDIA_JS, null)
        wv.onPause()
        wv.visibility = View.GONE
      }
    }
  }

  LaunchedEffect(pendingLoadRequest, webViewCache.size) {
    val req = pendingLoadRequest ?: return@LaunchedEffect
    val targetWv = webViewCache[req.platform] ?: return@LaunchedEffect
    targetWv.loadUrl(req.url)
    viewModel.onLoadRequestConsumed(req.nonce)
  }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> {
          webViewCache[activePlatform]?.let { active ->
            active.onResume()
            active.resumeTimers()
          }
        }
        Lifecycle.Event.ON_PAUSE -> {
          InstagramWebConfig.flushCookiesSafely()
          webViewCache.values.forEach { it.onPause() }
        }
        Lifecycle.Event.ON_STOP -> {
          InstagramWebConfig.flushCookiesSafely()
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  DisposableEffect(Unit) {
    onDispose {
      InstagramWebConfig.flushCookiesSafely()
      webViewCache.values.forEach { wv ->
        wv.stopLoading()
        wv.destroy()
      }
      webViewCache.clear()
    }
  }

  Box(modifier = modifier.fillMaxSize()) {
    visitedPlatforms.forEach { platform ->
      key(platform) {
        val enhancementJs = remember(platform) { SocialPlatformConfig.buildEnhancementJs(platform) }
      val platformWebView =
        remember(platform) {
          WebView(context).apply {
            layoutParams =
              ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
              )
            visibility = if (platform == activePlatform) View.VISIBLE else View.GONE
            if (platform == SocialPlatform.INSTAGRAM) {
              setBackgroundColor(android.graphics.Color.BLACK)
            } else {
              setBackgroundColor(android.graphics.Color.parseColor("#0E0F14"))
            }
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isFocusable = true
            isFocusableInTouchMode = true
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
              setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
            }

            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)

              settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                loadsImagesAutomatically = true
                mediaPlaybackRequiresUserGesture = false
                useWideViewPort = true
                loadWithOverviewMode = true
                textZoom = 100
                setSupportZoom(false)
                builtInZoomControls = false
                displayZoomControls = false
                allowFileAccess = true
                allowContentAccess = true
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(false)
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                cacheMode = WebSettings.LOAD_DEFAULT
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                  offscreenPreRaster = true
                }
                userAgentString = InstagramWebConfig.MOBILE_CHROME_USER_AGENT
              }

            addJavascriptInterface(
              object {
                @JavascriptInterface
                fun onReelStateChanged(isPlaying: Boolean) {
                  post { viewModel.onReelStateChanged(platform, isPlaying) }
                }

                @JavascriptInterface
                fun onReelWatchTick(seconds: Int, reelId: String?) {
                  val safeSeconds = if (seconds > 0) seconds else 5
                  val safeId = reelId?.takeIf { it.isNotBlank() } ?: "${platform.id}_reel_feed"
                  post { viewModel.onReelWatchTick(platform, safeSeconds, safeId) }
                }
              },
              "GramViewBridge",
            )

            webViewClient =
              object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                  view: WebView?,
                  request: WebResourceRequest?,
                ): Boolean {
                  val url = request?.url?.toString() ?: return false
                  return handleUrlRouting(context, platform, view, url)
                }

                @Deprecated("Deprecated in Java")
                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                  if (url == null) return false
                  return handleUrlRouting(context, platform, view, url)
                }

                override fun shouldInterceptRequest(
                  view: WebView?,
                  request: WebResourceRequest?,
                ): WebResourceResponse? {
                  MediaSniffer.recordIfVideoUrl(platform, request?.url?.toString(), null)
                  return super.shouldInterceptRequest(view, request)
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                  super.onPageStarted(view, url, favicon)
                  viewModel.onPageStarted(platform, url)
                }

                override fun onPageCommitVisible(view: WebView?, url: String?) {
                  super.onPageCommitVisible(view, url)
                  view?.evaluateJavascript(enhancementJs, null)
                  viewModel.onFirstContentVisible()
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                  super.onPageFinished(view, url)
                  view?.evaluateJavascript(enhancementJs, null)
                  InstagramWebConfig.flushCookiesSafely()
                  viewModel.onPageFinished(platform, url, view?.canGoBack() == true)
                }

                override fun doUpdateVisitedHistory(
                  view: WebView?,
                  url: String?,
                  isReload: Boolean,
                ) {
                  super.doUpdateVisitedHistory(view, url, isReload)
                  view?.evaluateJavascript(enhancementJs, null)
                  viewModel.onNavigationStateChanged(platform, view?.canGoBack() == true, url)
                }

                override fun onReceivedError(
                  view: WebView?,
                  request: WebResourceRequest?,
                  error: WebResourceError?,
                ) {
                  super.onReceivedError(view, request, error)
                  if (request?.isForMainFrame == true) {
                    viewModel.onMainFrameError(platform)
                  }
                }
              }

            webChromeClient =
              object : WebChromeClient() {
                override fun getDefaultVideoPoster(): Bitmap {
                  return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                }

                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                  super.onProgressChanged(view, newProgress)
                  viewModel.onProgressChanged(platform, newProgress)
                }

                override fun onShowFileChooser(
                  webView: WebView?,
                  filePathCallback: ValueCallback<Array<Uri>>?,
                  fileChooserParams: FileChooserParams?,
                ): Boolean = launchFilePicker(filePathCallback, fileChooserParams)

                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                  if (fullscreenCustomView != null) {
                    callback?.onCustomViewHidden()
                    return
                  }
                  fullscreenCustomView = view
                  fullscreenCallback = callback
                  viewModel.onFullscreenChanged(true)
                }

                override fun onHideCustomView() {
                  fullscreenCustomView = null
                  fullscreenCallback?.onCustomViewHidden()
                  fullscreenCallback = null
                  viewModel.onFullscreenChanged(false)
                }
              }

            setDownloadListener(
              DownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                if (!url.isNullOrBlank()) {
                  viewModel.onDownloadFromWebView(
                    platform = platform,
                    url = url,
                    userAgent = userAgent,
                    contentDisposition = contentDisposition,
                    mimeType = mimetype,
                  )
                }
              }
            )

            loadUrl(platform.homeUrl)
          }
        }

      DisposableEffect(platform, platformWebView) {
        webViewCache[platform] = platformWebView
        if (platform == activePlatform) {
          onActiveWebViewChanged(platformWebView)
        }
        onDispose { }
      }

      AndroidView(
        factory = { platformWebView },
        update = { wv ->
          wv.visibility = if (platform == activePlatform) View.VISIBLE else View.GONE
        },
        modifier =
            Modifier.fillMaxSize()
              .testTag(
                if (platform == SocialPlatform.INSTAGRAM) "instagram_webview"
                else "platform_${platform.id}_webview"
              ),
        )
      }
    }

    fullscreenCustomView?.let { customView ->
      AndroidView(
        factory = { ctx ->
          FrameLayout(ctx).apply {
            (customView.parent as? ViewGroup)?.removeView(customView)
            addView(
              customView,
              FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
              ),
            )
          }
        },
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

private fun handleUrlRouting(
  context: Context,
  platform: SocialPlatform,
  webView: WebView?,
  url: String,
): Boolean {
  return when (val action = SocialPlatformConfig.resolveUrlAction(platform, url)) {
    InstagramWebConfig.UrlAction.AllowInWebView -> false
    is InstagramWebConfig.UrlAction.LoadRedirectUrl -> {
      webView?.loadUrl(action.url)
      true
    }
    InstagramWebConfig.UrlAction.BlockAppPrompt -> true
    is InstagramWebConfig.UrlAction.OpenExternalBrowser -> {
      runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(action.url))
        context.startActivity(intent)
      }
      true
    }
  }
}

private fun enqueueDownload(
  context: Context,
  url: String?,
  userAgent: String?,
  contentDisposition: String?,
  mimetype: String?,
) {
  if (url.isNullOrBlank()) return
  runCatching {
      val fileName = URLUtil.guessFileName(url, contentDisposition, mimetype)
      val request =
        DownloadManager.Request(Uri.parse(url)).apply {
          setMimeType(mimetype)
          val cookie = CookieManager.getInstance().getCookie(url)
          if (!cookie.isNullOrBlank()) {
            addRequestHeader("Cookie", cookie)
          }
          if (!userAgent.isNullOrBlank()) {
            addRequestHeader("User-Agent", userAgent)
          }
          setTitle(fileName)
          setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
          setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
        }
      val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
      dm.enqueue(request)
      Toast.makeText(context, context.getString(R.string.download_started), Toast.LENGTH_SHORT)
        .show()
    }
    .onFailure {
      Toast.makeText(context, context.getString(R.string.download_failed), Toast.LENGTH_SHORT)
        .show()
    }
}
