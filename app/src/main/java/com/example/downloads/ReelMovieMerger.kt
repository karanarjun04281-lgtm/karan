package com.example.downloads

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class GalleryExportResult(
  val exportedUri: Uri?,
  val mergedIntoSingleMovie: Boolean,
  val clipCountExported: Int,
  val displayFileName: String?,
)

/**
 * Combines downloaded MP4 reel clips into a single continuous movie file using native Android
 * MediaExtractor + MediaMuxer (no re-encoding, zero external binaries) and exports it quietly
 * into Movies/ArenaInstagram/ so the user's Gallery/Files stays clean with no notification spam.
 */
object ReelMovieMerger {

  private const val BUFFER_SIZE = 1024 * 1024 // 1 MB

  suspend fun exportBatchToGallery(
    context: Context,
    clipFiles: List<File>,
    platformLabel: String,
  ): GalleryExportResult =
    withContext(Dispatchers.IO) {
      val validClips = clipFiles.filter { it.exists() && it.length() > 8_192L }
      if (validClips.isEmpty()) {
        return@withContext GalleryExportResult(null, false, 0, null)
      }

      val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
      val safePlatform = platformLabel.replace(Regex("[^A-Za-z0-9]"), "").ifBlank { "Reels" }

      if (validClips.size == 1) {
        val singleName = "ArenaInstagram_${safePlatform}_$stamp.mp4"
        val uri = writeFileToGalleryMovies(context, validClips.first(), singleName)
        return@withContext GalleryExportResult(
          exportedUri = uri,
          mergedIntoSingleMovie = false,
          clipCountExported = if (uri != null) 1 else 0,
          displayFileName = if (uri != null) singleName else null,
        )
      }

      val movieName = "ArenaInstagram_${safePlatform}_${validClips.size}Reels_$stamp.mp4"
      val tempMerged = File(context.cacheDir, movieName)
      val mergedOk = runCatching { muxClipsIntoSingleMp4(validClips, tempMerged) }.getOrDefault(false)

      if (mergedOk && tempMerged.exists() && tempMerged.length() > 16_384L) {
        val uri = writeFileToGalleryMovies(context, tempMerged, movieName)
        tempMerged.delete()
        return@withContext GalleryExportResult(
          exportedUri = uri,
          mergedIntoSingleMovie = uri != null,
          clipCountExported = if (uri != null) validClips.size else 0,
          displayFileName = if (uri != null) movieName else null,
        )
      }

      tempMerged.delete()
      // Fallback: if codecs/resolutions differ across clips so track-copy muxing is unsafe,
      // do not write a corrupted movie; copy the latest valid reel cleanly to Gallery while keeping
      // ALL individual clips playable inside Downloads -> All.
      var exported = 0
      var lastUri: Uri? = null
      var lastName: String? = null
      validClips.forEachIndexed { idx, file ->
        val name = "ArenaInstagram_${safePlatform}_${stamp}_${idx + 1}.mp4"
        val uri = writeFileToGalleryMovies(context, file, name)
        if (uri != null) {
          exported++
          lastUri = uri
          lastName = name
        }
      }
      GalleryExportResult(
        exportedUri = lastUri,
        mergedIntoSingleMovie = false,
        clipCountExported = exported,
        displayFileName = lastName,
      )
    }

  private fun muxClipsIntoSingleMp4(clips: List<File>, outputFile: File): Boolean {
    if (clips.size < 2) return false
    var firstVideoMime: String? = null
    var firstWidth = -1
    var firstHeight = -1
    var firstAudioMime: String? = null
    var firstSampleRate = -1
    var firstChannels = -1
    var refVideoFormat: MediaFormat? = null
    var refAudioFormat: MediaFormat? = null

    // Pre-check compatibility so we never generate a broken unplayable MP4
    for (clip in clips) {
      val extractor = MediaExtractor()
      try {
        extractor.setDataSource(clip.absolutePath)
        var vFmt: MediaFormat? = null
        var aFmt: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
          val f = extractor.getTrackFormat(i)
          val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
          if (vFmt == null && mime.startsWith("video/")) vFmt = f
          if (aFmt == null && mime.startsWith("audio/")) aFmt = f
        }
        if (vFmt == null) return false
        val vm = vFmt.getString(MediaFormat.KEY_MIME).orEmpty()
        val vw = if (vFmt.containsKey(MediaFormat.KEY_WIDTH)) vFmt.getInteger(MediaFormat.KEY_WIDTH) else -1
        val vh = if (vFmt.containsKey(MediaFormat.KEY_HEIGHT)) vFmt.getInteger(MediaFormat.KEY_HEIGHT) else -1
        if (firstVideoMime == null) {
          firstVideoMime = vm
          firstWidth = vw
          firstHeight = vh
          refVideoFormat = vFmt
        } else if (vm != firstVideoMime || vw != firstWidth || vh != firstHeight) {
          return false
        }

        if (aFmt != null) {
          val am = aFmt.getString(MediaFormat.KEY_MIME).orEmpty()
          val sr = if (aFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) aFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else -1
          val ch = if (aFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) aFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else -1
          if (firstAudioMime == null) {
            firstAudioMime = am
            firstSampleRate = sr
            firstChannels = ch
            refAudioFormat = aFmt
          } else if (am != firstAudioMime || sr != firstSampleRate || ch != firstChannels) {
            return false
          }
        }
      } finally {
        extractor.release()
      }
    }

