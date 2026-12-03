package com.hmj.twotone.coffee

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import app.kohi.Bean as KohiModel
import app.kohi.Brew as KohiBrew
import android.provider.DocumentsContract
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One bean from the Coffee app's file, as label → value lines, in a sensible order. */
data class KohiBean(
    val id: String, val name: String, val roaster: String, val finished: Boolean,
    val lines: List<Pair<String, String>>, val updated: Long,
    /** The recipe Coffee keeps for these beans, used to fill in a new brew. */
    val recipe: Map<String, String> = emptyMap(),
    /** Brews logged in the Coffee app (with the direct link: every brew of these beans). */
    val ownBrews: List<DailyBrew> = emptyList(),
    /** The bean as the Coffee app itself reads it (same code as Coffee): recipe, brews, bag. */
    val model: KohiModel? = null
)

/**
 * One cup, as written to coffee-brews.json:
 * { "version": 1, "brews": [ { "id", "beanId", "beanName", "date": "2026-11-06",
 *   "time" (ms), "method", "temp", "grind", "dose", "water", "rating" (0–5), "note" } ] }
 */
data class DailyBrew(
    val id: Long, val beanId: String, val beanName: String, val date: String, val time: Long,
    val method: String, val temp: String, val grind: String, val dose: String, val water: String,
    val rating: Int, val note: String,
    /** True for a brew kept in the Coffee app (with the direct link, that is every brew). */
    val fromCoffee: Boolean = false,
    /** Its id in Coffee, to change or delete it there. */
    val brewId: String = "",
    /** Where it landed on the taste compass ("Sour"/"Balanced"/"Bitter", "Strong"/"Just right"/"Weak"). */
    val taste: String = "",
    val strength: String = ""
)

/**
 * Your Coffee app's beans and brews. With a Coffee that has the direct link (app.kohi.share),
 * Two Tone reads and saves through it straight away, like Music Wheel's playlists: Coffee
 * keeps the data, and both apps use the same code for it (package app.kohi). Without it,
 * Two Tone falls back to the copy Coffee keeps in its backup folder (coffee-beans.json),
 * and keeps its own brews in coffee-brews.json beside it.
 */
object KohiLink {
    private const val FILE = "coffee-beans.json"
    /** Brews logged from the launcher; Coffee can read the same file. */
    const val BREWS = "coffee-brews.json"
    const val PACKAGE = "app.kohi"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("twotone_coffee", Context.MODE_PRIVATE)
    fun folder(ctx: Context): String? = prefs(ctx).getString("kohiFolder", null)
    /** Coffee's direct link, when a Coffee that has it is installed. */
    const val AUTHORITY = "app.kohi.share"
    private val LINK: Uri = Uri.parse("content://$AUTHORITY")
    const val NOT_ALLOWED = "Two Tone isn't allowed into Coffee yet. Install the newest Coffee first, " +
        "then install Two Tone again over the top (nothing is lost)."

    /** Whether the last read went through the direct link (saving then goes there too). */
    @Volatile var live = false
        private set

    /** A Coffee with the direct link is installed. Quick, and needs no permission. */
    fun hasLink(ctx: Context): Boolean = try {
        ctx.packageManager.resolveContentProvider(AUTHORITY, 0) != null
    } catch (e: Exception) { false }

    fun linked(ctx: Context) = hasLink(ctx) || folder(ctx) != null

    /** One call to Coffee's link. Throws with a reason to show if it can't be done. */
    private fun call(ctx: Context, method: String, extras: Bundle? = null): Bundle {
        val out = try {
            ctx.contentResolver.call(LINK, method, null, extras)
        } catch (e: SecurityException) {
            throw IllegalStateException(NOT_ALLOWED)
        } catch (e: Exception) {
            throw IllegalStateException("Coffee couldn't be reached: ${e.message ?: e.javaClass.simpleName}")
        } ?: throw IllegalStateException("Coffee didn't answer. Is it the newest version?")
        if (!out.getBoolean("ok", false)) throw IllegalStateException(out.getString("error") ?: "Coffee couldn't do that.")
        return out
    }

    /** Saves a brew in Coffee (a new one, or the one with the same id). Off the main thread. */
    fun putBrew(ctx: Context, beanId: String, brew: KohiBrew) {
        call(ctx, "putBrew", Bundle().apply { putString("beanId", beanId); putString("json", brew.toJson().toString()) })
    }

