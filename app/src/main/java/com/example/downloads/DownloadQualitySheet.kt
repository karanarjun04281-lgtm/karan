package com.example.downloads

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.webview.SocialPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL

private val PickerAccentRed = Color(0xFFE64545)
private val SheetBg = Color(0xFF14161E)
private val CardBg = Color(0xFF1C1F2B)
private val RowDivider = Color(0xFF282C3C)

@Composable
fun DownloadQualitySheet(
  media: ResolvedMediaShare,
  onDismiss: () -> Unit,
  onConfirmDownload: (ResolvedMediaShare, QualityOption) -> Unit,
  onSaveBookmark: (ResolvedMediaShare) -> Unit,
  onOpenInApp: (ResolvedMediaShare) -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onDismiss)

  var selectedOption by remember(media.originalUrl) {
    mutableStateOf(QualityOption.VIDEO_OPTIONS.first { it.id == "video_720" })
  }
  var thumbnailBitmap by remember(media.thumbnailUrl) { mutableStateOf<ImageBitmap?>(null) }

  LaunchedEffect(media.thumbnailUrl) {
    val thumbUrl = media.thumbnailUrl
    if (!thumbUrl.isNullOrBlank()) {
      thumbnailBitmap =
        withContext(Dispatchers.IO) {
          runCatching {
              URL(thumbUrl).openStream().use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
              }
            }
            .getOrNull()
        }
    } else {
      thumbnailBitmap = null
    }
  }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(Color(0xB3000000))
        .clickable(onClick = onDismiss)
        .testTag("download_quality_overlay"),
    contentAlignment = Alignment.BottomCenter,
  ) {
    Surface(
      shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
      color = SheetBg,
      modifier =
        Modifier.fillMaxWidth()
          .clickable(enabled = false) {}
          .testTag("download_quality_sheet"),
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        // Header row with title & close button
        Row(
          modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = media.platform?.label ?: "Media Download",
            color = PickerAccentRed,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = onDismiss,
            modifier = Modifier.testTag("close_quality_sheet_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = "Close",
              tint = Color(0xFFB8BDD0),
            )
          }
        }

        Column(
          modifier =
            Modifier.fillMaxWidth()
              .weight(1f, fill = false)
              .verticalScroll(rememberScrollState())
              .padding(horizontal = 16.dp),
        ) {
          // Thumbnail + Video title card
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier =
                Modifier.size(width = 104.dp, height = 62.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .background(CardBg),
              contentAlignment = Alignment.Center,
            ) {
              val bmp = thumbnailBitmap
              if (bmp != null) {
                Image(
                  bitmap = bmp,
                  contentDescription = media.title,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize(),
                )
              } else {
                Icon(
                  imageVector = Icons.Rounded.Videocam,
                  contentDescription = null,
                  tint = PickerAccentRed,
                  modifier = Modifier.size(28.dp),
                )
              }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = media.title,
                color = Color.White,
                style =
                  MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 19.sp,
                  ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
              Spacer(modifier = Modifier.height(6.dp))
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Rounded.Folder,
                  contentDescription = null,
                  tint = Color(0xFF9AA1B5),
                  modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = stringResource(R.string.save_path_label),
                  color = Color(0xFF9AA1B5),
                  style = MaterialTheme.typography.labelSmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }

          if (media.isLoading) {
            Spacer(modifier = Modifier.height(24.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.Center,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              CircularProgressIndicator(
                color = PickerAccentRed,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(20.dp),
              )
              Spacer(modifier = Modifier.width(10.dp))
              Text(
                text = "Checking media link…",
                color = Color(0xFFD0D4E4),
                style = MaterialTheme.typography.bodySmall,
              )
            }
            Spacer(modifier = Modifier.height(20.dp))
          } else {
            Spacer(modifier = Modifier.height(14.dp))

            // Honest status notice when link uses protected streaming (no fake downloads!)
            if (!media.isDirectDownloadable) {
              Surface(
                color = Color(0xFF1A2234),
                border = BorderStroke(1.dp, Color(0xFF334B75)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
              ) {
                Row(
                  modifier = Modifier.padding(12.dp),
                  verticalAlignment = Alignment.Top,
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = Color(0xFF7FB2FF),
                    modifier = Modifier.size(18.dp).padding(top = 1.dp),
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text =
                      media.statusMessage
                        ?: "This platform uses protected streaming. Tap 'Save Reel' to keep it in Downloads → All, or 'Open in App' to watch now.",
                    color = Color(0xFFD8E6FF),
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                  )
                }
              }

              Text(
                text = "Quality picker (144P–1080P MP4 / MP3) activates automatically for direct .mp4 / .mp3 links.",
                color = Color(0xFF8C92A8),
                style = MaterialTheme.typography.labelSmall.copy(lineHeight = 16.sp),
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp),
              )
            } else {
              // Music / Audio section
              QualitySectionHeader(
                icon = Icons.Rounded.MusicNote,
                title = stringResource(R.string.quality_music_section),
              )
              QualityOption.AUDIO_OPTIONS.forEach { option ->
                QualityRadioRow(
                  option = option,
                  selected = selectedOption.id == option.id,
                  enabled = true,
                  onClick = { selectedOption = option },
                )
              }

              Spacer(modifier = Modifier.height(10.dp))
              HorizontalDivider(color = RowDivider, thickness = 1.dp)
              Spacer(modifier = Modifier.height(10.dp))

              // Video section
              QualitySectionHeader(
                icon = Icons.Rounded.Videocam,
                title = stringResource(R.string.quality_video_section),
              )
              QualityOption.VIDEO_OPTIONS.forEach { option ->
                QualityRadioRow(
                  option = option,
                  selected = selectedOption.id == option.id,
                  enabled = true,
                  onClick = { selectedOption = option },
                )
              }
            }
          }
          Spacer(modifier = Modifier.height(12.dp))
        }

        // Bottom CTA row
        Surface(color = SheetBg, tonalElevation = 4.dp) {
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (!media.isDirectDownloadable && media.platform != null) {
              OutlinedButton(
                onClick = { onOpenInApp(media) },
                border = BorderStroke(1.dp, Color(0xFF454A60)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f).testTag("open_shared_in_app_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                  contentDescription = null,
                  tint = Color.White,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = stringResource(R.string.open_in_app_button),
                  color = Color.White,
                  fontWeight = FontWeight.SemiBold,
                )
              }
            }

            Button(
              onClick = {
                if (media.isDirectDownloadable) {
                  onConfirmDownload(media, selectedOption)
                } else {
                  onSaveBookmark(media)
                }
              },
              enabled = !media.isLoading,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = PickerAccentRed,
                  contentColor = Color.White,
                  disabledContainerColor = Color(0xFF3A3D4D),
                  disabledContentColor = Color(0xFF8B90A6),
                ),
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.weight(1f).testTag("confirm_quality_download_button"),
            ) {
              Icon(
                imageVector =
                  if (media.isDirectDownloadable) Icons.Rounded.Download else Icons.Rounded.BookmarkAdd,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text =
                  if (media.isDirectDownloadable) {
                    stringResource(R.string.download_button)
                  } else {
                    "Save Reel"
                  },
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun QualitySectionHeader(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  title: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier.size(26.dp).clip(CircleShape).background(PickerAccentRed),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = Color.White,
        modifier = Modifier.size(15.dp),
      )
    }
    Spacer(modifier = Modifier.width(10.dp))
    Text(
      text = title,
      color = Color.White,
      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
    )
  }
}

