package com.example.webview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

private val SwitcherBg = Color(0xFF0E0F14)
private val SwitcherDivider = Color(0xFF232533)
private val FacebookBlue = Color(0xFF1877F2)
private val YouTubeRed = Color(0xFFFF0033)
private val SnapchatYellow = Color(0xFFFFFC00)
private val ActiveGreenDot = Color(0xFF34D399)
private val DownloadBadgeRed = Color(0xFFE64545)

@Composable
fun PlatformSwitcherBar(
  activePlatform: SocialPlatform,
  isReelActivelyPlaying: Boolean,
  downloadsCount: Int,
  batchQuantityText: String,
  batchTargetCount: Int,
  batchCapturedCount: Int,
  onBatchQuantityChanged: (String) -> Unit,
  onStartOrCancelBatchDownload: () -> Unit,
  onSelectPlatform: (SocialPlatform) -> Unit,
  onOpenDownloads: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = SwitcherBg,
    modifier = modifier.fillMaxWidth().height(42.dp).testTag("platform_switcher_bar"),
  ) {
    Box(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
      Row(
        modifier = Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.Start,
        ) {
          PlatformSquareButton(
            platform = SocialPlatform.FACEBOOK,
            label = stringResource(R.string.cd_switch_facebook),
            selected = activePlatform == SocialPlatform.FACEBOOK,
            showReelDot = activePlatform == SocialPlatform.FACEBOOK && isReelActivelyPlaying,
            onClick = { onSelectPlatform(SocialPlatform.FACEBOOK) },
            testTag = "platform_facebook_button",
          )
          PlatformSquareButton(
            platform = SocialPlatform.YOUTUBE,
            label = stringResource(R.string.cd_switch_youtube),
            selected = activePlatform == SocialPlatform.YOUTUBE,
            showReelDot = activePlatform == SocialPlatform.YOUTUBE && isReelActivelyPlaying,
            onClick = { onSelectPlatform(SocialPlatform.YOUTUBE) },
            testTag = "platform_youtube_button",
          )
          PlatformSquareButton(
            platform = SocialPlatform.SNAPCHAT,
            label = stringResource(R.string.cd_switch_snapchat),
            selected = activePlatform == SocialPlatform.SNAPCHAT,
            showReelDot = activePlatform == SocialPlatform.SNAPCHAT && isReelActivelyPlaying,
            onClick = { onSelectPlatform(SocialPlatform.SNAPCHAT) },
            testTag = "platform_snapchat_button",
          )
          PlatformSquareButton(
            platform = SocialPlatform.INSTAGRAM,
            label = stringResource(R.string.cd_switch_instagram),
            selected = activePlatform == SocialPlatform.INSTAGRAM,
            showReelDot = activePlatform == SocialPlatform.INSTAGRAM && isReelActivelyPlaying,
            onClick = { onSelectPlatform(SocialPlatform.INSTAGRAM) },
            testTag = "platform_instagram_button",
          )
        }

        // Inline Quantity + Download box positioned right in the red-rectangle gap
        val isBatchActive = batchTargetCount > 0
        Box(
          modifier =
            Modifier.height(40.dp)
              .padding(horizontal = 2.dp)
              .testTag("inline_batch_reel_box"),
          contentAlignment = Alignment.Center,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
              Modifier.height(28.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0xFF171923))
                .border(
                  width = 1.dp,
                  color = if (isBatchActive) DownloadBadgeRed else Color(0xFF34394E),
                  shape = RoundedCornerShape(7.dp),
                )
                .padding(start = 4.dp, end = 2.dp),
          ) {
            if (isBatchActive) {
              Text(
                text = "$batchCapturedCount/$batchTargetCount",
                color = Color(0xFFFFA3A3),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp),
              )
            } else {
              BasicTextField(
                value = batchQuantityText,
                onValueChange = { next ->
                  val digits = next.filter { it.isDigit() }.take(2)
                  onBatchQuantityChanged(digits)
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                cursorBrush = SolidColor(DownloadBadgeRed),
                textStyle =
                  TextStyle(
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                  ),
                modifier =
                  Modifier.width(26.dp)
                    .height(22.dp)
                    .background(Color(0xFF232736), RoundedCornerShape(4.dp))
                    .testTag("batch_quantity_input"),
                decorationBox = { innerTextField ->
                  Box(contentAlignment = Alignment.Center) {
                    if (batchQuantityText.isEmpty()) {
                      Text(
                        text = "5",
                        color = Color(0xFF7D849B),
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                      )
                    }
                    innerTextField()
                  }
                },
              )
            }

            Spacer(modifier = Modifier.width(4.dp))

            Box(
              modifier =
                Modifier.height(22.dp)
                  .clip(RoundedCornerShape(5.dp))
                  .background(if (isBatchActive) Color(0xFF3A2429) else DownloadBadgeRed)
                  .clickable(onClick = onStartOrCancelBatchDownload)
                  .padding(horizontal = 7.dp)
                  .testTag("inline_batch_download_button"),
              contentAlignment = Alignment.Center,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = if (isBatchActive) Icons.Rounded.Close else Icons.Rounded.Download,
                  contentDescription = if (isBatchActive) "Stop batch save" else "Download reels",
                  tint = Color.White,
                  modifier = Modifier.size(13.dp),
                )
                if (!isBatchActive) {
                  Spacer(modifier = Modifier.width(2.dp))
                  Text(
                    text = "Get",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 10.sp,
                  )
                }
              }
            }
          }
        }

        // Right-edge corner Downloads screen button (larger & rich dark)
        Box(
          modifier =
            Modifier.width(42.dp)
              .fillMaxHeight()
              .clip(RoundedCornerShape(8.dp))
              .clickable(onClick = onOpenDownloads)
              .testTag("open_downloads_button"),
          contentAlignment = Alignment.Center,
        ) {
          Box(
            modifier =
              Modifier.size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1A2033))
                .border(BorderStroke(1.5.dp, Color(0xFF6B7699)), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.Download,
              contentDescription = stringResource(R.string.cd_open_downloads),
              tint = Color.White,
              modifier = Modifier.size(19.dp),
            )
          }

          if (downloadsCount > 0) {
            Box(
              modifier =
                Modifier.align(Alignment.TopEnd)
                  .padding(top = 1.dp, end = 1.dp)
                  .size(15.dp)
                  .clip(CircleShape)
                  .background(DownloadBadgeRed)
                  .border(1.dp, SwitcherBg, CircleShape),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = if (downloadsCount > 9) "9+" else downloadsCount.toString(),
                color = Color.White,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 8.5.sp,
              )
            }
          }
        }
      }

      HorizontalDivider(
        modifier = Modifier.align(Alignment.BottomCenter),
        thickness = 1.dp,
        color = SwitcherDivider,
      )
    }
  }
}

