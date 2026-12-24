package com.example.share

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val SheetBg = Color(0xFF1E1F26)
private val SheetBorder = Color(0xFF333645)
private val LinkBoxBg = Color(0xFF121318)
private val AccentRed = Color(0xFFE64545)

@Composable
fun ShareApkSheet(
  inviteUrl: String,
  onSelectTarget: (ShareTarget, Boolean) -> Unit,
  onSendFullApk: () -> Unit,
  onCopyLink: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onDismiss)
  var shareAsApk by remember { mutableStateOf(true) }
  var showAppTargets by remember { mutableStateOf(false) }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(Color(0xAA000000))
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          onClick = onDismiss,
        )
        .testTag("share_apk_sheet_overlay"),
    contentAlignment = Alignment.BottomCenter,
  ) {
    Surface(
      color = SheetBg,
      shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
      border = BorderStroke(1.dp, SheetBorder),
      modifier =
        Modifier.fillMaxWidth()
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
          )
          .testTag("share_apk_sheet_card"),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
      ) {
        // Header row
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Share Arena Instagram",
              color = Color.White,
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
            Text(
              text =
                if (showAppTargets) {
                  "Choose an app to share now"
                } else {
                  "Send full APK file or copy invite link"
                },
              color = Color(0xFF9AA1B5),
              style = MaterialTheme.typography.labelSmall,
            )
          }
          IconButton(
            onClick = onDismiss,
            modifier = Modifier.testTag("close_share_sheet_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = "Close share menu",
              tint = Color(0xFFD0D4E4),
            )
          }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Mode toggle: APK File vs Link
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .background(LinkBoxBg)
              .padding(3.dp),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          ModeTogglePill(
            label = "Full APK File",
            icon = Icons.Rounded.Android,
            selected = shareAsApk,
            onClick = { shareAsApk = true },
            modifier = Modifier.weight(1f).testTag("share_mode_apk_button"),
          )
          ModeTogglePill(
            label = "App Link",
            icon = Icons.Rounded.Link,
            selected = !shareAsApk,
            onClick = { shareAsApk = false },
            modifier = Modifier.weight(1f).testTag("share_mode_link_button"),
          )
        }

        // Copyable link box
        Spacer(modifier = Modifier.height(12.dp))
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .background(LinkBoxBg)
              .border(1.dp, SheetBorder, RoundedCornerShape(12.dp))
              .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = inviteUrl,
            color = Color(0xFFDDE1EE),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Surface(
            color = Color.White,
            shape = RoundedCornerShape(50),
            modifier =
              Modifier.clip(RoundedCornerShape(50))
                .clickable(onClick = onCopyLink)
                .testTag("share_copy_link_button"),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = null,
                tint = Color(0xFF0F1115),
                modifier = Modifier.size(14.dp),
              )
              Spacer(modifier = Modifier.width(5.dp))
              Text(
                text = "Copy",
                color = Color(0xFF0F1115),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }

        // App targets row is hidden until the user taps "Send Full APK File" (or "Share App Link")
        androidx.compose.animation.AnimatedVisibility(visible = showAppTargets) {
          Column(modifier = Modifier.fillMaxWidth()) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
              text = "Share",
              color = Color.White,
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(14.dp),
              verticalAlignment = Alignment.Top,
            ) {
              ShareTarget.entries.forEach { target ->
                ShareAppCircleButton(
                  target = target,
                  onClick = { onSelectTarget(target, shareAsApk) },
                )
              }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
              text =
                if (shareAsApk) {
                  "WhatsApp, Telegram, Email & More attach ArenaInstagram.apk directly."
                } else {
                  "Shares your app invite link to any platform above."
                },
              color = Color(0xFF9AA1B5),
              style = MaterialTheme.typography.labelSmall,
            )
          }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Step 1: Reveals the Share app row; Step 2: Opens Android system chooser directly
        Button(
          onClick = {
            if (!showAppTargets) {
              showAppTargets = true
            } else {
              onSendFullApk()
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = Color.White),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().height(46.dp).testTag("send_full_apk_button"),
        ) {
          Icon(
            imageVector = if (shareAsApk) Icons.Rounded.Android else Icons.Rounded.Link,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text =
              when {
                !showAppTargets && shareAsApk -> "Send Full APK File"
                !showAppTargets -> "Share App Link"
                else -> "Send to All Apps"
              },
            fontWeight = FontWeight.Bold,
            fontSize = 13.5.sp,
          )
        }

        Spacer(modifier = Modifier.height(8.dp))
      }
    }
  }
}