@Composable
private fun QualityRadioRow(
  option: QualityOption,
  selected: Boolean,
  enabled: Boolean,
  onClick: () -> Unit,
) {
  val textColor =
    when {
      selected && enabled -> PickerAccentRed
      enabled -> Color(0xFFE7E9F2)
      else -> Color(0xFF6B7085)
    }
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(8.dp))
        .clickable(enabled = enabled, onClick = onClick)
        .padding(vertical = 2.dp, horizontal = 2.dp)
        .testTag("quality_option_${option.id}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    RadioButton(
      selected = selected,
      onClick = if (enabled) onClick else null,
      enabled = enabled,
      colors =
        RadioButtonDefaults.colors(
          selectedColor = PickerAccentRed,
          unselectedColor = Color(0xFF7B8198),
          disabledSelectedColor = Color(0xFF55596D),
          disabledUnselectedColor = Color(0xFF424658),
        ),
    )
    Text(
      text = option.label,
      color = textColor,
      style =
        MaterialTheme.typography.bodyMedium.copy(
          fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
        ),
      modifier = Modifier.weight(1f),
    )
    Text(
      text = option.format,
      color = textColor.copy(alpha = 0.85f),
      style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
      modifier = Modifier.width(48.dp),
    )
    Text(
      text = option.hintSize,
      color = if (selected && enabled) PickerAccentRed else Color(0xFF8C92A8),
      style = MaterialTheme.typography.labelSmall,
    )
  }
}
