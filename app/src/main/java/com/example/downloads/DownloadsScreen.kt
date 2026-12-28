package com.example.downloads

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL

private val DownloadsBg = Color(0xFF0E0F14)
private val DownloadsSurface = Color(0xFF171923)
private val DownloadsBorder = Color(0xFF282C3C)
private val AccentRed = Color(0xFFE64545)

private enum class DownloadFilter(val label: String) {
  ALL("All"),
  VIDEO("Video"),
  AUDIO("Audio"),
  ACTIVE("Active"),
}

@Composable
fun DownloadsScreen(
  downloads: List<DownloadRecord>,
  onBack: () -> Unit,
  onGrabCurrentVideo: () -> Unit,
  onSubmitLink: (String) -> Unit,
  onOpenReelsPlayer: (List<DownloadRecord>, Int) -> Unit,
  onOpenFile: (DownloadRecord) -> Unit,
  onShareFile: (DownloadRecord) -> Unit,
  onDeleteFile: (DownloadRecord) -> Unit,
  onDeleteAllFiles: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)

  var selectedFilter by remember { mutableStateOf(DownloadFilter.ALL) }
  var showPasteBox by remember { mutableStateOf(false) }
  var showDeleteAllDialog by remember { mutableStateOf(false) }
  var pastedUrl by remember { mutableStateOf("") }

  val filteredDownloads =
    remember(downloads, selectedFilter) {
      when (selectedFilter) {
        DownloadFilter.ALL -> downloads
        DownloadFilter.VIDEO -> downloads.filter { it.category == MediaCategory.VIDEO }
        DownloadFilter.AUDIO -> downloads.filter { it.category == MediaCategory.AUDIO }
        DownloadFilter.ACTIVE ->
          downloads.filter {
            it.status == DownloadStatus.PENDING ||
              it.status == DownloadStatus.RUNNING ||
              it.status == DownloadStatus.PAUSED
          }
      }
    }

  val reelGridItems =
    remember(downloads) {
      downloads.filter { it.category == MediaCategory.VIDEO }
    }

  Surface(
    color = DownloadsBg,
    modifier = modifier.fillMaxSize().testTag("downloads_screen"),
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      // Top header bar
      Surface(color = DownloadsSurface, modifier = Modifier.fillMaxWidth()) {
        Column {
          Row(
            modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(
              onClick = onBack,
              modifier = Modifier.testTag("downloads_back_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                tint = Color.White,
              )
            }

            Column(modifier = Modifier.weight(1f)) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = stringResource(R.string.downloads_title),
                  color = Color.White,
                  style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                  maxLines = 1,
                )
                Surface(
                  color = AccentRed.copy(alpha = 0.16f),
                  shape = RoundedCornerShape(6.dp),
                  border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.65f)),
                  modifier = Modifier.testTag("downloads_brand_badge"),
                ) {
                  Text(
                    text = stringResource(R.string.app_name),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                  )
                }
              }
              Text(
                text = "${downloads.size} items · Short Reel Format",
                color = Color(0xFF9AA1B5),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }

            IconButton(
              onClick = { showPasteBox = !showPasteBox },
              modifier = Modifier.testTag("downloads_paste_toggle_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.AddLink,
                contentDescription = stringResource(R.string.paste_link_action),
                tint = if (showPasteBox) AccentRed else Color.White,
              )
            }
          }
          HorizontalDivider(color = DownloadsBorder, thickness = 1.dp)
        }
      }

      // Quick actions: Current Video + Paste Link
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Button(
          onClick = onGrabCurrentVideo,
          colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = Color.White),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.weight(1f).testTag("grab_current_video_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Download,
            contentDescription = null,
            modifier = Modifier.size(17.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.grab_active_video),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
          )
        }

        OutlinedButton(
          onClick = { showPasteBox = !showPasteBox },
          border = BorderStroke(1.dp, DownloadsBorder),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.weight(1f).testTag("toggle_paste_link_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.AddLink,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(17.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.paste_link_action),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
          )
        }
      }

      // Expandable paste URL input
      AnimatedVisibility(visible = showPasteBox) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
          OutlinedTextField(
            value = pastedUrl,
            onValueChange = { pastedUrl = it },
            placeholder = {
              Text(
                text = stringResource(R.string.paste_url_hint),
                color = Color(0xFF7D849B),
                style = MaterialTheme.typography.bodySmall,
              )
            },
            singleLine = true,
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = AccentRed,
                unfocusedBorderColor = DownloadsBorder,
                focusedContainerColor = DownloadsSurface,
                unfocusedContainerColor = DownloadsSurface,
              ),
            modifier = Modifier.fillMaxWidth().testTag("paste_url_input"),
          )
          Spacer(modifier = Modifier.height(6.dp))
          Button(
            onClick = {
              if (pastedUrl.isNotBlank()) {
                onSubmitLink(pastedUrl.trim())
                pastedUrl = ""
                showPasteBox = false
              }
            },
            enabled = pastedUrl.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = AccentRed),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().testTag("check_pasted_link_button"),
          ) {
            Text(
              text = stringResource(R.string.resolve_link_button),
              fontWeight = FontWeight.Bold,
            )
          }
          Spacer(modifier = Modifier.height(6.dp))
        }
      }

      // Filter chips + Delete All button (right side)
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          DownloadFilter.entries.forEach { filter ->
            FilterChip(
              selected = selectedFilter == filter,
              onClick = { selectedFilter = filter },
              label = {
                Text(
                  text = filter.label,
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                )
              },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = AccentRed.copy(alpha = 0.22f),
                  selectedLabelColor = Color(0xFFFF8F8F),
                  containerColor = DownloadsSurface,
                  labelColor = Color(0xFFB5BBD0),
                ),
              border =
                FilterChipDefaults.filterChipBorder(
                  enabled = true,
                  selected = selectedFilter == filter,
                  selectedBorderColor = AccentRed,
                  borderColor = DownloadsBorder,
                ),
              modifier = Modifier.testTag("download_filter_${filter.name.lowercase()}"),
            )
          }
        }

        Spacer(modifier = Modifier.width(6.dp))

        val canDeleteAll = downloads.isNotEmpty()
        Surface(
          color = if (canDeleteAll) AccentRed.copy(alpha = 0.16f) else DownloadsSurface,
          shape = RoundedCornerShape(8.dp),
          border =
            BorderStroke(
              1.dp,
              if (canDeleteAll) AccentRed.copy(alpha = 0.7f) else DownloadsBorder,
            ),
          modifier =
            Modifier.height(32.dp)
              .clip(RoundedCornerShape(8.dp))
              .clickable(enabled = canDeleteAll) { showDeleteAllDialog = true }
              .testTag("delete_all_downloads_button"),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.DeleteSweep,
              contentDescription = "Delete all",
              tint = if (canDeleteAll) Color(0xFFFF8F8F) else Color(0xFF5D647A),
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = "Delete All",
              color = if (canDeleteAll) Color(0xFFFFB2B2) else Color(0xFF5D647A),
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              maxLines = 1,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(6.dp))

      if (filteredDownloads.isEmpty()) {
        Box(
          modifier = Modifier.fillMaxWidth().weight(1f).padding(32.dp),
          contentAlignment = Alignment.Center,
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
              imageVector = Icons.Rounded.VideoLibrary,
              contentDescription = null,
              tint = Color(0xFF474C63),
              modifier = Modifier.size(56.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
              text = stringResource(R.string.downloads_empty_title),
              color = Color.White,
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = stringResource(R.string.downloads_empty_subtitle),
              color = Color(0xFF9AA1B5),
              style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
            )
          }
        }
      } else if (selectedFilter == DownloadFilter.ALL && reelGridItems.isNotEmpty()) {
        // Vertical Short-Reel 2-column grid for ALL tab — tap any card to swipe through Reels!
        Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "All Reels (${reelGridItems.size})",
              color = Color(0xFFD0D4E4),
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            )
            Surface(
              color = AccentRed.copy(alpha = 0.2f),
              shape = RoundedCornerShape(50),
              border = BorderStroke(1.dp, AccentRed),
              modifier =
                Modifier.clip(RoundedCornerShape(50))
                  .clickable { onOpenReelsPlayer(reelGridItems, 0) }
                  .testTag("watch_all_reels_button"),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.PlayArrow,
                  contentDescription = null,
                  tint = Color(0xFFFF8F8F),
                  modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                  text = "Watch Reels",
                  color = Color(0xFFFFB2B2),
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Bold,
                )
              }
            }
          }

          LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().weight(1f).testTag("all_reels_grid"),
          ) {
            itemsIndexed(reelGridItems, key = { _, item -> item.systemId }) { index, record ->
              ReelThumbnailCard(
                record = record,
                onClick = { onOpenReelsPlayer(reelGridItems, index) },
                onDelete = { onDeleteFile(record) },
              )
            }
          }
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(filteredDownloads, key = { it.systemId }) { record ->
            DownloadRecordCard(
              record = record,
              onOpen = {
                if (record.category == MediaCategory.VIDEO && record.status == DownloadStatus.SAVED_LINK) {
                  val idx = reelGridItems.indexOfFirst { it.systemId == record.systemId }.coerceAtLeast(0)
                  onOpenReelsPlayer(reelGridItems, idx)
                } else {
                  onOpenFile(record)
                }
              },
              onShare = { onShareFile(record) },
              onDelete = { onDeleteFile(record) },
            )
          }
          item { Spacer(modifier = Modifier.height(16.dp)) }
        }
      }
    }

    if (showDeleteAllDialog) {
      AlertDialog(
        onDismissRequest = { showDeleteAllDialog = false },
        containerColor = DownloadsSurface,
        titleContentColor = Color.White,
        textContentColor = Color(0xFFB5BBD0),
        title = {
          Text(
            text = "Delete all items?",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          )
        },
        text = {
          Text(
            text = "All ${downloads.size} downloaded and saved reels will be removed from this list.",
            style = MaterialTheme.typography.bodySmall,
          )
        },
        confirmButton = {
          Button(
            onClick = {
              showDeleteAllDialog = false
              onDeleteAllFiles()
            },
            colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = Color.White),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.testTag("confirm_delete_all_button"),
          ) {
            Text(text = "Delete All", fontWeight = FontWeight.Bold)
          }
        },
        dismissButton = {
          TextButton(
            onClick = { showDeleteAllDialog = false },
            modifier = Modifier.testTag("cancel_delete_all_button"),
          ) {
            Text(text = "Cancel", color = Color(0xFFB5BBD0))
          }
        },
      )
    }
  }
}

