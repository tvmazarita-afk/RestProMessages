package com.restpro.messages.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AppReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val notes: String,
    val releaseUrl: String,
    val apkUrl: String?
)

class AppUpdateRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    suspend fun checkLatest(): AppReleaseInfo? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/tvmazarita-afk/RestProMessages/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "RestPro-Messages-Android")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return@withContext null
            if (!response.isSuccessful) {
                throw IllegalStateException("تعذر فحص التحديثات: " + response.code)
            }
            val json = JSONObject(response.body?.string().orEmpty())
            val assets = json.optJSONArray("assets")
            var apk: String? = null
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apk = asset.optString("browser_download_url").takeIf { it.startsWith("https://") }
                        break
                    }
                }
            }
            AppReleaseInfo(
                tagName = json.optString("tag_name"),
                releaseName = json.optString("name").ifBlank { json.optString("tag_name") },
                notes = json.optString("body"),
                releaseUrl = json.optString("html_url"),
                apkUrl = apk
            )
        }
    }

    companion object {
        fun isNewer(latest: String, current: String): Boolean {
            fun parts(value: String) = value.removePrefix("v").removePrefix("V")
                .substringBefore("-").split(".").map { it.toIntOrNull() ?: 0 }
            val a = parts(latest)
            val b = parts(current)
            for (i in 0 until maxOf(a.size, b.size)) {
                val av = a.getOrElse(i) { 0 }
                val bv = b.getOrElse(i) { 0 }
                if (av != bv) return av > bv
            }
            return false
        }
    }
}
