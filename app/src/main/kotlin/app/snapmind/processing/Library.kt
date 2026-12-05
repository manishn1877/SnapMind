package app.snapmind.processing

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import app.snapmind.app
import app.snapmind.core.ScreenshotHeuristics
import app.snapmind.data.Screenshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

enum class MediaAccess { FULL, PARTIAL, NONE }

object Library {
    private val lock = Mutex()
    private const val MAX_IMPORT_BYTES = 40L * 1024 * 1024

    fun access(context: Context): MediaAccess {
        fun has(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        return when {
            Build.VERSION.SDK_INT >= 33 && has(Manifest.permission.READ_MEDIA_IMAGES) -> MediaAccess.FULL
            Build.VERSION.SDK_INT >= 34 && has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> MediaAccess.PARTIAL
            Build.VERSION.SDK_INT < 33 && has(Manifest.permission.READ_EXTERNAL_STORAGE) -> MediaAccess.FULL
            else -> MediaAccess.NONE
        }
    }

    fun permissionsToRequest(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED, Manifest.permission.POST_NOTIFICATIONS)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.POST_NOTIFICATIONS)
        Build.VERSION.SDK_INT >= 29 -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    /**
     * Brings the database in line with MediaStore and returns screenshots seen for the first time.
     * Rows are keyed by content URI, so repeated scans cannot index a file twice.
     */
    suspend fun sync(context: Context): List<Screenshot> = withContext(Dispatchers.IO) {
        lock.withLock {
            val access = access(context)
            if (access == MediaAccess.NONE) return@withLock emptyList()
            val repo = context.app.repository
            val pathColumn = if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH else MediaStore.MediaColumns.DATA
            val projection = mutableListOf(
                MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.SIZE,
                MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media.WIDTH, MediaStore.Images.Media.HEIGHT, pathColumn,
            )
            if (Build.VERSION.SDK_INT >= 29) projection += MediaStore.MediaColumns.OWNER_PACKAGE_NAME
            val known = repo.shots.all().associateBy { it.uri }
            val seen = HashSet<String>()
            val added = mutableListOf<Screenshot>()
            val cursor = context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection.toTypedArray(), null, null,
                MediaStore.Images.Media.DATE_ADDED + " DESC",
            ) ?: throw IOException("The media library is unavailable")
            cursor.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: continue
                    var path = c.getString(6).orEmpty()
                    if (Build.VERSION.SDK_INT < 29) path = path.substringBeforeLast('/') + "/"
                    if (!ScreenshotHeuristics.isScreenshot(name, path)) continue
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0)).toString()
                    seen += uri
                    val existing = known[uri]
                    if (existing != null) {
                        if (existing.missing) repo.shots.setMissing(existing.id, false)
                        continue
                    }
                    val owner = if (Build.VERSION.SDK_INT >= 29) c.getString(7) else null
                    val shot = Screenshot(
                        uri = uri, displayName = name, relativePath = path, sourceApp = sourceApp(name) ?: owner,
                        sizeBytes = c.getLong(2), dateAdded = c.getLong(3) * 1000, width = c.getInt(4), height = c.getInt(5),
                    )
                    val id = repo.shots.insert(shot)
                    if (id > 0) {
                        repo.reindex(id)
                        added += shot.copy(id = id)
                    }
                }
            }
            // With partial access, files outside the selection are invisible, not deleted.
            if (access == MediaAccess.FULL) {
                known.values.filter { !it.imported && !it.missing && it.uri !in seen }.forEach { repo.shots.setMissing(it.id, true) }
            }
            added
        }
    }

    /** Some vendors append the foreground app to the file name: Screenshot_20260101_101010_Chrome.jpg */
    private fun sourceApp(name: String): String? =
        Regex("""^Screenshot_\d{8}[_\-]\d{6}(?:_\d+)?_(\p{L}[\p{L} .]+)\.\w+$""").find(name)?.groupValues?.get(1)

    /** Copies a shared or picked image into private storage, since access to its URI is temporary. */
    suspend fun import(context: Context, source: Uri, sourceText: String? = null): Screenshot = withContext(Dispatchers.IO) {
        require(source.scheme == "content") { "Only shared content can be imported" }
        require(source.authority != context.packageName + ".files") { "This image is already in SnapMind" }
        val type = context.contentResolver.getType(source)
        require(type?.startsWith("image/") == true) { "Only images can be imported" }
        var displayName = "import"
        context.contentResolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) displayName = it.getString(0) ?: displayName
        }
        val dir = File(context.filesDir, "imports").apply { mkdirs() }
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: "img"
        val target = File(dir, UUID.randomUUID().toString() + "." + extension)
        try {
            context.contentResolver.openInputStream(source)?.use { input ->
                target.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > MAX_IMPORT_BYTES) throw IOException("Image is larger than 40 MB")
                        out.write(buffer, 0, n)
                    }
                }
            } ?: throw IOException("Cannot open the shared image")
            val uri = Uri.fromFile(target)
            val (w, h) = Images.bounds(context, uri)
            val repo = context.app.repository
            val safe = ScreenshotHeuristics.safeFileName(displayName)
            val size = target.length()
            val duplicate = repo.shots.all().firstOrNull { it.imported && it.displayName == safe && it.sizeBytes == size && sameBytes(File(Uri.parse(it.uri).path!!), target) }
            if (duplicate != null) {
                target.delete()
                if (duplicate.hidden) repo.shots.update(duplicate.copy(hidden = false))
                return@withContext duplicate
            }
            val shot = Screenshot(
                uri = uri.toString(), displayName = safe, sizeBytes = size, dateAdded = System.currentTimeMillis(),
                width = w, height = h, imported = true,
                sourceUrl = sourceText?.let { app.snapmind.core.LinkExtractor.extract(it).firstOrNull { l -> l.type == app.snapmind.core.LinkType.WEB }?.value },
            )
            val id = repo.shots.insert(shot)
            repo.reindex(id)
            shot.copy(id = id)
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    private fun sameBytes(a: File, b: File) = a.isFile && a.length() == b.length() && a.readBytes().contentEquals(b.readBytes())
}
