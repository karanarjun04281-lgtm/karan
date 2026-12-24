package com.example.webview

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CoralAccent
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.VioletPrism

@Composable
fun TopLoadProgressBar(
  progress: Int,
  modifier: Modifier = Modifier,
) {
  val visible = progress in 1..99
  val animatedProgress by
    animateFloatAsState(
      targetValue = progress / 100f,
      animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
      label = "web_progress",
    )

  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(),
    exit = fadeOut(),
    modifier = modifier,
  ) {
    LinearProgressIndicator(
      progress = { animatedProgress },
      modifier = Modifier.fillMaxWidth().height(2.5.dp).testTag("webview_progress_bar"),
      color = CoralAccent,
      trackColor = Color.Transparent,
    )
  }
}

@Composable
fun InitialSplashOverlay(
  visible: Boolean,
  progress: Int,
  modifier: Modifier = Modifier,
) {
  val brandCd = stringResource(R.string.cd_brand_logo)
  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(),
    exit = fadeOut(),
    modifier = modifier,
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(
            Brush.radialGradient(
              colors = listOf(Color(0xFF1F1629), ObsidianBg),
              radius = 900f,
            )
          )
          .testTag("initial_splash_overlay"),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(32.dp),
      ) {
        Canvas(
          modifier =
            Modifier.size(84.dp).semantics { contentDescription = brandCd }
        ) {
          val strokeWidth = size.minDimension * 0.085f
          val inset = strokeWidth / 2f
          val rectSize = Size(size.width - strokeWidth, size.height - strokeWidth)
          val gradient =
            Brush.linearGradient(
              colors = listOf(VioletPrism, CoralAccent, AmberGlow),
              start = Offset.Zero,
              end = Offset(size.width, size.height),
            )

          drawRoundRect(
            brush = gradient,
            topLeft = Offset(inset, inset),
            size = rectSize,
            cornerRadius = CornerRadius(size.minDimension * 0.28f, size.minDimension * 0.28f),
          )

          val innerPad = size.minDimension * 0.20f
          drawRoundRect(
            color = Color.White,
            topLeft = Offset(innerPad, innerPad),
            size = Size(size.width - innerPad * 2f, size.height - innerPad * 2f),
            cornerRadius = CornerRadius(size.minDimension * 0.17f, size.minDimension * 0.17f),
            style = Stroke(width = strokeWidth * 0.9f),
          )

          // Top-right camera flash dot
          drawCircle(
            color = Color.White,
            radius = size.minDimension * 0.055f,
            center = Offset(size.width * 0.67f, size.height * 0.33f),
          )

          // Small bright red 5-pointed star in the center
          val outerR = size.minDimension * 0.15f
          val innerR = outerR * 0.45f
          val starPath = Path()
          for (i in 0 until 10) {
            val angle = Math.toRadians((-90 + i * 36).toDouble())
            val radius = if (i % 2 == 0) outerR else innerR
            val x = center.x + (radius * kotlin.math.cos(angle)).toFloat()
            val y = center.y + (radius * kotlin.math.sin(angle)).toFloat()
            if (i == 0) starPath.moveTo(x, y) else starPath.lineTo(x, y)
          }
          starPath.close()
          drawPath(path = starPath, color = Color(0xFFFF1744))
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
          text = stringResource(R.string.app_name),
          style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
          color = Color.White,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
          text = stringResource(R.string.loading_message),
          style = MaterialTheme.typography.bodyMedium,
          color = Color(0xFFA0A3B1),
        )

        Spacer(modifier = Modifier.height(24.dp))

        LinearProgressIndicator(
          progress = { (progress.coerceAtLeast(12)) / 100f },
          modifier =
            Modifier.widthIn(max = 200.dp)
              .fillMaxWidth()
              .height(4.dp)
              .clip(RoundedCornerShape(50)),
          color = CoralAccent,
          trackColor = Color(0xFF262632),
          strokeCap = StrokeCap.Round,
        )
      }
    }
  }
}

@Composable
fun ConnectionErrorOverlay(
  visible: Boolean,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(),
    exit = fadeOut(),
    modifier = modifier,
  ) {
    Surface(
      modifier = Modifier.fillMaxSize().testTag("offline_error_overlay"),
      color = MaterialTheme.colorScheme.background,
    ) {
      Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(24.dp)) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.widthIn(max = 420.dp),
        ) {
          Box(
            modifier =
              Modifier.size(72.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.WifiOff,
              contentDescription = stringResource(R.string.cd_offline_icon),
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(36.dp),
            )
          }

          Spacer(modifier = Modifier.height(20.dp))

          Text(
            text = stringResource(R.string.offline_title),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
          )

          Spacer(modifier = Modifier.height(8.dp))

          Text(
            text = stringResource(R.string.offline_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )

          Spacer(modifier = Modifier.height(24.dp))

          Button(
            onClick = onRetry,
            modifier =
              Modifier.height(48.dp).testTag("retry_button"),
            shape = RoundedCornerShape(14.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
              ),
          ) {
            Icon(
              imageVector = Icons.Rounded.Refresh,
              contentDescription = stringResource(R.string.cd_retry_icon),
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(
              text = stringResource(R.string.retry_button),
              style = MaterialTheme.typography.labelLarge,
            )
          }
        }
      }
    }
  }
}

