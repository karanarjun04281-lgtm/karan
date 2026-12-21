package com.example.downloads

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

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
  onOpenFile: (DownloadRecord) -> Unit,
  onShareFile: (DownloadRecord) -> Unit,
  onDeleteFile: (DownloadRecord) -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)

  var selectedFilter by remember { mutableStateOf(DownloadFilter.ALL) }
  var showPasteBox by remember { mutableStateOf(false) }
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
              Text(
                text = stringResource(R.string.downloads_title),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              )
              Text(
                text = "${downloads.size} files saved in Downloads/ArenaInstagram",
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

      // Filter chips
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(filteredDownloads, key = { it.systemId }) { record ->
            DownloadRecordCard(
              record = record,
              onOpen = { onOpenFile(record) },
              onShare = { onShareFile(record) },
              onDelete = { onDeleteFile(record) },
            )
          }
          item { Spacer(modifier = Modifier.height(16.dp)) }
        }
      }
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
            text = record.title.ifBlank { record.fileName },
            color = Color.White,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(3.dp))
          Text(
            text =
              "${record.platformId.uppercase()} · ${record.qualityLabel} ${record.format} · ${formatSizeLine(record)}",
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
              DownloadStatus.COMPLETED -> "Completed"
              DownloadStatus.RUNNING -> "Downloading…"
              DownloadStatus.PENDING -> "Starting…"
              DownloadStatus.PAUSED -> "Paused"
              DownloadStatus.FAILED -> "Failed"
            },
          color =
            when (record.status) {
              DownloadStatus.COMPLETED -> Color(0xFF34D399)
              DownloadStatus.FAILED -> Color(0xFFFF7A7A)
              else -> Color(0xFFFBBF24)
            },
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
          if (record.status == DownloadStatus.COMPLETED) {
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
