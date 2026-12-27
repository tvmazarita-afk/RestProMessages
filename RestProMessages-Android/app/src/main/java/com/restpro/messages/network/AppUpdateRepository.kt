package com.restpro.messages.network

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class AppReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val notes: String,
    val releaseUrl: String,
    val apkUrl: String?,
    val apkSha256: String?
)

class AppUpdateRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(90, TimeUnit.SECONDS)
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
            var digest: String? = null
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apk = asset.optString("browser_download_url").takeIf { it.startsWith("https://") }
                        digest = asset.optString("digest").takeIf { it.startsWith("sha256:") }
                            ?.removePrefix("sha256:")
                        break
                    }
                }
            }
            AppReleaseInfo(
                tagName = json.optString("tag_name"),
                releaseName = json.optString("name").ifBlank { json.optString("tag_name") },
                notes = json.optString("body"),
                releaseUrl = json.optString("html_url"),
                apkUrl = apk,
                apkSha256 = digest
            )
        }
    }

    suspend fun downloadApk(context: Context, release: AppReleaseInfo): File = withContext(Dispatchers.IO) {
        val url = release.apkUrl ?: throw IllegalStateException("ملف APK غير متاح لهذا الإصدار.")
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "RestPro-Messages-Android")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("فشل تنزيل التحديث: " + response.code)
            val body = response.body ?: throw IllegalStateException("ملف التحديث فارغ.")
            val target = File(context.cacheDir, "updates/restpro-messages-${release.tagName}.apk")
            target.parentFile?.mkdirs()
            val temporary = File(target.parentFile, target.name + ".download")
            body.byteStream().use { input -> temporary.outputStream().use { output -> input.copyTo(output) } }
            if (!temporary.exists() || temporary.length() == 0L) {
                temporary.delete()
                throw IllegalStateException("ملف التحديث الذي تم تنزيله فارغ.")
            }
            if (release.apkSha256 != null) {
                val actual = MessageDigest.getInstance("SHA-256").digest(temporary.readBytes())
                    .joinToString("") { "%02x".format(it) }
                if (!actual.equals(release.apkSha256, ignoreCase = true)) {
                    temporary.delete()
                    throw SecurityException("فشل التحقق من سلامة ملف التحديث؛ لم يتم تثبيته.")
                }
            }
            if (target.exists()) target.delete()
            if (!temporary.renameTo(target)) {
                temporary.delete()
                throw IllegalStateException("تعذر تجهيز ملف التحديث للتثبيت.")
            }
            target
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
