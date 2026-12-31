package com.example.downloads

import android.net.Uri
import com.example.webview.SocialPlatform
import java.util.ArrayDeque

/**
 * Passive, zero-blocking tracker for real HTTP/HTTPS video stream URLs observed by the WebView.
 * Helps capture playable progressive MP4 URLs on platforms (like Instagram & Snapchat) whose <video>
 * elements attach to blob: URLs via MediaSource Extensions.
 */
object MediaSniffer {

  private const val MAX_URLS_PER_PLATFORM = 40
  private val lock = Any()
  private val recentByPlatform = HashMap<SocialPlatform, ArrayDeque<String>>()

  private val audioOnlyHints =
    listOf(
      "dash_ln_heaac",
      "heaac",
      "audio_only",
      "/audio/",
      "mime=audio",
      "type=audio",
      ".m4a",
      ".mp3",
      ".opus",
      ".aac",
    )

  fun recordIfVideoUrl(platform: SocialPlatform, rawUrl: String?, mimeType: String? = null) {
    val normalized = normalizeCandidateVideoUrl(rawUrl, mimeType) ?: return
    synchronized(lock) {
      val deque = recentByPlatform.getOrPut(platform) { ArrayDeque() }
      if (deque.firstOrNull() == normalized) return
      deque.remove(normalized)
      deque.addFirst(normalized)
      while (deque.size > MAX_URLS_PER_PLATFORM) {
        deque.removeLast()
      }
    }
  }

  fun getRecentVideos(platform: SocialPlatform, limit: Int = 12): List<String> {
    synchronized(lock) {
      val deque = recentByPlatform[platform] ?: return emptyList()
      return deque.take(limit)
    }
  }

  fun clear(platform: SocialPlatform) {
    synchronized(lock) {
      recentByPlatform[platform]?.clear()
    }
  }

  fun normalizeCandidateVideoUrl(rawUrl: String?, mimeType: String? = null): String? {
    val url = rawUrl?.trim().orEmpty()
    if (!url.startsWith("https://") && !url.startsWith("http://")) return null
    val lower = url.lowercase()

    // Skip YouTube adaptive googlevideo streams (protected/fragmented separately)
    if (lower.contains("googlevideo.com")) return null
    // Skip obvious non-video assets
    if (
      lower.contains(".jpg") ||
        lower.contains(".jpeg") ||
        lower.contains(".png") ||
        lower.contains(".webp") ||
        lower.contains(".gif") ||
        lower.contains(".js") ||
        lower.contains(".css") ||
        lower.contains(".woff") ||
        lower.contains(".json") ||
        lower.contains(".vtt") ||
        lower.contains(".m3u8") ||
        lower.contains(".mpd")
    ) {
      return null
    }
    if (audioOnlyHints.any { lower.contains(it) }) return null

    val isVideoMime = mimeType?.lowercase()?.startsWith("video/") == true
    val isKnownVideoHost =
      lower.contains("cdninstagram.com/") ||
        lower.contains("fbcdn.net/v/") ||
        lower.contains("fbcdn.net/o1/v/") ||
        lower.contains("sc-cdn.net/") ||
        lower.contains(".mp4")

    if (!isVideoMime && !isKnownVideoHost) return null
    if (!lower.contains(".mp4") && !isVideoMime && !lower.contains("/v/t")) {
      return null
    }

    // Strip MSE byte-range slicing query parameters so Download/OkHttp fetches the complete MP4 file
    return stripByteRangeParams(url)
  }

  private fun stripByteRangeParams(url: String): String {
    if (!url.contains("bytestart=") && !url.contains("byteend=")) return url
    return runCatching {
        val uri = Uri.parse(url)
        val builder = uri.buildUpon().clearQuery()
        for (name in uri.queryParameterNames) {
          if (name.equals("bytestart", ignoreCase = true) || name.equals("byteend", ignoreCase = true)) {
            continue
          }
          uri.getQueryParameters(name).forEach { value ->
            builder.appendQueryParameter(name, value)
          }
        }
        builder.build().toString()
      }
      .getOrDefault(url)
  }
}
