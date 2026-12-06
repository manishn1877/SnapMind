package app.snapmind.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import app.snapmind.core.Checksums
import app.snapmind.core.UpdateCheck
import app.snapmind.core.Version
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val version: String,
    val tag: String,
    val notes: String,
    val prerelease: Boolean,
    val pageUrl: String,
    val apkName: String,
    val apkUrl: String,
    val apkSize: Long,
    val checksumsUrl: String?,
)

sealed interface UpdateResult {
    data class Available(val info: UpdateInfo) : UpdateResult
    data class UpToDate(val current: String) : UpdateResult
    data class Failed(val message: String) : UpdateResult
}

class UpdateException(message: String) : IOException(message)

/**
 * Checks GitHub Releases for a newer SnapMind and downloads it for the system installer.
 * It only ever talks to GitHub over HTTPS, verifies the APK's SHA-256 against the published
 * SHA256SUMS.txt, and hands the file to Android's package installer, which asks the user to confirm.
 */
object Updater {
    const val REPO = "manishn1877/SnapMind"
    private const val CHECKSUMS = "SHA256SUMS.txt"
    private val allowedHosts = setOf("api.github.com", "github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com")
    private const val MAX_NOTES = 4000

    fun installedVersion(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"

    fun isAllowed(url: String): Boolean = runCatching {
        val u = URL(url); u.protocol == "https" && (u.host in allowedHosts || u.host.endsWith(".githubusercontent.com"))
    }.getOrDefault(false)

    /** Opens [url], following redirects only to GitHub hosts over HTTPS. */
    private fun open(url: String, range: Long = 0, accept: String? = null): HttpURLConnection {
        var current = url
        repeat(6) {
            if (!isAllowed(current)) throw UpdateException("Refusing to contact an unexpected address")
            val c = URL(current).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000; c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", "SnapMind-Updater")
            accept?.let { c.setRequestProperty("Accept", it) }
            if (range > 0) c.setRequestProperty("Range", "bytes=$range-")
            val code = c.responseCode
            if (code in 301..308) { current = c.getHeaderField("Location") ?: throw UpdateException("Bad redirect"); c.disconnect(); return@repeat }
            if (code == 403 || code == 429) throw UpdateException("GitHub is limiting requests. Try again later.")
            if (code !in 200..299) throw UpdateException("GitHub answered with error $code")
            return c
        }
        throw UpdateException("Too many redirects")
    }

    suspend fun check(context: Context, includePrerelease: Boolean = false): UpdateResult = withContext(Dispatchers.IO) {
        val current = installedVersion(context)
        try {
            val body = open("https://api.github.com/repos/$REPO/releases?per_page=20", accept = "application/vnd.github+json").inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            parseReleases(body, current, includePrerelease, Build.SUPPORTED_ABIS.toList())?.let { UpdateResult.Available(it) } ?: UpdateResult.UpToDate(current)
        } catch (e: IOException) {
            UpdateResult.Failed(e.message ?: "Could not reach GitHub. Check your connection.")
        } catch (e: org.json.JSONException) {
            UpdateResult.Failed("GitHub sent an unexpected answer")
        }
    }

    /** Pure parsing so it can be tested: the newest eligible release that is newer than [current], or null. */
    internal fun parseReleases(json: String, current: String, includePrerelease: Boolean, abis: List<String>): UpdateInfo? {
        val arr = JSONArray(json)
        var best: Pair<Version, UpdateInfo>? = null
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            if (r.optBoolean("draft")) continue
            val pre = r.optBoolean("prerelease")
            if (pre && !includePrerelease) continue
            val tag = r.optString("tag_name")
            val v = Version.parse(tag) ?: continue
            if (!UpdateCheck.isNewer(current, tag, includePrerelease)) continue
            if (best != null && v <= best.first) continue
            val assets = r.optJSONArray("assets") ?: continue
            val byName = (0 until assets.length()).map { assets.getJSONObject(it) }.associateBy { it.optString("name") }
            val apk = UpdateCheck.pickApk(byName.keys.toList(), abis) ?: continue
            val a = byName.getValue(apk)
            best = v to UpdateInfo(
                version = v.toString(), tag = tag, notes = r.optString("body").take(MAX_NOTES), prerelease = pre, pageUrl = r.optString("html_url"),
                apkName = apk, apkUrl = a.optString("browser_download_url"), apkSize = a.optLong("size"),
                checksumsUrl = byName[CHECKSUMS]?.optString("browser_download_url"),
            )
        }
        return best?.second
    }

    fun updatesDir(context: Context) = File(context.cacheDir, "updates").apply { mkdirs() }

    fun clearDownloads(context: Context) { updatesDir(context).listFiles()?.forEach { it.delete() } }

    /**
     * Downloads and verifies the APK. A partial file from an interrupted download is resumed.
     * A file that fails verification is deleted and never offered to the installer.
     */
    suspend fun download(context: Context, info: UpdateInfo, onProgress: (done: Long, total: Long) -> Unit): File = withContext(Dispatchers.IO) {
        val sumsUrl = info.checksumsUrl ?: throw UpdateException("This release has no published checksum, so it cannot be verified. It was not downloaded.")
        if (!isAllowed(info.apkUrl)) throw UpdateException("Unexpected download address")
        if (!info.apkName.matches(Regex("""[A-Za-z0-9._-]+\.apk"""))) throw UpdateException("Unexpected file name")
        val expected = Checksums.parse(open(sumsUrl).inputStream.use { it.readBytes().toString(Charsets.UTF_8) })[info.apkName]
            ?: throw UpdateException("The checksum list does not contain ${info.apkName}")
        val dir = updatesDir(context)
        dir.listFiles()?.filter { it.name != info.apkName + ".part" && it.name != info.apkName }?.forEach { it.delete() }
        val part = File(dir, info.apkName + ".part")
        val done = File(dir, info.apkName)
        done.delete()
        var have = if (part.exists()) part.length() else 0L
        if (info.apkSize > 0 && have > info.apkSize) { part.delete(); have = 0 }
        if (info.apkSize <= 0 || have < info.apkSize) {
            val c = open(info.apkUrl, range = have)
            val resumed = c.responseCode == 206
            if (!resumed) { part.delete(); have = 0 }
            val total = if (info.apkSize > 0) info.apkSize else have + c.contentLengthLong
            java.io.FileOutputStream(part, resumed).use { out ->
                c.inputStream.use { input ->
                    val buf = ByteArray(64 * 1024)
                    var read = have
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); read += n
                        onProgress(read, total)
                    }
                }
            }
        }
        val actual = part.inputStream().use { Checksums.sha256(it) }
        if (!Checksums.matches(actual, expected)) {
            part.delete()
            throw UpdateException("The downloaded file does not match its published checksum, so it was deleted. Try again, and report this if it repeats.")
        }
        if (!part.renameTo(done)) throw UpdateException("Could not save the update")
        done
    }

    /** Whether Android will currently let SnapMind open the installer. */
    fun canInstall(context: Context): Boolean = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Hands the verified file to Android's installer. The user confirms; nothing is installed silently. */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try { context.startActivity(intent) } catch (e: android.content.ActivityNotFoundException) { throw UpdateException("No installer is available on this device") }
    }
}