@Composable
private fun ReelThumbnailCard(
  record: DownloadRecord,
  onClick: () -> Unit,
  onDelete: () -> Unit,
) {
  var thumbBitmap by remember(record.thumbnailUrl) { mutableStateOf<ImageBitmap?>(null) }
  LaunchedEffect(record.thumbnailUrl) {
    val url = record.thumbnailUrl
    if (!url.isNullOrBlank()) {
      thumbBitmap =
        withContext(Dispatchers.IO) {
          runCatching {
              URL(url).openStream().use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
              }
            }
            .getOrNull()
        }
    }
  }

  val platformColor =
    when (record.platformId.lowercase()) {
      "fb" -> Color(0xFF1877F2)
      "yt" -> Color(0xFFFF0033)
      "sc" -> Color(0xFFE5CF00)
      "ig" -> Color(0xFFDD2A7B)
      else -> Color(0xFF5A627A)
    }

  val isOffline = record.status == DownloadStatus.COMPLETED

  Box(
    modifier =
      Modifier.fillMaxWidth()
        .aspectRatio(9f / 14f)
        .clip(RoundedCornerShape(12.dp))
        .background(
          Brush.verticalGradient(
            listOf(platformColor.copy(alpha = 0.25f), Color(0xFF151822), Color(0xFF0B0D12))
          )
        )
        .clickable(onClick = onClick)
        .testTag("reel_grid_card_${record.systemId}"),
  ) {
    val bmp = thumbBitmap
    if (bmp != null) {
      Image(
        bitmap = bmp,
        contentDescription = record.title,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      Icon(
        imageVector = Icons.Rounded.Videocam,
        contentDescription = null,
        tint = platformColor.copy(alpha = 0.7f),
        modifier = Modifier.size(42.dp).align(Alignment.Center),
      )
    }

    // Play pill center
    Box(
      modifier =
        Modifier.size(38.dp)
          .align(Alignment.Center)
          .clip(CircleShape)
          .background(Color(0x88000000)),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Rounded.PlayArrow,
        contentDescription = "Play reel",
        tint = Color.White,
        modifier = Modifier.size(24.dp),
      )
    }

    // Top row: Clear platform badge + Offline status + Delete
    Row(
      modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(6.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.weight(1f, fill = false).padding(end = 4.dp),
      ) {
        Surface(color = platformColor, shape = RoundedCornerShape(5.dp)) {
          Text(
            text = platformDisplayName(record.platformId),
            color = if (record.platformId.equals("sc", ignoreCase = true)) Color.Black else Color.White,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
          )
        }
        Surface(
          color = if (isOffline) Color(0xFF1F7A53) else Color(0xCC242838),
          shape = RoundedCornerShape(5.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
          ) {
            if (isOffline) {
              Icon(
                imageVector = Icons.Rounded.DownloadDone,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(10.dp),
              )
              Spacer(modifier = Modifier.width(2.dp))
            }
            Text(
              text =
                when (record.status) {
                  DownloadStatus.COMPLETED -> "OFFLINE"
                  DownloadStatus.RUNNING, DownloadStatus.PENDING -> "DL…"
                  DownloadStatus.SAVED_LINK -> "SAVED"
                  else -> record.format
                },
              color = Color.White,
              fontSize = 8.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
            )
          }
        }
      }

      Box(
        modifier =
          Modifier.size(26.dp)
            .clip(CircleShape)
            .background(Color(0xB3000000))
            .clickable(onClick = onDelete),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.DeleteOutline,
          contentDescription = "Delete",
          tint = Color(0xFFFFA5A5),
          modifier = Modifier.size(15.dp),
        )
      }
    }

    // Bottom dark scrim + clean sanitized title (prevents clashing with video text)
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .align(Alignment.BottomCenter)
          .background(
            Brush.verticalGradient(
              listOf(Color.Transparent, Color(0xD90B0D12), Color(0xF80B0D12))
            )
          )
          .padding(start = 8.dp, end = 8.dp, top = 20.dp, bottom = 8.dp),
    ) {
      Text(
        text = cleanReelDisplayTitle(record.title, record.fileName, platformDisplayName(record.platformId)),
        color = Color.White,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, lineHeight = 14.sp),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun DownloadRecordCard(
  record: DownloadRecord,
  onOpen: () -> Unit,
  onShare: () -> Unit,
  onDelete: () -> Unit,
) {
  val platformColor =
    when (record.platformId.lowercase()) {
      "fb" -> Color(0xFF1877F2)
      "yt" -> Color(0xFFFF0033)
      "sc" -> Color(0xFFF3DC00)
      "ig" -> Color(0xFFDD2A7B)
      else -> Color(0xFF5A627A)
    }

  Surface(
    color = DownloadsSurface,
    border = BorderStroke(1.dp, DownloadsBorder),
    shape = RoundedCornerShape(12.dp),
    modifier = Modifier.fillMaxWidth().testTag("download_card_${record.systemId}"),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier =
            Modifier.size(44.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(platformColor.copy(alpha = 0.22f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector =
              when (record.category) {
                MediaCategory.AUDIO -> Icons.Rounded.MusicNote
                MediaCategory.IMAGE -> Icons.Rounded.Image
                MediaCategory.VIDEO -> Icons.Rounded.Videocam
              },
            contentDescription = null,
            tint = platformColor,
            modifier = Modifier.size(22.dp),
          )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = cleanReelDisplayTitle(record.title, record.fileName, platformDisplayName(record.platformId)),
            color = Color.White,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(3.dp))
          Text(
            text =
              "${platformDisplayName(record.platformId)} · ${record.qualityLabel} ${record.format} · ${formatSizeLine(record)}",
            color = Color(0xFF9AA1B5),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      if (record.status == DownloadStatus.RUNNING || record.status == DownloadStatus.PENDING) {
        Spacer(modifier = Modifier.height(8.dp))
        val progress =
          if (record.bytesTotal > 0) {
            (record.bytesDownloaded.toFloat() / record.bytesTotal.toFloat()).coerceIn(0f, 1f)
          } else {
            null
          }
        if (progress != null) {
          LinearProgressIndicator(
            progress = { progress },
            color = AccentRed,
            trackColor = DownloadsBorder,
            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
          )
        } else {
          LinearProgressIndicator(
            color = AccentRed,
            trackColor = DownloadsBorder,
            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
          )
        }
      }

      Spacer(modifier = Modifier.height(6.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text =
            when (record.status) {
              DownloadStatus.COMPLETED -> "Offline Ready"
              DownloadStatus.SAVED_LINK -> "Saved Reel"
              DownloadStatus.RUNNING -> "Downloading…"
              DownloadStatus.PENDING -> "Starting…"
              DownloadStatus.PAUSED -> "Paused"
              DownloadStatus.FAILED -> "Failed"
            },
          color =
            when (record.status) {
              DownloadStatus.COMPLETED -> Color(0xFF34D399)
              DownloadStatus.SAVED_LINK -> Color(0xFF93C5FD)
              DownloadStatus.FAILED -> Color(0xFFFF7A7A)
              else -> Color(0xFFFBBF24)
            },
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
          if (record.status == DownloadStatus.COMPLETED || record.status == DownloadStatus.SAVED_LINK) {
            IconButton(
              onClick = onOpen,
              modifier = Modifier.testTag("open_download_${record.systemId}"),
            ) {
              Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Play",
                tint = Color.White,
              )
            }
          }
          IconButton(
            onClick = onShare,
            modifier = Modifier.testTag("share_download_${record.systemId}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Share,
              contentDescription = "Share",
              tint = Color(0xFFB5BBD0),
            )
          }
          IconButton(
            onClick = onDelete,
            modifier = Modifier.testTag("delete_download_${record.systemId}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.DeleteOutline,
              contentDescription = "Delete",
              tint = Color(0xFFFF8A8A),
            )
          }
        }
      }
    }
  }
}

private fun formatSizeLine(record: DownloadRecord): String {
  if (record.status == DownloadStatus.SAVED_LINK) return "Short Reel"
  val total = record.bytesTotal
  val done = record.bytesDownloaded
  return when {
    total > 0 && record.status == DownloadStatus.COMPLETED -> formatBytes(total)
    total > 0 -> "${formatBytes(done)} / ${formatBytes(total)}"
    done > 0 -> formatBytes(done)
    else -> "Queued"
  }
}

private fun formatBytes(bytes: Long): String {
  val mb = bytes / (1024.0 * 1024.0)
  return if (mb >= 1.0) {
    String.format(java.util.Locale.US, "%.1f MB", mb)
  } else {
    val kb = bytes / 1024.0
    String.format(java.util.Locale.US, "%.0f KB", kb)
  }
}

internal fun platformDisplayName(platformId: String): String =
  when (platformId.lowercase()) {
    "ig", "instagram" -> "Instagram"
    "fb", "facebook" -> "Facebook"
    "yt", "youtube" -> "YouTube"
    "sc", "snapchat" -> "Snapchat"
    else -> platformId.uppercase().ifBlank { "Reel" }
  }

internal fun cleanReelDisplayTitle(rawTitle: String, fallbackFileName: String, platformName: String): String {
  val base = rawTitle.ifBlank { fallbackFileName }.trim()
  if (base.isBlank()) return "$platformName Reel"
  var cleaned =
    base
      .replace(Regex("\\s*[•·]\\s*Follow(ing)?\\b", RegexOption.IGNORE_CASE), " ·")
      .replace(Regex("\\bFollow(ing)?\\b", RegexOption.IGNORE_CASE), "")
      .replace(Regex("\\.{2,}\\s*more\\b", RegexOption.IGNORE_CASE), "")
      .replace(Regex("…\\s*more\\b", RegexOption.IGNORE_CASE), "")
      .replace(Regex("(\\s+\\d+(?:\\.\\d+)?[KMBkmb]?){2,}\\s*$"), "")
      .replace(Regex("\\s*[•·]\\s*[•·]+"), " ·")
      .replace(Regex("\\s+"), " ")
      .trim(' ', '·', '•', '-', '_')
  return cleaned.ifBlank { "$platformName Reel" }
}