private val BatchGreen = Color(0xFF22C55E)
private val BatchGreenBright = Color(0xFF4ADE80)
private val BatchAmber = Color(0xFFF59E0B)

@Composable
fun BatchDownloadOverlay(
  visible: Boolean,
  platformLabel: String,
  capturedCount: Int,
  targetCount: Int,
  statusMessage: String,
  isLoginWall: Boolean,
  isCompleted: Boolean,
  onCancelOrDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (visible) {
    // Consume system back press so nothing underneath reacts while batch save runs
    BackHandler {
      if (isLoginWall || isCompleted) {
        onCancelOrDismiss()
      }
    }
  }

  val safeTarget = targetCount.coerceAtLeast(1)
  val rawRatio =
    when {
      isCompleted -> 1f
      else -> (capturedCount.toFloat() / safeTarget.toFloat()).coerceIn(0f, 1f)
    }
  val animatedRatio by
    animateFloatAsState(
      targetValue = rawRatio,
      animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
      label = "batch_progress_ratio",
    )
  val percent = (animatedRatio * 100f).toInt().coerceIn(0, 100)

  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(),
    exit = fadeOut(),
    modifier = modifier,
  ) {
    // Full-screen touch-blocking backdrop so nothing underneath can be tapped
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(Color(0xDD08090E))
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
          )
          .padding(horizontal = 24.dp)
          .testTag("batch_download_blocking_overlay"),
      contentAlignment = Alignment.Center,
    ) {
      Surface(
        color = Color(0xFF151822),
        shape = RoundedCornerShape(22.dp),
        border =
          BorderStroke(
            width = 1.5.dp,
            color =
              when {
                isCompleted -> BatchGreen.copy(alpha = 0.85f)
                isLoginWall -> BatchAmber.copy(alpha = 0.85f)
                else -> Color(0xFF2D3348)
              },
          ),
        modifier = Modifier.fillMaxWidth().widthIn(max = 380.dp),
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 24.dp),
        ) {
          when {
            isCompleted -> {
              Box(
                modifier =
                  Modifier.size(56.dp)
                    .clip(CircleShape)
                    .background(BatchGreen.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Rounded.CheckCircle,
                  contentDescription = "Download complete",
                  tint = BatchGreenBright,
                  modifier = Modifier.size(34.dp),
                )
              }
            }
            isLoginWall -> {
              Box(
                modifier =
                  Modifier.size(56.dp)
                    .clip(CircleShape)
                    .background(BatchAmber.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Rounded.Lock,
                  contentDescription = "Login required",
                  tint = BatchAmber,
                  modifier = Modifier.size(30.dp),
                )
              }
            }
            else -> {
              Text(
                text = "$percent%",
                color = BatchGreenBright,
                fontSize = 36.sp,
                fontWeight = FontWeight.ExtraBold,
              )
            }
          }

          Spacer(modifier = Modifier.height(10.dp))

          Text(
            text =
              when {
                isCompleted -> "100% Complete!"
                isLoginWall -> "Login to $platformLabel First"
                else -> "Downloading $platformLabel Reels"
              },
            color = Color.White,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
          )

          Spacer(modifier = Modifier.height(6.dp))

          Text(
            text =
              when {
                isCompleted -> "$capturedCount / $safeTarget reels saved to Downloads → All"
                isLoginWall ->
                  "$platformLabel requires signing in before reels can load. Tap Open Login below, sign in, then tap Get again."
                else -> statusMessage.ifBlank { "Please wait… collecting $safeTarget reels" }
              },
            color = Color(0xFFA8B0C5),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
          )

          if (!isLoginWall) {
            Spacer(modifier = Modifier.height(18.dp))

            // Prominent neon-green horizontal loading bar matching user's sketch
            Box(
              modifier =
                Modifier.fillMaxWidth()
                  .height(16.dp)
                  .clip(RoundedCornerShape(50))
                  .background(Color(0xFF232838))
                  .testTag("batch_progress_bar_track"),
            ) {
              Box(
                modifier =
                  Modifier.fillMaxWidth(fraction = if (isCompleted) 1f else animatedRatio.coerceAtLeast(0.05f))
                    .height(16.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                      Brush.horizontalGradient(
                        colors = listOf(BatchGreen, BatchGreenBright)
                      )
                    )
              )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Loading…",
                color = BatchGreenBright,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = "$capturedCount / $safeTarget reels",
                color = Color.White,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
              )
            }
          }

          Spacer(modifier = Modifier.height(18.dp))

          if (isLoginWall) {
            Button(
              onClick = onCancelOrDismiss,
              colors = ButtonDefaults.buttonColors(containerColor = BatchAmber, contentColor = Color(0xFF14110A)),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth().height(46.dp).testTag("batch_open_login_button"),
            ) {
              Text(
                text = "Open Login",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
              )
            }
          } else if (!isCompleted) {
            OutlinedButton(
              onClick = onCancelOrDismiss,
              border = BorderStroke(1.dp, Color(0xFF3A4158)),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth().height(44.dp).testTag("batch_cancel_button"),
            ) {
              Text(
                text = "Cancel",
                color = Color(0xFFD2D7E6),
                fontWeight = FontWeight.SemiBold,
              )
            }
          }
        }
      }
    }
  }
}