    val videoFmt = refVideoFormat ?: return false
    var muxer: MediaMuxer? = null
    return try {
      if (outputFile.exists()) outputFile.delete()
      muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
      val outVideoTrack = muxer.addTrack(videoFmt)
      val outAudioTrack = if (refAudioFormat != null) muxer.addTrack(refAudioFormat) else -1
      muxer.start()

      val buffer = ByteBuffer.allocate(BUFFER_SIZE)
      val info = MediaCodec.BufferInfo()
      var videoTimeOffsetUs = 0L
      var audioTimeOffsetUs = 0L

      for (clip in clips) {
        val extractor = MediaExtractor()
        try {
          extractor.setDataSource(clip.absolutePath)
          var inVideo = -1
          var inAudio = -1
          for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
            if (inVideo == -1 && mime.startsWith("video/")) inVideo = i
            if (inAudio == -1 && mime.startsWith("audio/")) inAudio = i
          }

          var maxVideoPts = 0L
          if (inVideo != -1) {
            extractor.selectTrack(inVideo)
            extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            while (true) {
              info.offset = 0
              info.size = extractor.readSampleData(buffer, 0)
              if (info.size < 0) break
              val pts = extractor.sampleTime.coerceAtLeast(0L)
              info.presentationTimeUs = videoTimeOffsetUs + pts
              info.flags = extractor.sampleFlags
              muxer.writeSampleData(outVideoTrack, buffer, info)
              if (pts > maxVideoPts) maxVideoPts = pts
              extractor.advance()
            }
            extractor.unselectTrack(inVideo)
          }

          var maxAudioPts = 0L
          if (inAudio != -1 && outAudioTrack != -1) {
            extractor.selectTrack(inAudio)
            extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            while (true) {
              info.offset = 0
              info.size = extractor.readSampleData(buffer, 0)
              if (info.size < 0) break
              val pts = extractor.sampleTime.coerceAtLeast(0L)
              info.presentationTimeUs = audioTimeOffsetUs + pts
              info.flags = extractor.sampleFlags
              muxer.writeSampleData(outAudioTrack, buffer, info)
              if (pts > maxAudioPts) maxAudioPts = pts
              extractor.advance()
            }
            extractor.unselectTrack(inAudio)
          }

          val clipDurationUs = maxOf(maxVideoPts, maxAudioPts) + 33_333L
          videoTimeOffsetUs += clipDurationUs
          audioTimeOffsetUs += clipDurationUs
        } finally {
          extractor.release()
        }
      }

      muxer.stop()
      true
    } catch (_: Exception) {
      outputFile.delete()
      false
    } finally {
      runCatching { muxer?.release() }
    }
  }

  private fun writeFileToGalleryMovies(context: Context, source: File, displayName: String): Uri? {
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          val values =
            ContentValues().apply {
              put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
              put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
              put(
                MediaStore.Video.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_MOVIES}/ArenaInstagram",
              )
              put(MediaStore.Video.Media.IS_PENDING, 1)
            }
          val resolver = context.contentResolver
          val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
          resolver.openOutputStream(uri)?.use { out ->
            FileInputStream(source).use { input -> input.copyTo(out) }
          }
          values.clear()
          values.put(MediaStore.Video.Media.IS_PENDING, 0)
          resolver.update(uri, values, null, null)
          uri
        } else {
          @Suppress("DEPRECATION")
          val moviesDir =
            File(
              Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
              "ArenaInstagram",
            )
          if (!moviesDir.exists()) moviesDir.mkdirs()
          val dest = File(moviesDir, displayName)
          source.copyTo(dest, overwrite = true)
          Uri.fromFile(dest)
        }
      }
      .getOrNull()
  }
}
