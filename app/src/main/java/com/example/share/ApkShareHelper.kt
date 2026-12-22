package com.example.share

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

enum class ShareTarget(val label: String) {
  WHATSAPP("WhatsApp"),
  TELEGRAM("Telegram"),
  FACEBOOK("Facebook"),
  INSTAGRAM("Instagram"),
  MESSAGES("Messages"),
  X("X"),
  EMAIL("Email"),
  REDDIT("Reddit"),
  MORE("More"),
}

object ApkShareHelper {
  private const val SHARE_DIR_NAME = "shared_apk"
  private const val APK_FILE_NAME = "ArenaInstagram.apk"
  private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
  private val copyMutex = Mutex()

  private suspend fun prepareCachedApk(context: Context): File? =
    withContext(Dispatchers.IO) {
      copyMutex.withLock {
        runCatching {
            val sourceApk = File(context.applicationInfo.sourceDir)
            if (!sourceApk.exists() || !sourceApk.canRead()) return@withLock null

            val shareDir = File(context.cacheDir, SHARE_DIR_NAME)
            if (!shareDir.exists()) shareDir.mkdirs()

            val targetApk = File(shareDir, APK_FILE_NAME)
            if (!targetApk.exists() || targetApk.length() != sourceApk.length()) {
              sourceApk.inputStream().use { input ->
                targetApk.outputStream().use { output ->
                  input.copyTo(output, bufferSize = 64 * 1024)
                }
              }
            }
            targetApk
          }
          .getOrNull()
      }
    }