@Composable
private fun PlatformSquareButton(
  platform: SocialPlatform,
  label: String,
  selected: Boolean,
  showReelDot: Boolean,
  onClick: () -> Unit,
  testTag: String,
) {
  val visualShape = RoundedCornerShape(6.dp)
  Box(
    modifier =
      Modifier.minimumInteractiveComponentSize()
        .widthIn(min = 38.dp)
        .fillMaxHeight()
        .clickable(onClick = onClick)
        .semantics {
          contentDescription = label
          this.selected = selected
        }
        .testTag(testTag),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier =
        Modifier.size(24.dp)
          .alpha(if (selected) 1f else 0.78f)
          .then(
            if (selected) {
              Modifier.border(BorderStroke(1.5.dp, Color.White), shape = visualShape)
            } else {
              Modifier.border(BorderStroke(0.75.dp, Color(0x33FFFFFF)), shape = visualShape)
            }
          )
          .padding(if (selected) 1.5.dp else 0.dp)
          .clip(RoundedCornerShape(5.dp)),
      contentAlignment = Alignment.Center,
    ) {
      when (platform) {
        SocialPlatform.FACEBOOK -> FacebookBadgeIcon()
        SocialPlatform.YOUTUBE -> YouTubeBadgeIcon()
        SocialPlatform.SNAPCHAT -> SnapchatBadgeIcon()
        SocialPlatform.INSTAGRAM -> InstagramBadgeIcon()
      }
    }

    if (selected) {
      Box(
        modifier =
          Modifier.align(Alignment.BottomCenter)
            .padding(bottom = 1.5.dp)
            .size(width = 14.dp, height = 2.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White)
      )
    }

    if (showReelDot) {
      Box(
        modifier =
          Modifier.align(Alignment.TopEnd)
            .padding(top = 4.dp, end = 4.dp)
            .size(6.dp)
            .clip(CircleShape)
            .background(ActiveGreenDot)
            .border(1.dp, SwitcherBg, CircleShape)
      )
    }
  }
}