    /** Deletes a brew in Coffee. Off the main thread. */
    fun removeBrew(ctx: Context, beanId: String, brewId: String) {
        call(ctx, "removeBrew", Bundle().apply { putString("beanId", beanId); putString("brewId", brewId) })
    }

    /** Sets the day the bag was opened or finished (a day in ms; 0 clears it). Off the main thread. */
    fun setBag(ctx: Context, beanId: String, opened: Long? = null, finishedOn: Long? = null) {
        call(ctx, "setBag", Bundle().apply {
            putString("beanId", beanId)
            opened?.let { putLong("opened", it) }
            finishedOn?.let { putLong("finishedOn", it) }
        })
    }

    /** Brews logged here before the direct link (coffee-brews.json) go into Coffee once. */
    private fun bringOldBrewsIn(ctx: Context) {
        if (prefs(ctx).getBoolean("oldBrewsMoved", false)) return
        val tree = folder(ctx)?.let { Uri.parse(it) }
        val text = try {
            tree?.let { findChild(ctx, it, BREWS) }?.let { uri ->
                ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            }
        } catch (e: Exception) { null }
        if (!text.isNullOrBlank()) call(ctx, "mergeTwoToneFile", Bundle().apply { putString("json", text) })
        prefs(ctx).edit().putBoolean("oldBrewsMoved", true).apply()
    }

