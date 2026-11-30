package com.hmj.twotone.maps

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import java.io.File
import java.util.zip.ZipInputStream

/**
 * The offline map of the Netherlands: one file of OpenStreetMap data, drawn on the phone.
 * It is downloaded once (Wi-Fi recommended) and kept in Two Tone's own storage.
 */
object MapFiles {
    /** The plain map from the mapsforge project (smaller). */
    const val SMALL_URL = "https://download.mapsforge.org/maps/v5/europe/netherlands.map"
    /** OpenAndroMaps' map (bigger, more detail, comes zipped). */
    const val BIG_URL = "https://osm.mathematik.tu-darmstadt.de/openstreetmap/openandromaps/mapsV5/europe/Netherlands.zip"

    fun dir(ctx: Context): File = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "maps").apply { mkdirs() }
    fun file(ctx: Context): File = File(dir(ctx), "netherlands.map")
    private fun privateReady(ctx: Context) = file(ctx).let { it.exists() && it.length() > 1_000_000 }

    /** A map kept somewhere you chose (a folder, the SD card), used where it is. */
    fun placedUri(ctx: Context): Uri? = prefs(ctx).getString("mapUri", null)?.let { Uri.parse(it) }

    private fun placedReady(ctx: Context): Boolean {
        val u = placedUri(ctx) ?: return false
        return try { ctx.contentResolver.openFileDescriptor(u, "r")?.use { it.statSize > 1_000_000 } ?: false } catch (e: Exception) { false }
    }

    fun ready(ctx: Context): Boolean = placedReady(ctx) || privateReady(ctx)

    /** Where the map is, in words. */
    fun whereLabel(ctx: Context): String {
        if (placedReady(ctx)) return nameOf(ctx, placedUri(ctx)!!) ?: "a folder you chose"
        return if (privateReady(ctx)) "inside Two Tone" else "not on the phone"
    }

    fun sizeMb(ctx: Context): Long {
        placedUri(ctx)?.takeIf { placedReady(ctx) }?.let { u ->
            return try { ctx.contentResolver.openFileDescriptor(u, "r")?.use { it.statSize / 1_000_000 } ?: 0 } catch (e: Exception) { 0 }
        }
        return file(ctx).length() / 1_000_000
    }

    private fun nameOf(ctx: Context, u: Uri): String? = try {
        ctx.contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (e: Exception) { null }

    /** Opens the map for drawing, from wherever it is kept. */
    fun openMap(ctx: Context): org.mapsforge.map.reader.MapFile {
        val u = placedUri(ctx)
        if (u != null && placedReady(ctx)) {
            // Read straight from the file Android hands over (an SD card's path can't be opened directly).
            // The stream closes the file when the map is closed.
            val pfd = ctx.contentResolver.openFileDescriptor(u, "r")!!
            return org.mapsforge.map.reader.MapFile(android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd))
        }
        return org.mapsforge.map.reader.MapFile(file(ctx))
    }

    /** Use a .map file where it already is (nothing is copied). */
    fun isMapFile(ctx: Context, uri: Uri): Boolean = try {
        ctx.contentResolver.openInputStream(uri)?.use { i -> val b = ByteArray(20); i.read(b) == 20 && String(b) == "mapsforge binary OSM" } ?: false
    } catch (e: Exception) { false }

    fun useInPlace(ctx: Context, uri: Uri) {
        try { ctx.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) { }
        prefs(ctx).edit().putString("mapUri", uri.toString()).apply()
        if (!placedReady(ctx)) { prefs(ctx).edit().remove("mapUri").apply(); throw IllegalArgumentException("That file can't be read as a map.") }
    }

    /** Moves the map into a folder you choose (the SD card, Downloads…) and uses it from there. */
    /** The folder new downloads go to, or null for inside Two Tone. */
    fun downloadFolder(ctx: Context): Uri? = prefs(ctx).getString("downloadTree", null)?.let { Uri.parse(it) }

    fun setDownloadFolder(ctx: Context, tree: Uri?) {
        if (tree != null) try {
            ctx.contentResolver.takePersistableUriPermission(tree,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (e: Exception) { }
        prefs(ctx).edit().putString("downloadTree", tree?.toString()).apply()
    }

    fun folderLabel(ctx: Context): String {
        val t = downloadFolder(ctx) ?: return "inside two tone"
        // "primary:Download/Maps" → "Download/Maps"; an SD card shows as "1A2B-3C4D:Maps"
        val id = try { android.provider.DocumentsContract.getTreeDocumentId(t) } catch (e: Exception) { return "a folder" }
        return when {
            id.startsWith("primary:") -> id.removePrefix("primary:").ifBlank { "phone storage" }
            else -> "sd card" + id.substringAfter(':', "").let { if (it.isBlank()) "" else " / $it" }
        }
    }

    fun moveTo(ctx: Context, tree: Uri, fromPrivate: Boolean = false) {
        val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try { ctx.contentResolver.takePersistableUriPermission(tree, flags) } catch (e: Exception) { }
        val parent = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, android.provider.DocumentsContract.getTreeDocumentId(tree))
        val target = android.provider.DocumentsContract.createDocument(ctx.contentResolver, parent, "application/octet-stream", "netherlands.map")
            ?: throw java.io.IOException("A file couldn't be made in that folder.")
        val source: java.io.InputStream = (if (fromPrivate) null else placedUri(ctx)?.takeIf { placedReady(ctx) }?.let { ctx.contentResolver.openInputStream(it) })
            ?: file(ctx).inputStream()
        source.use { input -> ctx.contentResolver.openOutputStream(target)!!.use { input.copyTo(it, 1 shl 16) } }
        val old = placedUri(ctx)
        prefs(ctx).edit().putString("mapUri", target.toString()).apply()
        if (!placedReady(ctx)) { prefs(ctx).edit().apply { if (old != null) putString("mapUri", old.toString()) else remove("mapUri") }.apply(); throw java.io.IOException("The copy couldn't be read back.") }
        // Free the space the old copy used.
        file(ctx).delete()
        if (old != null && old != target) try { android.provider.DocumentsContract.deleteDocument(ctx.contentResolver, old) } catch (e: Exception) { }
    }

    /** Brings a moved map back inside Two Tone. */
    fun moveBack(ctx: Context) {
        val u = placedUri(ctx) ?: return
        ctx.contentResolver.openInputStream(u)!!.use { input -> file(ctx).outputStream().use { input.copyTo(it, 1 shl 16) } }
        prefs(ctx).edit().remove("mapUri").apply()
        try { android.provider.DocumentsContract.deleteDocument(ctx.contentResolver, u) } catch (e: Exception) { }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("twotone_maps", Context.MODE_PRIVATE)

    fun startDownload(ctx: Context, big: Boolean) {
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        cancel(ctx)
        val name = if (big) "netherlands-download.zip" else "netherlands-download.map"
        File(dir(ctx), name).delete()
        val req = DownloadManager.Request(Uri.parse(if (big) BIG_URL else SMALL_URL))
            .setTitle("Two Tone map of the Netherlands")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationUri(Uri.fromFile(File(dir(ctx), name)))
            .addRequestHeader("User-Agent", Net.AGENT)
        val id = dm.enqueue(req)
        prefs(ctx).edit().putLong("downloadId", id).putBoolean("downloadBig", big).apply()
    }

    fun cancel(ctx: Context) {
        val id = prefs(ctx).getLong("downloadId", -1L)
        if (id >= 0) runCatching { (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).remove(id) }
        prefs(ctx).edit().remove("downloadId").apply()
    }

    /** What the download is doing: null when there is none. Finishes it (unzipping if needed) when done. */
    fun progress(ctx: Context): String? {
        val sp = prefs(ctx)
        val id = sp.getLong("downloadId", -1L); if (id < 0) return null
        val big = sp.getBoolean("downloadBig", false)
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (c == null || !c.moveToFirst()) { sp.edit().remove("downloadId").apply(); return null }
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            return when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    sp.edit().remove("downloadId").apply()
                    val got = File(dir(ctx), if (big) "netherlands-download.zip" else "netherlands-download.map")
                    try {
                        if (big) { got.inputStream().use { unzipMap(it, file(ctx)) }; got.delete() }
                        else { file(ctx).delete(); got.renameTo(file(ctx)) }
                        if (file(ctx).length() < 1_000_000) return "The download didn't contain a map."
                        val tree = downloadFolder(ctx)
                        if (tree != null) {
                            // Downloaded inside Two Tone first (Android's downloader can't write to an SD card), now moved to your folder.
                            moveTo(ctx, tree, fromPrivate = true)
                        } else {
                            placedUri(ctx)?.let { old -> try { android.provider.DocumentsContract.deleteDocument(ctx.contentResolver, old) } catch (e: Exception) { } }
                            sp.edit().remove("mapUri").apply()
                        }
                        "done"
                    } catch (e: Exception) { "Unpacking failed: ${e.message}" }
                }
                DownloadManager.STATUS_FAILED -> {
                    sp.edit().remove("downloadId").apply()
                    "The download failed (code ${c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))})."
                }
                DownloadManager.STATUS_PAUSED -> "paused (waiting for a connection) · ${mb(done)}"
                else -> if (total > 0) "${mb(done)} of ${mb(total)}" else "starting · ${mb(done)}"
            }
        }
    }

    private fun mb(b: Long) = "${b / 1_000_000} MB"

    /** Uses a .map (or a zip with one inside) chosen from the phone's files. */
    fun importFrom(ctx: Context, uri: Uri) {
        val name = uri.lastPathSegment.orEmpty().lowercase()
        val tmp = File(dir(ctx), "import.tmp")
        ctx.contentResolver.openInputStream(uri)!!.use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 16) } }
        val isZip = tmp.inputStream().use { s -> val b = ByteArray(2); s.read(b) == 2 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte() }
        prefs(ctx).edit().remove("mapUri").apply()
        if (isZip || name.endsWith(".zip")) { tmp.inputStream().use { unzipMap(it, file(ctx)) }; tmp.delete() }
        else { file(ctx).delete(); tmp.renameTo(file(ctx)) }
        if (!ready(ctx)) throw IllegalArgumentException("That file isn't a map.")
    }

    private fun unzipMap(input: java.io.InputStream, to: File) {
        ZipInputStream(input.buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (!e.isDirectory && e.name.lowercase().endsWith(".map")) {
                    val tmp = File(to.parentFile, "unzip.tmp")
                    tmp.outputStream().use { z.copyTo(it, 1 shl 16) }
                    to.delete(); tmp.renameTo(to)
                    return
                }
            }
        }
        throw IllegalArgumentException("No .map file inside.")
    }

    fun delete(ctx: Context) {
        file(ctx).delete()
        placedUri(ctx)?.let { u -> try { android.provider.DocumentsContract.deleteDocument(ctx.contentResolver, u) } catch (e: Exception) { } }
        prefs(ctx).edit().remove("mapUri").apply()
    }
}