@Composable
private fun FacebookBadgeIcon() {
  Box(
    modifier = Modifier.size(24.dp).background(FacebookBlue),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = "f",
      color = Color.White,
      fontSize = 16.sp,
      fontWeight = FontWeight.ExtraBold,
      lineHeight = 16.sp,
    )
  }
}

@Composable
private fun YouTubeBadgeIcon() {
  Box(
    modifier = Modifier.size(24.dp).background(YouTubeRed),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = Icons.Rounded.PlayArrow,
      contentDescription = null,
      tint = Color.White,
      modifier = Modifier.size(15.dp),
    )
  }
}

@Composable
private fun SnapchatBadgeIcon() {
  Box(
    modifier = Modifier.size(24.dp).background(SnapchatYellow),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.size(14.dp)) {
      val w = size.width
      val h = size.height
      val ghost =
        Path().apply {
          moveTo(w * 0.50f, h * 0.14f)
          cubicTo(w * 0.30f, h * 0.14f, w * 0.25f, h * 0.30f, w * 0.25f, h * 0.44f)
          lineTo(w * 0.25f, h * 0.50f)
          lineTo(w * 0.17f, h * 0.52f)
          lineTo(w * 0.24f, h * 0.59f)
          cubicTo(w * 0.21f, h * 0.68f, w * 0.13f, h * 0.72f, w * 0.12f, h * 0.76f)
          cubicTo(w * 0.12f, h * 0.80f, w * 0.22f, h * 0.81f, w * 0.27f, h * 0.82f)
          cubicTo(w * 0.31f, h * 0.86f, w * 0.39f, h * 0.89f, w * 0.50f, h * 0.89f)
          cubicTo(w * 0.61f, h * 0.89f, w * 0.69f, h * 0.86f, w * 0.73f, h * 0.82f)
          cubicTo(w * 0.78f, h * 0.81f, w * 0.88f, h * 0.80f, w * 0.88f, h * 0.76f)
          cubicTo(w * 0.87f, h * 0.72f, w * 0.79f, h * 0.68f, w * 0.76f, h * 0.59f)
          lineTo(w * 0.83f, h * 0.52f)
          lineTo(w * 0.75f, h * 0.50f)
          lineTo(w * 0.75f, h * 0.44f)
          cubicTo(w * 0.75f, h * 0.30f, w * 0.70f, h * 0.14f, w * 0.50f, h * 0.14f)
          close()
        }
      drawPath(ghost, color = Color.White)
      drawPath(ghost, color = Color(0xFF141414), style = Stroke(width = w * 0.085f))
    }
  }
}

@Composable
private fun InstagramBadgeIcon() {
  Box(
    modifier =
      Modifier.size(24.dp)
        .background(
          brush =
            Brush.linearGradient(
              colors = listOf(Color(0xFFF58529), Color(0xFFDD2A7B), Color(0xFF8134AF))
            )
        ),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.size(14.dp)) {
      val stroke = size.width * 0.11f
      drawRoundRect(
        color = Color.White,
        topLeft = Offset(stroke, stroke),
        size = Size(size.width - stroke * 2f, size.height - stroke * 2f),
        cornerRadius = CornerRadius(size.width * 0.25f, size.width * 0.25f),
        style = Stroke(width = stroke),
      )
      drawCircle(
        color = Color.White,
        radius = size.width * 0.19f,
        style = Stroke(width = stroke),
      )
      drawCircle(
        color = Color.White,
        radius = size.width * 0.065f,
        center = Offset(size.width * 0.71f, size.height * 0.29f),
      )
    }
  }
}
