package com.example.downloads

import android.net.Uri
import android.webkit.CookieManager
import com.example.webview.InstagramWebConfig
import com.example.webview.SocialPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object MediaLinkResolver {

  private val client =
    OkHttpClient.Builder()
      .connectTimeout(8, TimeUnit.SECONDS)
      .readTimeout(8, TimeUnit.SECONDS)
      .followRedirects(true)
      .build()

  private val urlPattern = Regex("https?://[^\\s<>\"']+")

  fun extractFirstUrl(rawText: String?): String? {
    if (rawText.isNullOrBlank()) return null
    val match = urlPattern.find(rawText.trim())?.value ?: return null
    return match.trimEnd('.', ',', ';', ')', ']')
  }

  fun detectPlatform(url: String): SocialPlatform? {
    val host = runCatching { Uri.parse(url).host?.lowercase().orEmpty() }.getOrDefault("")
    return when {
      host.contains("youtube.com") || host.contains("youtu.be") -> SocialPlatform.YOUTUBE
      host.contains("instagram.com") || host.contains("ig.me") -> SocialPlatform.INSTAGRAM
      host.contains("facebook.com") || host.contains("fb.watch") || host.contains("fb.com") ||
        host.contains("fb.me") -> SocialPlatform.FACEBOOK
      host.contains("snapchat.com") || host.contains("snap.com") -> SocialPlatform.SNAPCHAT
      else -> null
    }
  }

  fun isDirectMediaUrl(url: String): Boolean {
    val path = runCatching { Uri.parse(url).path?.lowercase().orEmpty() }.getOrDefault("")
    return path.endsWith(".mp4") ||
      path.endsWith(".webm") ||
      path.endsWith(".m4a") ||
      path.endsWith(".mp3") ||
      path.endsWith(".mov") ||
      path.endsWith(".jpg") ||
      path.endsWith(".jpeg") ||
      path.endsWith(".png") ||
      path.endsWith(".webp") ||
      url.contains("fbcdn.net/v/") ||
      url.contains("fbcdn.net/o1/v/") ||
      url.contains("cdninstagram.com/v/") ||
      url.contains("cdninstagram.com/o1/v/") ||
      (url.contains("sc-cdn.net/") && (path.contains(".mp4") || url.contains(".mp4")))
  }

  suspend fun resolve(
    rawUrl: String,
    activeWebViewVideoUrl: String? = null,
    activeWebViewTitle: String? = null,
  ): ResolvedMediaShare =
    withContext(Dispatchers.IO) {
      val cleanUrl = extractFirstUrl(rawUrl) ?: rawUrl.trim()
      val platform = detectPlatform(cleanUrl)

      // 1. Direct media file link (from Share Sheet, pasted link, or live WebView <video>)
      if (isDirectMediaUrl(cleanUrl)) {
        val guessedTitle =
          activeWebViewTitle?.takeIf { it.isNotBlank() }
            ?: runCatching { Uri.parse(cleanUrl).lastPathSegment }
              .getOrNull()
              ?.substringBeforeLast('.')
              ?.takeIf { it.isNotBlank() }
            ?: "${platform?.label ?: "Media"} Video"
        return@withContext ResolvedMediaShare(
          originalUrl = cleanUrl,
          title = guessedTitle,
          platform = platform,
          directMediaUrl = cleanUrl,
          isDirectDownloadable = true,
          statusMessage = null,
          isLoading = false,
        )
      }

      // 2. Active WebView direct video stream if valid HTTP(S) (non-blob)
      val liveDirect =
        activeWebViewVideoUrl?.takeIf {
          (it.startsWith("http://") || it.startsWith("https://")) && !it.contains("googlevideo.com")
        }

      var title =
        activeWebViewTitle?.takeIf { it.isNotBlank() }
          ?: "${platform?.label ?: "Shared"} Video"
      var thumbnail: String? = null
      var ogVideo: String? = null

      // 3. YouTube public oEmbed for real title & thumbnail
      if (platform == SocialPlatform.YOUTUBE) {
        runCatching {
          val oEmbedUrl =
            "https://www.youtube.com/oembed?url=${Uri.encode(cleanUrl)}&format=json"
          val req =
            Request.Builder()
              .url(oEmbedUrl)
              .header("User-Agent", InstagramWebConfig.MOBILE_CHROME_USER_AGENT)
              .build()
          client.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) {
              val body = resp.body?.string().orEmpty()
              val json = JSONObject(body)
              json.optString("title").takeIf { it.isNotBlank() }?.let { title = it }
              json.optString("thumbnail_url").takeIf { it.isNotBlank() }?.let { thumbnail = it }
            }
          }
        }
      } else {
        // 4. Inspect page HTML using WebView session cookies & Referer so logged-in reels resolve real MP4 URLs
        runCatching {
          val cookie = runCatching { CookieManager.getInstance().getCookie(cleanUrl) }.getOrNull()
          val referer =
            when (platform) {
              SocialPlatform.INSTAGRAM -> "https://www.instagram.com/"
              SocialPlatform.FACEBOOK -> "https://m.facebook.com/"
              SocialPlatform.SNAPCHAT -> "https://www.snapchat.com/"
              else -> null
            }
          val reqBuilder =
            Request.Builder()
              .url(cleanUrl)
              .header("User-Agent", InstagramWebConfig.MOBILE_CHROME_USER_AGENT)
              .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
          if (!cookie.isNullOrBlank()) {
            reqBuilder.header("Cookie", cookie)
          }
          if (referer != null) {
            reqBuilder.header("Referer", referer)
          }
          client.newCall(reqBuilder.build()).execute().use { resp ->
            if (resp.isSuccessful) {
              val html = resp.body?.string().orEmpty().take(350_000)
              extractMeta(html, "og:title")?.let { title = decodeHtml(it) }
              extractMeta(html, "og:image")?.let { thumbnail = decodeHtml(it) }
              val candidateVideo =
                extractMeta(html, "og:video:secure_url")
                  ?: extractMeta(html, "og:video")
                  ?: extractEmbeddedMp4Url(html)
              val normalized =
                candidateVideo?.let { MediaSniffer.normalizeCandidateVideoUrl(decodeHtml(it)) }
              if (normalized != null) {
                ogVideo = normalized
              }
            }
          }
        }
      }

      val finalDirect = liveDirect ?: ogVideo
      val directReady = !finalDirect.isNullOrBlank()
      val note =
        if (directReady) {
          null
        } else {
          "This platform uses protected streaming, so it cannot be saved directly as an offline .mp4 file. Tap 'Save Reel' to keep it in Downloads → All, or 'Open in App' to watch now."
        }

      ResolvedMediaShare(
        originalUrl = cleanUrl,
        title = title,
        platform = platform,
        thumbnailUrl = thumbnail,
        directMediaUrl = finalDirect,
        isDirectDownloadable = directReady,
        statusMessage = note,
        isLoading = false,
      )
    }

  private fun extractMeta(html: String, propertyName: String): String? {
    val escaped = Regex.escape(propertyName)
    val pattern1 =
      Regex("<meta[^>]+(?:property|name)=[\"']$escaped[\"'][^>]+content=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
    val pattern2 =
      Regex("<meta[^>]+content=[\"']([^\"']+)[\"'][^>]+(?:property|name)=[\"']$escaped[\"']", RegexOption.IGNORE_CASE)
    return pattern1.find(html)?.groupValues?.getOrNull(1)
      ?: pattern2.find(html)?.groupValues?.getOrNull(1)
  }

  private fun extractEmbeddedMp4Url(html: String): String? {
    val patterns =
      listOf(
        // Instagram mobile web JSON video_versions array (picks first/highest resolution entry)
        Regex("\"video_versions\"\\s*:\\s*\\[\\s*\\{[^}]*?\"url\"\\s*:\\s*\"(https?[^\"]+)\""),
        Regex("\"(?:playable_url_quality_hd|playable_url|video_url|browser_native_hd_url|browser_native_sd_url)\"\\s*:\\s*\"(https?[^\"]+)\""),
        Regex("\"contentUrl\"\\s*:\\s*\"(https?[^\"]+\\.mp4[^\"]*)\""),
        Regex("\"(https?:\\\\/\\\\/[^\"]*(?:cdninstagram\\.com|fbcdn\\.net|sc-cdn\\.net)[^\"]*\\.mp4[^\"]*)\""),
        Regex("\"(https?://[^\"]*(?:cdninstagram\\.com|fbcdn\\.net|sc-cdn\\.net)[^\"]*\\.mp4[^\"]*)\""),
      )
    for (pattern in patterns) {
      val match = pattern.find(html)?.groupValues?.getOrNull(1) ?: continue
      val unescaped =
        match
          .replace("\\/", "/")
          .replace("\\u0026", "&")
          .replace("\\u0025", "%")
          .replace("\\u003d", "=")
          .replace("\\u003D", "=")
          .replace("\\\"", "\"")
          .trim()
      val normalized = MediaSniffer.normalizeCandidateVideoUrl(unescaped)
      if (normalized != null) {
        return normalized
      }
    }
    return null
  }

  private fun decodeHtml(value: String): String {
    return value
      .replace("&amp;", "&")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
  }
}