@Composable
private fun ModeTogglePill(
  label: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = if (selected) Color(0xFF2B2E3D) else Color.Transparent,
    shape = RoundedCornerShape(8.dp),
    border = if (selected) BorderStroke(1.dp, AccentRed.copy(alpha = 0.8f)) else null,
    modifier = modifier.height(34.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
      modifier = Modifier.padding(horizontal = 8.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (selected) Color.White else Color(0xFF8C93A8),
        modifier = Modifier.size(15.dp),
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = label,
        color = if (selected) Color.White else Color(0xFF8C93A8),
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun ShareAppCircleButton(
  target: ShareTarget,
  onClick: () -> Unit,
) {
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier =
      Modifier.width(60.dp)
        .clip(RoundedCornerShape(10.dp))
        .clickable(onClick = onClick)
        .padding(vertical = 4.dp)
        .testTag("share_target_${target.name.lowercase()}"),
  ) {
    when (target) {
      ShareTarget.WHATSAPP ->
        BrandCircle(Color(0xFF25D366)) {
          Canvas(modifier = Modifier.size(26.dp)) {
            val w = size.width
            val h = size.height
            drawCircle(
              color = Color.White,
              radius = w * 0.40f,
              center = Offset(w * 0.5f, h * 0.48f),
              style = Stroke(width = w * 0.085f),
            )
            val tail =
              Path().apply {
                moveTo(w * 0.25f, h * 0.72f)
                lineTo(w * 0.14f, h * 0.90f)
                lineTo(w * 0.36f, h * 0.80f)
                close()
              }
            drawPath(tail, color = Color.White)
            drawCircle(
              color = Color.White,
              radius = w * 0.10f,
              center = Offset(w * 0.42f, h * 0.44f),
            )
            drawCircle(
              color = Color.White,
              radius = w * 0.08f,
              center = Offset(w * 0.58f, h * 0.56f),
            )
          }
        }

      ShareTarget.TELEGRAM ->
        BrandCircle(Color(0xFF229ED9)) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.Send,
            contentDescription = target.label,
            tint = Color.White,
            modifier = Modifier.size(24.dp),
          )
        }

      ShareTarget.FACEBOOK ->
        BrandCircle(Color(0xFF1877F2)) {
          Text(
            text = "f",
            color = Color.White,
            fontSize = 30.sp,
            fontWeight = FontWeight.ExtraBold,
            lineHeight = 30.sp,
          )
        }

      ShareTarget.INSTAGRAM ->
        Box(
          modifier =
            Modifier.size(52.dp)
              .clip(CircleShape)
              .background(
                Brush.linearGradient(
                  colors = listOf(Color(0xFFF58529), Color(0xFFDD2A7B), Color(0xFF8134AF))
                )
              ),
          contentAlignment = Alignment.Center,
        ) {
          Canvas(modifier = Modifier.size(24.dp)) {
            val stroke = size.width * 0.10f
            drawRoundRect(
              color = Color.White,
              topLeft = Offset(stroke, stroke),
              size = Size(size.width - stroke * 2f, size.height - stroke * 2f),
              cornerRadius = CornerRadius(size.width * 0.25f, size.width * 0.25f),
              style = Stroke(width = stroke),
            )
            drawCircle(
              color = Color.White,
              radius = size.width * 0.20f,
              style = Stroke(width = stroke),
            )
            drawCircle(
              color = Color.White,
              radius = size.width * 0.065f,
              center = Offset(size.width * 0.72f, size.height * 0.28f),
            )
          }
        }

      ShareTarget.MESSAGES ->
        BrandCircle(Color(0xFF3B82F6)) {
          Icon(
            imageVector = Icons.Rounded.Sms,
            contentDescription = target.label,
            tint = Color.White,
            modifier = Modifier.size(24.dp),
          )
        }

      ShareTarget.X ->
        Box(
          modifier =
            Modifier.size(52.dp)
              .clip(CircleShape)
              .background(Color(0xFF0A0B0F))
              .border(1.dp, Color(0xFF3F4354), CircleShape),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = "𝕏",
            color = Color.White,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
          )
        }

      ShareTarget.EMAIL ->
        BrandCircle(Color(0xFF6B7280)) {
          Icon(
            imageVector = Icons.Rounded.Email,
            contentDescription = target.label,
            tint = Color.White,
            modifier = Modifier.size(24.dp),
          )
        }

      ShareTarget.REDDIT ->
        BrandCircle(Color(0xFFFF4500)) {
          Icon(
            imageVector = Icons.Rounded.Forum,
            contentDescription = target.label,
            tint = Color.White,
            modifier = Modifier.size(24.dp),
          )
        }

      ShareTarget.MORE ->
        Box(
          modifier =
            Modifier.size(52.dp)
              .clip(CircleShape)
              .background(Color(0xFF2B2E3D))
              .border(1.dp, Color(0xFF4A4F66), CircleShape),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.MoreHoriz,
            contentDescription = target.label,
            tint = Color.White,
            modifier = Modifier.size(26.dp),
          )
        }
    }

    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = target.label,
      color = Color(0xFFE5E7EF),
      fontSize = 11.sp,
      fontWeight = FontWeight.Medium,
      textAlign = TextAlign.Center,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun BrandCircle(
  background: Color,
  content: @Composable () -> Unit,
) {
  Box(
    modifier = Modifier.size(52.dp).clip(CircleShape).background(background),
    contentAlignment = Alignment.Center,
  ) {
    content()
  }
}