  private fun buildApkIntent(context: Context, apkFile: File, inviteText: String): Intent {
    val uri =
      FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        apkFile,
      )
    return Intent(Intent.ACTION_SEND).apply {
      type = APK_MIME_TYPE
      putExtra(Intent.EXTRA_STREAM, uri)
      putExtra(Intent.EXTRA_SUBJECT, "Arena Instagram APK")
      putExtra(Intent.EXTRA_TITLE, APK_FILE_NAME)
      putExtra(Intent.EXTRA_TEXT, inviteText)
      clipData = ClipData.newRawUri(APK_FILE_NAME, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  }

  private fun buildTextIntent(inviteText: String): Intent =
    Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_SUBJECT, "Arena Instagram")
      putExtra(Intent.EXTRA_TEXT, inviteText)
    }

  private fun tryStartPackageIntent(context: Context, intent: Intent, packages: List<String>): Boolean {
    for (pkg in packages) {
      val targeted = Intent(intent).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      if (runCatching { context.startActivity(targeted) }.isSuccess) {
        return true
      }
    }
    return false
  }

  private fun openChooser(context: Context, intent: Intent, title: String) {
    val chooser =
      Intent.createChooser(intent, title).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    runCatching { context.startActivity(chooser) }
      .onFailure {
        Toast.makeText(context, "No app available to share", Toast.LENGTH_SHORT).show()
      }
  }

  fun copyInviteLink(context: Context, inviteUrl: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Arena Instagram Link", inviteUrl))
    Toast.makeText(context, "Link copied!", Toast.LENGTH_SHORT).show()
  }

  suspend fun shareCurrentApk(context: Context, inviteUrl: String = "") {
    val inviteText = buildInviteMessage(inviteUrl)
    val apk = prepareCachedApk(context)
    if (apk == null || !apk.exists()) {
      Toast.makeText(context, "Could not prepare APK file, sharing link instead", Toast.LENGTH_SHORT)
        .show()
      openChooser(context, buildTextIntent(inviteText), "Share Arena Instagram")
      return
    }
    openChooser(context, buildApkIntent(context, apk, inviteText), "Share Arena Instagram APK")
  }

  suspend fun shareToTarget(
    context: Context,
    target: ShareTarget,
    shareAsApk: Boolean,
    inviteUrl: String,
  ) {
    val inviteText = buildInviteMessage(inviteUrl)
    val encodedText = Uri.encode(inviteText)
    val encodedUrl = Uri.encode(inviteUrl)

    // Platforms that reliably accept direct APK attachments (or chooser fallback)
    val apkFriendly =
      target == ShareTarget.WHATSAPP ||
        target == ShareTarget.TELEGRAM ||
        target == ShareTarget.EMAIL ||
        target == ShareTarget.MORE

    val apkFile = if (shareAsApk && apkFriendly) prepareCachedApk(context) else null

    when (target) {
      ShareTarget.WHATSAPP -> {
        val baseIntent =
          if (apkFile != null) buildApkIntent(context, apkFile, inviteText)
          else buildTextIntent(inviteText)
        val ok =
          tryStartPackageIntent(context, baseIntent, listOf("com.whatsapp", "com.whatsapp.w4b"))
        if (!ok) {
          if (apkFile != null) {
            openChooser(context, buildApkIntent(context, apkFile, inviteText), "Share APK via WhatsApp")
          } else {
            openWebFallback(context, "https://api.whatsapp.com/send?text=$encodedText", inviteText)
          }
        }
      }

      ShareTarget.TELEGRAM -> {
        val baseIntent =
          if (apkFile != null) buildApkIntent(context, apkFile, inviteText)
          else buildTextIntent(inviteText)
        val ok =
          tryStartPackageIntent(
            context,
            baseIntent,
            listOf("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram"),
          )
        if (!ok) {
          if (apkFile != null) {
            openChooser(context, buildApkIntent(context, apkFile, inviteText), "Share APK via Telegram")
          } else {
            openWebFallback(
              context,
              "https://t.me/share/url?url=$encodedUrl&text=$encodedText",
              inviteText,
            )
          }
        }
      }

      ShareTarget.FACEBOOK -> {
        val textIntent = buildTextIntent(inviteText)
        val ok = tryStartPackageIntent(context, textIntent, listOf("com.facebook.katana", "com.facebook.lite"))
        if (!ok) {
          openWebFallback(context, "https://www.facebook.com/sharer/sharer.php?u=$encodedUrl", inviteText)
        }
      }

      ShareTarget.INSTAGRAM -> {
        val textIntent = buildTextIntent(inviteText)
        val ok = tryStartPackageIntent(context, textIntent, listOf("com.instagram.android"))
        if (!ok) {
          openChooser(context, textIntent, "Share on Instagram")
        }
      }

      ShareTarget.MESSAGES -> {
        val smsIntent =
          Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:")
            putExtra("sms_body", inviteText)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        if (runCatching { context.startActivity(smsIntent) }.isFailure) {
          openChooser(context, buildTextIntent(inviteText), "Share via Messages")
        }
      }

      ShareTarget.X -> {
        val textIntent = buildTextIntent(inviteText)
        val ok = tryStartPackageIntent(context, textIntent, listOf("com.twitter.android"))
        if (!ok) {
          openWebFallback(context, "https://x.com/intent/post?text=$encodedText", inviteText)
        }
      }

      ShareTarget.EMAIL -> {
        if (apkFile != null) {
          val mailApkIntent =
            buildApkIntent(context, apkFile, inviteText).apply {
              putExtra(Intent.EXTRA_SUBJECT, "Arena Instagram APK")
            }
          openChooser(context, mailApkIntent, "Send APK via Email")
        } else {
          val mailIntent =
            Intent(Intent.ACTION_SENDTO).apply {
              data = Uri.parse("mailto:")
              putExtra(Intent.EXTRA_SUBJECT, "Check out Arena Instagram")
              putExtra(Intent.EXTRA_TEXT, inviteText)
              addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
          if (runCatching { context.startActivity(mailIntent) }.isFailure) {
            openChooser(context, buildTextIntent(inviteText), "Share via Email")
          }
        }
      }

      ShareTarget.REDDIT -> {
        val textIntent = buildTextIntent(inviteText)
        val ok = tryStartPackageIntent(context, textIntent, listOf("com.reddit.frontpage"))
        if (!ok) {
          openWebFallback(
            context,
            "https://www.reddit.com/submit?url=$encodedUrl&title=${Uri.encode("Arena Instagram")}",
            inviteText,
          )
        }
      }

      ShareTarget.MORE -> {
        if (shareAsApk) {
          shareCurrentApk(context, inviteUrl)
        } else {
          openChooser(context, buildTextIntent(inviteText), "Share Arena Instagram")
        }
      }
    }
  }

  private fun openWebFallback(context: Context, webUrl: String, inviteText: String) {
    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { context.startActivity(webIntent) }.isFailure) {
      openChooser(context, buildTextIntent(inviteText), "Share Arena Instagram")
    }
  }

  private fun buildInviteMessage(inviteUrl: String): String {
    return if (inviteUrl.isNotBlank()) {
      "Download Arena Instagram – watch Reels, play games & save videos!\n$inviteUrl"
    } else {
      "Download Arena Instagram – watch Reels, play games & save videos!"
    }
  }
}
