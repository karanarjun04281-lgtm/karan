package com.example.downloads

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.R
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

class DownloadRepository(private val context: Context) {

  private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val downloadManager =
    context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

  private val httpClient =
    OkHttpClient.Builder()
      .connectTimeout(12, TimeUnit.SECONDS)
      .readTimeout(25, TimeUnit.SECONDS)
      .followRedirects(true)
      .build()

  private val recordsLock = Any()

  private val reelsDir: File
    get() =
      File(context.filesDir, "reels").apply {
        if (!exists()) mkdirs()
      }

  suspend fun downloadSilentReelClip(
    videoUrl: String,
    pageUrl: String,
    title: String,
    platformId: String,
    thumbnailUrl: String?,
    userAgent: String = com.example.webview.InstagramWebConfig.MOBILE_CHROME_USER_AGENT,
    existingRecordToUpgrade: DownloadRecord? = null,
  ): Pair<DownloadRecord, File>? =
    withContext(Dispatchers.IO) {
      val cleanUrl = MediaSniffer.normalizeCandidateVideoUrl(videoUrl) ?: return@withContext null
      runCatching {
          val cookie = runCatching { CookieManager.getInstance().getCookie(cleanUrl) }.getOrNull()
          val referer =
            when (platformId.lowercase()) {
              "ig", "instagram" -> "https://www.instagram.com/"
              "fb", "facebook" -> "https://m.facebook.com/"
              "sc", "snapchat" -> "https://www.snapchat.com/"
              "yt", "youtube" -> "https://m.youtube.com/"
              else -> null
            }
          val reqBuilder =
            Request.Builder()
              .url(cleanUrl)
              .header("User-Agent", userAgent)
              .header("Accept", "*/*")
          if (!cookie.isNullOrBlank()) reqBuilder.header("Cookie", cookie)
          if (referer != null) reqBuilder.header("Referer", referer)

          val safeTitle =
            title.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().take(36).ifBlank { "reel_$platformId" }
          val uniqueId =
            existingRecordToUpgrade?.systemId?.takeIf { it < -1L }
              ?: -kotlin.math.abs(System.nanoTime().let { if (it == 0L) 2L else it })
          val fileName = "${safeTitle}_${kotlin.math.abs(uniqueId) % 1_000_000}.mp4"
          val outFile = File(reelsDir, fileName)

          httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext null
            val contentType = resp.header("Content-Type").orEmpty().lowercase()
            if (contentType.contains("text/html") || contentType.contains("application/json")) {
              return@withContext null
            }
            val body = resp.body ?: return@withContext null
            FileOutputStream(outFile).use { fos ->
              body.byteStream().use { input -> input.copyTo(fos) }
            }
          }

          if (!outFile.exists() || outFile.length() < 8_192L) {
            outFile.delete()
            return@withContext null
          }

          val keySource = pageUrl.ifBlank { cleanUrl }
          val record =
            DownloadRecord(
              systemId = uniqueId,
              title = title.ifBlank { "${platformId.uppercase()} Reel" },
              fileName = fileName,
              sourceUrl = keySource,
              platformId = platformId,
              qualityLabel = "HD Reel",
              format = "MP4",
              category = MediaCategory.VIDEO,
              createdAtMs = existingRecordToUpgrade?.createdAtMs ?: System.currentTimeMillis(),
              status = DownloadStatus.COMPLETED,
              bytesDownloaded = outFile.length(),
              bytesTotal = outFile.length(),
              localUri = Uri.fromFile(outFile).toString(),
              isReel = true,
              thumbnailUrl = thumbnailUrl ?: existingRecordToUpgrade?.thumbnailUrl,
            )
          saveRecord(record)
          record to outFile
        }
        .getOrNull()
    }

  fun enqueueRealDownload(
    url: String,
    title: String,
    platformId: String,
    qualityLabel: String,
    format: String,
    category: MediaCategory,
    mimeType: String? = null,
    userAgent: String? = null,
    contentDisposition: String? = null,
    isReel: Boolean = false,
    thumbnailUrl: String? = null,
    showToast: Boolean = true,
  ): Long? {
    if (url.isBlank() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
      return null
    }
    return runCatching {
        val guessed = URLUtil.guessFileName(url, contentDisposition, mimeType)
        val ext =
          format.lowercase().takeIf { it.isNotBlank() }
            ?: guessed.substringAfterLast('.', "mp4")
        val safeTitle =
          title.replace(Regex("[^A-Za-z0-9 _-]"), "")
            .trim()
            .take(42)
            .ifBlank {
              guessed.substringBeforeLast('.').ifBlank { "media_${System.currentTimeMillis()}" }
            }
        val fileName = "${safeTitle}_${qualityLabel.replace(" ", "")}.$ext".replace("__", "_")

        val request =
          DownloadManager.Request(Uri.parse(url)).apply {
            val resolvedMime =
              mimeType?.takeIf { it.isNotBlank() }
                ?: when (category) {
                  MediaCategory.AUDIO -> "audio/mpeg"
                  MediaCategory.IMAGE -> "image/jpeg"
                  MediaCategory.VIDEO -> "video/mp4"
                }
            setMimeType(resolvedMime)
            val cookie = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
            if (!cookie.isNullOrBlank()) {
              addRequestHeader("Cookie", cookie)
            }
            val referer =
              when (platformId.lowercase()) {
                "ig", "instagram" -> "https://www.instagram.com/"
                "fb", "facebook" -> "https://m.facebook.com/"
                "sc", "snapchat" -> "https://www.snapchat.com/"
                "yt", "youtube" -> "https://m.youtube.com/"
                else -> null
              }
            if (referer != null) {
              addRequestHeader("Referer", referer)
            }
            if (!userAgent.isNullOrBlank()) {
              addRequestHeader("User-Agent", userAgent)
            }
            setTitle(title.ifBlank { fileName })
            setDescription("$qualityLabel $format")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(
              Environment.DIRECTORY_DOWNLOADS,
              "ArenaInstagram/$fileName",
            )
          }

        val id = downloadManager.enqueue(request)
        val record =
          DownloadRecord(
            systemId = id,
            title = title.ifBlank { fileName },
            fileName = fileName,
            sourceUrl = url,
            platformId = platformId,
            qualityLabel = qualityLabel,
            format = format.uppercase(),
            category = category,
            createdAtMs = System.currentTimeMillis(),
            status = DownloadStatus.PENDING,
            isReel = isReel,
            thumbnailUrl = thumbnailUrl,
          )
        saveRecord(record)
        if (showToast) {
          Toast.makeText(context, context.getString(R.string.download_started), Toast.LENGTH_SHORT)
            .show()
        }
        id
      }
      .onFailure {
        if (showToast) {
          Toast.makeText(context, context.getString(R.string.download_failed), Toast.LENGTH_SHORT)
            .show()
        }
      }
      .getOrNull()
  }

  fun saveReelBookmark(item: CapturedReelItem): DownloadRecord? {
    val keyUrl = normalizeReelKeyUrl(item.pageUrl)
    if (keyUrl.isBlank()) return null
    synchronized(recordsLock) {
      val existing = loadSavedRecords()
      if (existing.any { normalizeReelKeyUrl(it.sourceUrl) == keyUrl }) {
        return null
      }
      val bookmarkId = -kotlin.math.abs(System.nanoTime().let { if (it == 0L) 1L else it })
      val record =
        DownloadRecord(
          systemId = bookmarkId,
          title = item.title.ifBlank { "${item.platformId.uppercase()} Reel" },
          fileName = "saved_reel_${item.platformId}.link",
          sourceUrl = keyUrl,
          platformId = item.platformId,
          qualityLabel = "Reel",
          format = "SAVED",
          category = MediaCategory.VIDEO,
          createdAtMs = System.currentTimeMillis(),
          status = DownloadStatus.SAVED_LINK,
          isReel = true,
          thumbnailUrl = item.thumbnailUrl,
        )
      val next = (listOf(record) + existing.filterNot { it.systemId == record.systemId }).take(200)
      persistRecords(next)
      return record
    }
  }

  fun hasSourceUrl(url: String): Boolean {
    val normalized = normalizeReelKeyUrl(url)
    if (normalized.isBlank()) return false
    synchronized(recordsLock) {
      return loadSavedRecords().any { normalizeReelKeyUrl(it.sourceUrl) == normalized }
    }
  }

  private fun normalizeReelKeyUrl(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return ""
    return runCatching {
      val uri = Uri.parse(trimmed)
      val host = uri.host?.lowercase().orEmpty()
      val path = uri.path.orEmpty().trimEnd('/')
      if (host.contains("youtube.com") || host.contains("youtu.be") ||
        host.contains("instagram.com") || host.contains("snapchat.com")
      ) {
        if (path.isNotBlank()) "https://$host$path" else trimmed
      } else {
        trimmed.substringBefore('#')
      }
    }.getOrDefault(trimmed.substringBefore('#'))
  }

  fun getAllRecordsWithLiveStatus(): List<DownloadRecord> {
    val saved = loadSavedRecords()
    if (saved.isEmpty()) return emptyList()
    val systemIds = saved.filter { it.systemId > 0L }.map { it.systemId }.toLongArray()
    val liveMap = mutableMapOf<Long, LiveStatus>()

    if (systemIds.isNotEmpty()) {
      runCatching {
        val query = DownloadManager.Query().setFilterById(*systemIds)
        downloadManager.query(query)?.use { cursor ->
          while (cursor.moveToNext()) {
            liveMap[cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID))] =
              extractLiveStatus(cursor)
          }
        }
      }
    }

    return saved
      .map { record ->
        val localFile =
          record.localUri?.takeIf { it.startsWith("file://") }?.let { uriStr ->
            Uri.parse(uriStr).path?.let { File(it) }
          }
        if (localFile != null && localFile.exists() && localFile.length() > 0L) {
          record.copy(
            status = DownloadStatus.COMPLETED,
            bytesDownloaded = localFile.length(),
            bytesTotal = localFile.length(),
          )
        } else if (record.systemId < 0L) {
          record.copy(status = DownloadStatus.SAVED_LINK)
        } else {
          val live = liveMap[record.systemId]
          if (live != null) {
            record.copy(
              status = live.status,
              bytesDownloaded = live.downloaded,
              bytesTotal = live.total,
              localUri = live.localUri ?: record.localUri,
            )
          } else {
            record
          }
        }
      }
      .sortedByDescending { it.createdAtMs }
  }

  fun getPlayableLocalUri(record: DownloadRecord): Uri? {
    val local = record.localUri
    if (!local.isNullOrBlank() && local.startsWith("file://")) {
      val file = Uri.parse(local).path?.let { File(it) }
      if (file != null && file.exists() && file.length() > 0L) {
        return Uri.fromFile(file)
      }
    }
    if (record.systemId <= 0L) return null
    return runCatching { downloadManager.getUriForDownloadedFile(record.systemId) }.getOrNull()
      ?: local?.let { Uri.parse(it) }
  }

  fun openDownloadedFile(record: DownloadRecord): Boolean {
    if (record.status == DownloadStatus.SAVED_LINK) return false
    val uri = getPlayableLocalUri(record) ?: return false
    val mime =
      when (record.category) {
        MediaCategory.AUDIO -> "audio/*"
        MediaCategory.IMAGE -> "image/*"
        MediaCategory.VIDEO -> "video/*"
      }
    return runCatching {
        val intent =
          Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        context.startActivity(intent)
        true
      }
      .getOrDefault(false)
  }

  fun shareDownloadedFile(record: DownloadRecord): Boolean {
    val localFile =
      record.localUri?.takeIf { it.startsWith("file://") }?.let { Uri.parse(it).path?.let { p -> File(p) } }
    val uri =
      when {
        localFile != null && localFile.exists() ->
          runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", localFile)
          }.getOrNull()
        record.systemId > 0L ->
          runCatching { downloadManager.getUriForDownloadedFile(record.systemId) }.getOrNull()
        else -> null
      }
    val intent =
      if (uri != null && record.status == DownloadStatus.COMPLETED) {
        Intent(Intent.ACTION_SEND).apply {
          type =
            when (record.category) {
              MediaCategory.AUDIO -> "audio/*"
              MediaCategory.IMAGE -> "image/*"
              MediaCategory.VIDEO -> "video/*"
            }
          putExtra(Intent.EXTRA_STREAM, uri)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      } else {
        Intent(Intent.ACTION_SEND).apply {
          type = "text/plain"
          putExtra(Intent.EXTRA_TEXT, record.sourceUrl)
        }
      }
    return runCatching {
        context.startActivity(
          Intent.createChooser(intent, record.title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
      }
      .getOrDefault(false)
  }

  fun deleteRecord(systemId: Long) {
    if (systemId > 0L) {
      runCatching { downloadManager.remove(systemId) }
    }
    synchronized(recordsLock) {
      val all = loadSavedRecords()
      val target = all.firstOrNull { it.systemId == systemId }
      target?.localUri?.takeIf { it.startsWith("file://") }?.let { uriStr ->
        runCatching { Uri.parse(uriStr).path?.let { File(it).delete() } }
      }
      val remaining = all.filterNot { it.systemId == systemId }
      persistRecords(remaining)
    }
  }

  fun deleteAllRecords() {
    synchronized(recordsLock) {
      val all = loadSavedRecords()
      val systemIds = all.filter { it.systemId > 0L }.map { it.systemId }.toLongArray()
      if (systemIds.isNotEmpty()) {
        runCatching { downloadManager.remove(*systemIds) }
      }
      all.forEach { rec ->
        rec.localUri?.takeIf { it.startsWith("file://") }?.let { uriStr ->
          runCatching { Uri.parse(uriStr).path?.let { File(it).delete() } }
        }
      }
      persistRecords(emptyList())
    }
  }

  private fun extractLiveStatus(cursor: Cursor): LiveStatus {
    val statusCode = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
    val downloaded =
      cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
    val total =
      cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
    val localUri =
      cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI))

    val status =
      when (statusCode) {
        DownloadManager.STATUS_PENDING -> DownloadStatus.PENDING
        DownloadManager.STATUS_RUNNING -> DownloadStatus.RUNNING
        DownloadManager.STATUS_PAUSED -> DownloadStatus.PAUSED
        DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.COMPLETED
        DownloadManager.STATUS_FAILED -> DownloadStatus.FAILED
        else -> DownloadStatus.PENDING
      }
    return LiveStatus(status, downloaded, total, localUri)
  }

  private fun saveRecord(record: DownloadRecord) {
    synchronized(recordsLock) {
      val next =
        (listOf(record) + loadSavedRecords().filterNot { it.systemId == record.systemId }).take(200)
      persistRecords(next)
    }
  }

  private fun loadSavedRecords(): List<DownloadRecord> {
    val raw = prefs.getString(KEY_RECORDS, null) ?: return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { index ->
          val obj = arr.getJSONObject(index)
          val id = obj.getLong("systemId")
          val statusName =
            obj.optString(
              "status",
              if (id < 0L) DownloadStatus.SAVED_LINK.name else DownloadStatus.PENDING.name,
            )
          DownloadRecord(
            systemId = id,
            title = obj.optString("title"),
            fileName = obj.optString("fileName"),
            sourceUrl = obj.optString("sourceUrl"),
            platformId = obj.optString("platformId", "link"),
            qualityLabel = obj.optString("qualityLabel", "HD"),
            format = obj.optString("format", "MP4"),
            category =
              runCatching { MediaCategory.valueOf(obj.optString("category", "VIDEO")) }
                .getOrDefault(MediaCategory.VIDEO),
            createdAtMs = obj.optLong("createdAtMs", 0L),
            status =
              runCatching { DownloadStatus.valueOf(statusName) }
                .getOrDefault(if (id < 0L) DownloadStatus.SAVED_LINK else DownloadStatus.PENDING),
            bytesDownloaded = obj.optLong("bytesDownloaded", 0L),
            bytesTotal = obj.optLong("bytesTotal", 0L),
            localUri = obj.optString("localUri").takeIf { it.isNotBlank() },
            isReel = obj.optBoolean("isReel", false),
            thumbnailUrl = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() },
          )
        }
      }
      .getOrDefault(emptyList())
  }

  private fun persistRecords(records: List<DownloadRecord>) {
    val arr = JSONArray()
    records.forEach { rec ->
      arr.put(
        JSONObject().apply {
          put("systemId", rec.systemId)
          put("title", rec.title)
          put("fileName", rec.fileName)
          put("sourceUrl", rec.sourceUrl)
          put("platformId", rec.platformId)
          put("qualityLabel", rec.qualityLabel)
          put("format", rec.format)
          put("category", rec.category.name)
          put("createdAtMs", rec.createdAtMs)
          put("status", rec.status.name)
          put("bytesDownloaded", rec.bytesDownloaded)
          put("bytesTotal", rec.bytesTotal)
          put("localUri", rec.localUri ?: "")
          put("isReel", rec.isReel)
          put("thumbnailUrl", rec.thumbnailUrl ?: "")
        }
      )
    }
    prefs.edit().putString(KEY_RECORDS, arr.toString()).apply()
  }

  private data class LiveStatus(
    val status: DownloadStatus,
    val downloaded: Long,
    val total: Long,
    val localUri: String?,
  )

  companion object {
    private const val PREFS_NAME = "arena_downloads_prefs"
    private const val KEY_RECORDS = "saved_downloads_v1"
  }
}
