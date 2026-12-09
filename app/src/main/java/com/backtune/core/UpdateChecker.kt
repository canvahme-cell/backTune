package com.backtune.core

import com.backtune.BuildConfig
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class AvailableUpdate(
    val version: String,
    val pageUrl: String,
    val notes: String,
)

/**
 * Checks the project's GitHub Releases for a newer version. Distribution is
 * outside Google Play, and NewPipe-based extraction breaks whenever YouTube
 * changes, so getting fixes to people quickly matters.
 */
@Singleton
class UpdateChecker @Inject constructor(
    private val dispatchers: DispatcherProvider,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    val isConfigured: Boolean get() = BuildConfig.UPDATE_REPO.isNotBlank()

    /** Newer release, or null if up to date, not configured, or offline. */
    suspend fun check(): AvailableUpdate? {
        if (!isConfigured) return null
        return withContext(dispatchers.io) {
            runCatching {
                val request = Request.Builder()
                    .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "BackTune-update-check")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@runCatching null
                    val json = JSONObject(response.body?.string().orEmpty())
                    val tag = json.optString("tag_name")
                    if (!isNewer(tag, BuildConfig.VERSION_NAME)) return@runCatching null
                    AvailableUpdate(
                        version = tag.removePrefix("v"),
                        pageUrl = json.optString("html_url"),
                        notes = json.optString("body").take(1_500),
                    )
                }
            }.getOrNull()
        }
    }

    companion object {
        /** Compares dotted versions like "v1.2.10" > "1.2.9". Non-numeric parts count as 0. */
        fun isNewer(candidate: String, current: String): Boolean {
            fun parts(v: String) = v.trim().removePrefix("v").removePrefix("V")
                .substringBefore('-')
                .split('.')
                .map { it.toIntOrNull() ?: 0 }
            val a = parts(candidate)
            val b = parts(current)
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }
    }
}
