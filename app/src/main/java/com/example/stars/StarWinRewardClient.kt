package com.example.stars

import android.content.Context
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class RewardTickOutcome(
  val totalStars: Int,
  val totalReelsScrolled: Int,
  val syncedToServer: Boolean,
)

class StarWinRewardClient(context: Context) {

  private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private val httpClient =
    OkHttpClient.Builder()
      .connectTimeout(8, TimeUnit.SECONDS)
      .readTimeout(8, TimeUnit.SECONDS)
      .writeTimeout(8, TimeUnit.SECONDS)
      .followRedirects(false)
      .build()

  fun getSavedStars(): Int = prefs.getInt(KEY_STARS_COUNT, 0)

  fun getSavedReelsScrolled(): Int = prefs.getInt(KEY_REELS_SCROLLED, 0)

  private fun getOrCreateGuestUserId(): String {
    val existing = prefs.getString(KEY_GUEST_USER_ID, null)?.trim().orEmpty()
    if (existing.isNotEmpty()) return existing
    val generated = "guest_${UUID.randomUUID().toString().replace("-", "").take(12)}"
    prefs.edit().putString(KEY_GUEST_USER_ID, generated).apply()
    return generated
  }

  private val counterLock = Any()

  private fun saveStats(stars: Int, reelsScrolled: Int) {
    prefs
      .edit()
      .putInt(KEY_STARS_COUNT, stars.coerceAtLeast(0))
      .putInt(KEY_REELS_SCROLLED, reelsScrolled.coerceAtLeast(0))
      .apply()
  }

  private fun incrementLocalAtomically(earned: Int): Pair<Int, Int> {
    synchronized(counterLock) {
      val nextStars = getSavedStars() + earned
      val nextReels = getSavedReelsScrolled() + 1
      saveStats(nextStars, nextReels)
      return nextStars to nextReels
    }
  }

  suspend fun recordReelWatch(watchSeconds: Int, reelId: String): RewardTickOutcome =
    withContext(Dispatchers.IO) {
      val earned = (watchSeconds / 5).coerceAtLeast(1)
      val apiKey = StarWinConfig.getConfiguredApiKey()
      val (nextLocalTotal, nextReelsCount) = incrementLocalAtomically(earned)

      if (apiKey.isEmpty()) {
        return@withContext RewardTickOutcome(
          totalStars = nextLocalTotal,
          totalReelsScrolled = nextReelsCount,
          syncedToServer = false,
        )
      }

      val eventId = "ev_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
      val payload =
        JSONObject().apply {
          put("apiKey", apiKey)
          put("userId", getOrCreateGuestUserId())
          put("watchSeconds", watchSeconds)
          put("reelId", reelId)
          put("eventId", eventId)
        }

      val request =
        Request.Builder()
          .url(StarWinConfig.REWARD_API_URL)
          .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
          .addHeader("Content-Type", "application/json")
          .build()

      runCatching {
          httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (response.isSuccessful) {
              val serverStars = extractStarsFromJson(rawBody)
              val resolved =
                synchronized(counterLock) {
                  val currentLocal = getSavedStars()
                  val merged =
                    if (serverStars != null) maxOf(serverStars, currentLocal) else currentLocal
                  saveStats(merged, getSavedReelsScrolled())
                  merged
                }
              RewardTickOutcome(
                totalStars = resolved,
                totalReelsScrolled = nextReelsCount,
                syncedToServer = true,
              )
            } else {
              RewardTickOutcome(
                totalStars = getSavedStars(),
                totalReelsScrolled = nextReelsCount,
                syncedToServer = false,
              )
            }
          }
        }
        .getOrElse {
          RewardTickOutcome(
            totalStars = getSavedStars(),
            totalReelsScrolled = nextReelsCount,
            syncedToServer = false,
          )
        }
    }

  private fun extractStarsFromJson(raw: String): Int? {
    if (raw.isBlank()) return null
    return runCatching {
        val obj = JSONObject(raw)
        val candidates = listOf("totalStars", "redStars", "stars", "balance", "starCount")
        for (key in candidates) {
          if (obj.has(key) && !obj.isNull(key)) {
            return@runCatching obj.optInt(key, -1).takeIf { it >= 0 }
          }
        }
        val nested = obj.optJSONObject("data") ?: obj.optJSONObject("user")
        if (nested != null) {
          for (key in candidates) {
            if (nested.has(key) && !nested.isNull(key)) {
              return@runCatching nested.optInt(key, -1).takeIf { it >= 0 }
            }
          }
        }
        null
      }
      .getOrNull()
  }

  companion object {
    private const val PREFS_NAME = "gramview_starwin_prefs"
    private const val KEY_STARS_COUNT = "stars_count"
    private const val KEY_REELS_SCROLLED = "reels_scrolled_count"
    private const val KEY_GUEST_USER_ID = "guest_user_id"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
  }
}