    fun link(ctx: Context, tree: Uri) {
        // Read the beans; write the brews file beside them.
        try {
            ctx.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (e: Exception) {
            try { ctx.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e2: Exception) { }
        }
        prefs(ctx).edit().putString("kohiFolder", tree.toString()).apply()
    }

    fun unlink(ctx: Context) = prefs(ctx).edit().remove("kohiFolder").apply()

    /** The beans, newest first. Call off the main thread. Throws with a reason if the file can't be read. */
    fun read(ctx: Context): List<KohiBean> {
        if (hasLink(ctx)) {
            try {
                try { bringOldBrewsIn(ctx) } catch (e: Exception) { }
                val text = call(ctx, "beans").getString("json") ?: throw IllegalStateException("Coffee sent no beans.")
                live = true
                return parse(text, live = true)
            } catch (e: IllegalStateException) {
                live = false
                if (folder(ctx) == null) throw e   // no folder to fall back to: say why
            }
        }
        live = false
        val tree = Uri.parse(folder(ctx) ?: throw IllegalStateException("No folder chosen."))
        val treeId = DocumentsContract.getTreeDocumentId(tree)
        var fileId: String? = null
        ctx.contentResolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId),
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null
        )?.use { c -> while (c.moveToNext()) if (c.getString(1) == FILE) fileId = c.getString(0) }
        val id = fileId ?: throw IllegalStateException("There's no $FILE in that folder. In Coffee, open More, choose a folder, and pick the same one here.")
        val text = ctx.contentResolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, id))?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: throw IllegalStateException("$FILE couldn't be read.")
        return parse(text, live = false)
    }

    private fun parse(text: String, live: Boolean): List<KohiBean> {
        val trimmed = text.trimStart()
        val arr = if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed).let { o ->
            o.optJSONArray("beans") ?: o.optJSONArray("items") ?: o.keys().asSequence().mapNotNull { o.optJSONArray(it) }.firstOrNull() ?: JSONArray()
        }
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map { toBean(it, live) }.sortedByDescending { it.updated }
    }

    // Labels for the fields Coffee is known to keep; anything else is shown with a tidied name.
    private val ORDER = listOf(
        "roaster" to "roaster", "origin" to "origin", "region" to "region", "producer" to "producer",
        "altitude" to "altitude", "process" to "process", "variety" to "variety", "roast" to "roast",
        "notes" to "tasting notes", "method" to "method", "brewer" to "brewer", "temp" to "water",
        "grind" to "grind", "dose" to "coffee", "water" to "water amount", "yield" to "yield", "ratio" to "ratio",
        "time" to "time", "rating" to "rating", "myNotes" to "my notes", "bagGrams" to "bag", "price" to "price",
        "roasted" to "roasted", "opened" to "opened", "finishedOn" to "finished on", "url" to "link"
    )
    // "photo" is the iPhone's file name for the bag photo: not something to read.
    private val SKIP = setOf("id", "name", "added", "updated", "finished", "brews", "photo")

    private fun pretty(key: String) = key.replace(Regex("([a-z])([A-Z])"), "$1 $2").replace('_', ' ').lowercase()

    private fun valueText(key: String, v: Any?): String? {
        if (v == null || v == JSONObject.NULL) return null
        val dateLike = Regex("(?i)date|opened|finishedon|roasted|day|at$").containsMatchIn(key)
        return when (v) {
            is Number -> if (dateLike && v.toLong() > 1_000_000_000_000L)
                Instant.ofEpochMilli(v.toLong()).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())).lowercase()
            else if (key == "rating") { val n = v.toInt(); if (n <= 0) null else "★".repeat(n) + "☆".repeat((5 - n).coerceAtLeast(0)) }
            else if (v.toDouble() == 0.0) null else v.toString()
            is Boolean -> null
            is JSONObject -> v.keys().asSequence().mapNotNull { k -> valueText(k, v.opt(k))?.let { "${pretty(k)} $it" } }.joinToString(", ").ifBlank { null }
            is JSONArray -> (0 until v.length()).mapNotNull { valueText(key, v.opt(it)) }.joinToString(", ").ifBlank { null }
            else -> v.toString().trim().ifBlank { null }
        }
    }

    /**
     * Every value in [o], nested ones included, as "path" → text, e.g.
     * "brew.espresso.dose" → "17". Coffee now keeps a recipe per brewing method.
     */
    private fun flatten(o: JSONObject, prefix: String = "", out: MutableMap<String, String> = LinkedHashMap()): Map<String, String> {
        o.keys().forEach { k ->
            val v = o.opt(k)
            val p = if (prefix.isEmpty()) k else "$prefix.$k"
            when (v) {
                is JSONObject -> flatten(v, p, out)
                is JSONArray -> Unit
                null, JSONObject.NULL -> Unit
                else -> v.toString().takeIf { it.isNotBlank() && it != "0" && it != "0.0" }?.let { out[p] = it }
            }
        }
        return out
    }

    /**
     * The recipe for a new brew: method, temperature, grind, coffee in, water or yield.
     * Taken from the method Coffee has chosen for these beans if it says, else from the
     * first values found under those names anywhere in the bean.
     */
    private fun recipeOf(o: JSONObject): Map<String, String> {
        val flat = flatten(o)
        val method = (flat["method"] ?: flat.entries.firstOrNull { it.key.endsWith(".method") || it.key.endsWith("brewMethod") }?.value).orEmpty()
        val names = mapOf(
            "temp" to listOf("temp", "temperature", "waterTemp", "watertemp"),
            "grind" to listOf("grind", "grindSize"),
            "dose" to listOf("dose", "coffee", "coffeeIn", "in"),
            "water" to listOf("water", "yield", "out", "waterOut")
        )
        fun find(keys: List<String>): String? {
            // Prefer the chosen method's own section ("…espresso.dose"), then the top, then anywhere.
            val m = method.lowercase().replace(" ", "").replace("-", "")
            return keys.firstNotNullOfOrNull { k ->
                flat.entries.firstOrNull { m.isNotEmpty() && it.key.lowercase().replace("-", "").contains(m) && it.key.substringAfterLast('.').equals(k, true) }?.value
            } ?: keys.firstNotNullOfOrNull { k -> flat.entries.firstOrNull { it.key.equals(k, true) }?.value }
            ?: keys.firstNotNullOfOrNull { k -> flat.entries.firstOrNull { it.key.substringAfterLast('.').equals(k, true) }?.value }
        }
        val out = LinkedHashMap<String, String>()
        if (method.isNotBlank()) out["method"] = method
        names.forEach { (field, keys) -> find(keys)?.let { out[field] = it } }
        return out
    }

    private fun toBean(o: JSONObject, live: Boolean): KohiBean {
        val keys = o.keys().asSequence().toList()
        val known = ORDER.mapNotNull { (k, label) -> valueText(k, o.opt(k))?.let { label to it } }
        val rest = keys.filter { it !in SKIP && ORDER.none { (k, _) -> k == it } }
            .mapNotNull { k -> valueText(k, o.opt(k))?.let { pretty(k) to it } }
        val recipe = recipeOf(o)
        val beanName = o.optString("name").ifBlank { "unnamed beans" }
        val log = o.optJSONArray("brews")
        val own = (0 until (log?.length() ?: 0)).mapNotNull { log?.optJSONObject(it) }
            // Through the folder, the brews that came from Two Tone's file are shown from that file.
            .filter { live || it.optString("source").isBlank() }
            .map { b ->
                val at = b.optLong("at", 0L)
                val zone = java.time.ZoneId.systemDefault()
                DailyBrew(
                    id = -(at.takeIf { it > 0 } ?: b.optString("id").hashCode().toLong()),
                    beanId = o.optString("id"), beanName = beanName,
                    date = java.time.Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toString(), time = at,
                    method = listOf(b.optString("method"), b.optString("brewer")).filter { it.isNotBlank() }.joinToString(" "),
                    temp = b.optString("temp"), grind = b.optString("grind"), dose = b.optString("dose"), water = b.optString("water"),
                    rating = b.optInt("rating"), note = b.optString("notes"), fromCoffee = true,
                    brewId = b.optString("id"), taste = b.optString("taste"), strength = b.optString("strength")
                )
            }
        return KohiBean(
            id = o.optString("id"),
            name = o.optString("name").ifBlank { "unnamed beans" },
            roaster = o.optString("roaster"),
            finished = o.optBoolean("finished", false),
            lines = known + rest,
            updated = o.optLong("updated", o.optLong("added", 0L)),
            recipe = recipe,
            ownBrews = own,
            model = try { KohiModel.fromJson(o) } catch (e: Exception) { null }
        )
    }

    // ---- daily brews ------------------------------------------------------------

    private fun findChild(ctx: Context, tree: Uri, name: String): Uri? {
        val treeId = DocumentsContract.getTreeDocumentId(tree)
        ctx.contentResolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId),
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null
        )?.use { c -> while (c.moveToNext()) if (c.getString(1) == name) return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)) }
        return null
    }

    /** Every brew logged so far, newest first. Call off the main thread. */
    fun brews(ctx: Context): List<DailyBrew> {
        // With the direct link every brew comes with its beans (the old file's ones were moved in).
        if (live || (hasLink(ctx) && prefs(ctx).getBoolean("oldBrewsMoved", false))) return emptyList()
        val tree = Uri.parse(folder(ctx) ?: return emptyList())
        val uri = findChild(ctx, tree, BREWS) ?: return emptyList()
        val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return emptyList()
        val arr = try { JSONObject(text).optJSONArray("brews") } catch (e: Exception) { null } ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map { b ->
            DailyBrew(
                b.optLong("id"), b.optString("beanId"), b.optString("beanName"), b.optString("date"), b.optLong("time"),
                b.optString("method"), b.optString("temp"), b.optString("grind"), b.optString("dose"), b.optString("water"),
                b.optInt("rating"), b.optString("note")
            )
        }.sortedByDescending { it.time }
    }

    /** Adds a brew (or, with [removeId], takes one out) and writes the file. Call off the main thread. */
    fun saveBrews(ctx: Context, add: DailyBrew? = null, removeId: Long? = null) {
        val tree = Uri.parse(folder(ctx) ?: throw IllegalStateException("No folder chosen."))
        val all = (brews(ctx).filter { it.id != removeId } + listOfNotNull(add)).sortedBy { it.time }
        val arr = JSONArray()
        all.forEach { b ->
            arr.put(
                JSONObject().put("id", b.id).put("beanId", b.beanId).put("beanName", b.beanName).put("date", b.date).put("time", b.time)
                    .put("method", b.method).put("temp", b.temp).put("grind", b.grind).put("dose", b.dose).put("water", b.water)
                    .put("rating", b.rating).put("note", b.note)
            )
        }
        val text = JSONObject().put("version", 1).put("brews", arr).toString(2)
        val uri = findChild(ctx, tree, BREWS) ?: DocumentsContract.createDocument(
            ctx.contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)),
            "application/json", BREWS
        ) ?: throw IllegalStateException("The brews file couldn't be made. Choose the folder again (coffee > stop using…).")
        ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            ?: throw IllegalStateException("The brews file couldn't be written.")
    }

    /** Opens the Coffee app (to add or change beans). */
    fun openApp(ctx: Context): Boolean {
        val i = ctx.packageManager.getLaunchIntentForPackage(PACKAGE) ?: return false
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }
}
