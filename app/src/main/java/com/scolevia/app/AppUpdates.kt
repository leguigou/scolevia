package com.scolevia.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal data class AvailableUpdate(
    val versionCode: Long,
    val versionName: String,
    val apkUrl: HttpUrl,
    val sha256: String,
)

internal enum class UpdateSource(val nameForDisplay: String, val url: HttpUrl) {
    Depot("Dépôt Scolévia", "https://scolevia.deloffre.fr/apk/latest.json".toHttpUrl()),
    GitHub("GitHub", "https://github.com/leguigou/scolevia/releases/latest/download/version.json".toHttpUrl()),
}

internal data class UpdateCheck(val source: UpdateSource, val available: AvailableUpdate?)
internal class UpdateFileRejected : IOException()

internal class AppUpdates(private val context: Context) {
    companion object {
        private const val APK_MIME = "application/vnd.android.package-archive"
        private const val MAX_APK_BYTES = 200L * 1024 * 1024
        private const val MAX_MANIFEST_BYTES = 64L * 1024
        private val Sha256 = Regex("[0-9a-f]{64}")
        private val CachedApk = Regex("scolevia-(\\d+)\\.apk(\\.part)?")
        private val http = OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followSslRedirects(false)
            .addNetworkInterceptor { chain ->
                val url = chain.request().url
                if (!isUpdateUrl(url) && !(url.isHttps && url.host == "release-assets.githubusercontent.com" && url.port == 443)) {
                    throw IOException("Untrusted update endpoint")
                }
                chain.proceed(chain.request())
            }
            .build()

        private fun isUpdateUrl(url: HttpUrl): Boolean {
            if (!url.isHttps || url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty()) return false
            return when (url.host) {
                UpdateSource.Depot.url.host -> url.encodedPath.startsWith("/apk/")
                UpdateSource.GitHub.url.host -> url.encodedPath.startsWith("/leguigou/scolevia/releases/")
                else -> false
            }
        }

        internal fun manifest(source: UpdateSource, text: String): AvailableUpdate {
            val json = JSONObject(text)
            val code = when (val value = json.get("versionCode")) {
                is Int -> value.toLong()
                is Long -> value
                else -> throw IllegalArgumentException("Invalid Android version code")
            }
            val name = json.getString("versionName").trim()
            val url = source.url.resolve(json.getString("apkUrl"))
            val hash = json.getString("sha256").lowercase()
            require(code > 0 && name.isNotEmpty() && name.length <= 60 && Sha256.matches(hash))
            require(url != null && isUpdateUrl(url) && url.encodedPath.endsWith(".apk", ignoreCase = true))
            return AvailableUpdate(code, name, url, hash)
        }
    }

    private val cache by lazy { File(context.cacheDir, "updates") }
    private val packageManager = context.packageManager
    private val installed: PackageInfo get() = packageManager.getPackageInfo(context.packageName, signingFlag())
    val installedName: String get() = installed.versionName.orEmpty()

    suspend fun cleanup() = withContext(Dispatchers.IO) {
        val code = installed.code()
        cache.listFiles()?.forEach { file ->
            val match = CachedApk.matchEntire(file.name) ?: return@forEach
            val cachedCode = match.groupValues[1].toLongOrNull() ?: return@forEach
            if (cachedCode <= code || match.groupValues[2].isNotEmpty()) file.delete()
        }
    }

    // Both endpoints are HTTPS with system trust. A valid primary manifest is authoritative.
    suspend fun check(): UpdateCheck? = withContext(Dispatchers.IO) {
        val installedCode = installed.code()
        for (source in UpdateSource.entries) {
            currentCoroutineContext().ensureActive()
            val update = try {
                val request = Request.Builder().url(source.url).header("Cache-Control", "no-cache").build()
                http.newCall(request).execute().use { response ->
                    val body = response.body
                    if (!response.isSuccessful || body == null || body.source().request(MAX_MANIFEST_BYTES + 1)) {
                        null
                    } else {
                        manifest(source, body.source().readUtf8())
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (update != null) return@withContext UpdateCheck(source, update.takeIf { it.versionCode > installedCode })
        }
        null
    }

    suspend fun download(update: AvailableUpdate, progress: (Float?) -> Unit): File = withContext(Dispatchers.IO) {
        require(update.versionCode > installed.code())
        check(cache.isDirectory || cache.mkdirs())
        val target = cachedFile(update)
        if (isVerified(target, update)) return@withContext target
        cache.listFiles()?.filter { CachedApk.matches(it.name) }?.forEach { it.delete() }
        val part = File(cache, target.name + ".part")
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            http.newCall(Request.Builder().url(update.apkUrl).build()).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null) throw IOException("Download HTTP ${response.code}")
                val length = body.contentLength()
                if (length > MAX_APK_BYTES) throw UpdateFileRejected()
                progress(if (length > 0) 0f else null)
                body.byteStream().use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var count = 0L
                        var reported = 0
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buffer)
                            if (n == -1) break
                            count += n
                            if (count > MAX_APK_BYTES) throw UpdateFileRejected()
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            if (length > 0) {
                                val percent = (100 * count / length).toInt().coerceAtMost(100)
                                if (percent > reported) {
                                    reported = percent
                                    progress(percent / 100f)
                                }
                            }
                        }
                        if (length >= 0 && count != length) throw UpdateFileRejected()
                    }
                }
            }
            if (digest.digest().hex() != update.sha256) throw UpdateFileRejected()
            if (!part.renameTo(target)) throw IOException("Could not save update")
            if (!matchesPackage(target, update)) {
                target.delete()
                throw UpdateFileRejected()
            }
            target
        } finally {
            part.delete()
        }
    }

    suspend fun readyFile(update: AvailableUpdate): File? = withContext(Dispatchers.IO) {
        val file = cachedFile(update)
        file.takeIf { isVerified(it, update) }
    }

    fun launchInstaller(file: File): Boolean {
        if (!packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, APK_MIME)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return true
    }

    private fun matchesPackage(file: File, update: AvailableUpdate): Boolean {
        val apk = packageManager.getPackageArchiveInfo(file.absolutePath, signingFlag()) ?: return false
        val signers = apk.certificates()
        return apk.packageName == context.packageName && apk.code() == update.versionCode &&
            signers.isNotEmpty() && signers == installed.certificates()
    }

    private fun cachedFile(update: AvailableUpdate) = File(cache, "scolevia-${update.versionCode}.apk")

    private fun isVerified(file: File, update: AvailableUpdate): Boolean =
        file.isFile && file.length() in 1..MAX_APK_BYTES && verifiedHash(file) == update.sha256 && matchesPackage(file, update)

    private fun verifiedHash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val size = input.read(buffer)
                if (size == -1) break
                digest.update(buffer, 0, size)
            }
        }
        return digest.digest().hex()
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    @Suppress("DEPRECATION")
    private fun signingFlag(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        PackageManager.GET_SIGNING_CERTIFICATES
    } else {
        PackageManager.GET_SIGNATURES
    }

    @Suppress("DEPRECATION")
    private fun PackageInfo.code() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) longVersionCode else versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun PackageInfo.certificates() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        signingInfo?.apkContentsSigners.orEmpty().toSet()
    } else {
        signatures.orEmpty().toSet()
    }
}
