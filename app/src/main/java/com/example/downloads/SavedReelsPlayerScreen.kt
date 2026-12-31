package com.example.downloads

import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.view.ViewGroup
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL

@Composable
fun SavedReelsPlayerScreen(
  reels: List<DownloadRecord>,
  startIndex: Int,
  getLocalUri: (DownloadRecord) -> Uri?,
  onBack: () -> Unit,
  onOpenInPlatformTab: (DownloadRecord) -> Unit,
  onShare: (DownloadRecord) -> Unit,
  onDelete: (DownloadRecord) -> Unit,
  upgradingRecordIds: Set<Long> = emptySet(),
  onDownloadOffline: (DownloadRecord) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)

  if (reels.isEmpty()) {
    Box(
      modifier = modifier.fillMaxSize().background(Color.Black),
      contentAlignment = Alignment.Center,
    ) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
          text = "No saved reels yet",
          color = Color.White,
          style = MaterialTheme.typography.titleMedium,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Button(
          onClick = onBack,
          colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE64545)),
        ) {
          Text("Back")
        }
      }
    }
    return
  }

  val clampedStart = startIndex.coerceIn(0, reels.lastIndex)
  val pagerState = rememberPagerState(initialPage = clampedStart, pageCount = { reels.size })
  var isMuted by remember { mutableStateOf(false) }

  Box(modifier = modifier.fillMaxSize().background(Color.Black).testTag("saved_reels_player")) {
    VerticalPager(
      state = pagerState,
      modifier = Modifier.fillMaxSize(),
    ) { page ->
      val record = reels[page]
      val isCurrentPage = pagerState.currentPage == page
      val localUri = remember(record.systemId, record.status) { getLocalUri(record) }

      ReelPlayerPage(
        record = record,
        localUri = localUri,
        isActive = isCurrentPage,
        isMuted = isMuted,
        isUpgradingOffline = record.systemId in upgradingRecordIds,
        onToggleMute = { isMuted = !isMuted },
        onDownloadOffline = { onDownloadOffline(record) },
        onOpenInPlatformTab = { onOpenInPlatformTab(record) },
        onShare = { onShare(record) },
        onDelete = { onDelete(record) },
      )
    }

    // Minimal floating top bar
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .align(Alignment.TopCenter)
          .background(
            Brush.verticalGradient(listOf(Color(0xB3000000), Color.Transparent))
          )
          .padding(horizontal = 6.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = onBack,
        modifier = Modifier.testTag("saved_reels_back_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = "Back",
          tint = Color.White,
        )
      }
      Text(
        text = "Reels (${pagerState.currentPage + 1}/${reels.size})",
        color = Color.White,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        modifier = Modifier.weight(1f),
      )
      IconButton(
        onClick = { isMuted = !isMuted },
        modifier = Modifier.testTag("saved_reels_mute_button"),
      ) {
        Icon(
          imageVector =
            if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff
            else Icons.AutoMirrored.Rounded.VolumeUp,
          contentDescription = if (isMuted) "Unmute" else "Mute",
          tint = Color.White,
        )
      }
    }
  }
}

