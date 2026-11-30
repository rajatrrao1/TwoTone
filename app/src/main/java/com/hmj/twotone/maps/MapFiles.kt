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
    fun ready(ctx: Context): Boolean = file(ctx).let { it.exists() && it.length() > 1_000_000 }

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
                        if (ready(ctx)) "done" else "The download didn't contain a map."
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

    fun delete(ctx: Context) { file(ctx).delete() }
}
