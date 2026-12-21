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
import com.example.R
import org.json.JSONArray
import org.json.JSONObject

class DownloadRepository(private val context: Context) {

  private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val downloadManager =
    context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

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
  ): Long? {
    if (url.isBlank() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
      return null
    }
    return runCatching {
        val guessed = URLUtil.guessFileName(url, contentDisposition, mimeType)
        val ext = format.lowercase().takeIf { it.isNotBlank() } ?: guessed.substringAfterLast('.', "mp4")
        val safeTitle =
          title.replace(Regex("[^A-Za-z0-9 _-]"), "")
            .trim()
            .take(42)
            .ifBlank { guessed.substringBeforeLast('.').ifBlank { "media_${System.currentTimeMillis()}" } }
        val fileName = "${safeTitle}_${qualityLabel.replace(" ", "")}.$ext"
          .replace("__", "_")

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
            if (!userAgent.isNullOrBlank()) {
              addRequestHeader("User-Agent", userAgent)
            }
            setTitle(title.ifBlank { fileName })
            setDescription("$qualityLabel $format")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "ArenaInstagram/$fileName")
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
          )
        saveRecord(record)
        Toast.makeText(context, context.getString(R.string.download_started), Toast.LENGTH_SHORT)
          .show()
        id
      }
      .onFailure {
        Toast.makeText(context, context.getString(R.string.download_failed), Toast.LENGTH_SHORT)
          .show()
      }
      .getOrNull()
  }

  fun getAllRecordsWithLiveStatus(): List<DownloadRecord> {
    val saved = loadSavedRecords()
    if (saved.isEmpty()) return emptyList()
    val ids = saved.map { it.systemId }.toLongArray()
    val liveMap = mutableMapOf<Long, LiveStatus>()

    runCatching {
      val query = DownloadManager.Query().setFilterById(*ids)
      downloadManager.query(query)?.use { cursor ->
        while (cursor.moveToNext()) {
          liveMap[cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID))] =
            extractLiveStatus(cursor)
        }
      }
    }

    return saved
      .map { record ->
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
      .sortedByDescending { it.createdAtMs }
  }

  fun openDownloadedFile(record: DownloadRecord): Boolean {
    val uri =
      runCatching { downloadManager.getUriForDownloadedFile(record.systemId) }.getOrNull()
        ?: record.localUri?.let { Uri.parse(it) }
        ?: return false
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
    val uri =
      runCatching { downloadManager.getUriForDownloadedFile(record.systemId) }.getOrNull()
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
    runCatching { downloadManager.remove(systemId) }
    val remaining = loadSavedRecords().filterNot { it.systemId == systemId }
    persistRecords(remaining)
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
    val next = (listOf(record) + loadSavedRecords().filterNot { it.systemId == record.systemId }).take(150)
    persistRecords(next)
  }

  private fun loadSavedRecords(): List<DownloadRecord> {
    val raw = prefs.getString(KEY_RECORDS, null) ?: return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { index ->
          val obj = arr.getJSONObject(index)
          DownloadRecord(
            systemId = obj.getLong("systemId"),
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