@Composable
private fun ReelPlayerPage(
  record: DownloadRecord,
  localUri: Uri?,
  isActive: Boolean,
  isMuted: Boolean,
  isUpgradingOffline: Boolean,
  onToggleMute: () -> Unit,
  onDownloadOffline: () -> Unit,
  onOpenInPlatformTab: () -> Unit,
  onShare: () -> Unit,
  onDelete: () -> Unit,
) {
  val context = LocalContext.current
  val canPlayOffline =
    record.status == DownloadStatus.COMPLETED &&
      record.category == MediaCategory.VIDEO &&
      localUri != null

  var isPaused by remember(record.systemId) { mutableStateOf(false) }
  var mediaPlayerRef by remember(record.systemId) { mutableStateOf<MediaPlayer?>(null) }
  var thumbBitmap by remember(record.thumbnailUrl) { mutableStateOf<ImageBitmap?>(null) }

  LaunchedEffect(record.thumbnailUrl, canPlayOffline) {
    val thumb = record.thumbnailUrl
    if (!canPlayOffline && !thumb.isNullOrBlank()) {
      thumbBitmap =
        withContext(Dispatchers.IO) {
          runCatching {
              URL(thumb).openStream().use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
              }
            }
            .getOrNull()
        }
    }
  }

  LaunchedEffect(isMuted, mediaPlayerRef) {
    val volume = if (isMuted) 0f else 1f
    runCatching { mediaPlayerRef?.setVolume(volume, volume) }
  }

  val platformColor =
    when (record.platformId.lowercase()) {
      "fb" -> Color(0xFF1877F2)
      "yt" -> Color(0xFFFF0033)
      "sc" -> Color(0xFFE5CF00)
      "ig" -> Color(0xFFDD2A7B)
      else -> Color(0xFF4F566E)
    }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(
          Brush.verticalGradient(
            listOf(Color(0xFF101218), platformColor.copy(alpha = 0.22f), Color(0xFF07080B))
          )
        )
        .clickable {
          if (canPlayOffline) {
            isPaused = !isPaused
          }
        },
  ) {
    if (canPlayOffline && localUri != null) {
      val videoView = remember(record.systemId, localUri) {
        VideoView(context).apply {
          layoutParams =
            ViewGroup.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT,
              ViewGroup.LayoutParams.MATCH_PARENT,
            )
          setVideoURI(localUri)
          setOnPreparedListener { mp ->
            mp.isLooping = true
            val vol = if (isMuted) 0f else 1f
            mp.setVolume(vol, vol)
            mediaPlayerRef = mp
            if (isActive && !isPaused) {
              start()
            }
          }
        }
      }

      DisposableEffect(videoView) {
        onDispose {
          runCatching { videoView.stopPlayback() }
          mediaPlayerRef = null
        }
      }

      LaunchedEffect(isActive, isPaused) {
        runCatching {
          if (isActive && !isPaused) {
            videoView.start()
          } else if (videoView.isPlaying) {
            videoView.pause()
          }
        }
      }

      AndroidView(
        factory = { videoView },
        modifier = Modifier.fillMaxSize(),
      )

      if (isPaused) {
        Box(
          modifier =
            Modifier.size(64.dp)
              .align(Alignment.Center)
              .clip(CircleShape)
              .background(Color(0x88000000)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = "Play",
            tint = Color.White,
            modifier = Modifier.size(38.dp),
          )
        }
      }
    } else {
      // Saved online Reel / Short / Spotlight preview card
      val bmp = thumbBitmap
      if (bmp != null) {
        Image(
          bitmap = bmp,
          contentDescription = record.title,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
        Box(
          modifier =
            Modifier.fillMaxSize()
              .background(
                Brush.verticalGradient(
                  listOf(Color(0x55000000), Color(0x33000000), Color(0xD9000000))
                )
              )
        )
      }

      Column(
        modifier = Modifier.align(Alignment.Center).padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Box(
          modifier =
            Modifier.size(64.dp)
              .clip(CircleShape)
              .background(platformColor.copy(alpha = 0.88f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.Videocam,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(32.dp),
          )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
          text =
            when {
              isUpgradingOffline -> "Downloading offline…"
              record.status == DownloadStatus.RUNNING || record.status == DownloadStatus.PENDING ->
                "Downloading offline…"
              record.status == DownloadStatus.FAILED ->
                "Download failed — retry below"
              else -> "Saved Reel — tap below to download offline"
            },
          color = Color.White,
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        )
        Spacer(modifier = Modifier.height(14.dp))
        if (!record.platformId.equals("yt", ignoreCase = true)) {
          Button(
            onClick = onDownloadOffline,
            enabled = !isUpgradingOffline,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F8A5A)),
            shape = RoundedCornerShape(50),
            modifier = Modifier.testTag("reel_player_download_offline"),
          ) {
            if (isUpgradingOffline) {
              CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp),
              )
            } else {
              Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = if (isUpgradingOffline) "Downloading…" else "Download Offline",
              fontWeight = FontWeight.Bold,
            )
          }
          Spacer(modifier = Modifier.height(10.dp))
        }
        OutlinedButton(
          onClick = onOpenInPlatformTab,
          shape = RoundedCornerShape(50),
          modifier = Modifier.testTag("reel_player_open_in_tab"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "Open in ${platformDisplayName(record.platformId)}",
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
          )
        }
      }
    }

    // Bottom info gradient overlay
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .align(Alignment.BottomStart)
          .background(
            Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))
          )
          .padding(start = 16.dp, end = 72.dp, bottom = 22.dp, top = 28.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
          color = platformColor,
          shape = RoundedCornerShape(6.dp),
        ) {
          Text(
            text = platformDisplayName(record.platformId),
            color = if (record.platformId.equals("sc", ignoreCase = true)) Color.Black else Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
          )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Surface(
          color = if (canPlayOffline) Color(0xFF1F7A53) else Color(0xFF474C63),
          shape = RoundedCornerShape(6.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          ) {
            if (canPlayOffline) {
              Icon(
                imageVector = Icons.Rounded.DownloadDone,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(11.dp),
              )
              Spacer(modifier = Modifier.width(3.dp))
            }
            Text(
              text = if (canPlayOffline) "OFFLINE" else record.format,
              color = Color.White,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = cleanReelDisplayTitle(record.title, record.fileName, platformDisplayName(record.platformId)),
        color = Color.White,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = "Swipe up or down for next reel",
        color = Color(0xFFB5BBD0),
        fontSize = 11.sp,
      )
    }

    // Right-side Reels action rail
    Column(
      modifier =
        Modifier.align(Alignment.BottomEnd)
          .padding(end = 10.dp, bottom = 26.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      IconButton(
        onClick = onOpenInPlatformTab,
        modifier = Modifier.clip(CircleShape).background(Color(0x66000000)),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
          contentDescription = "Open in app",
          tint = Color.White,
        )
      }
      IconButton(
        onClick = onShare,
        modifier = Modifier.clip(CircleShape).background(Color(0x66000000)),
      ) {
        Icon(
          imageVector = Icons.Rounded.Share,
          contentDescription = "Share reel",
          tint = Color.White,
        )
      }
      IconButton(
        onClick = onDelete,
        modifier = Modifier.clip(CircleShape).background(Color(0x66000000)),
      ) {
        Icon(
          imageVector = Icons.Rounded.DeleteOutline,
          contentDescription = "Delete reel",
          tint = Color(0xFFFF8A8A),
        )
      }
    }
  }
}
