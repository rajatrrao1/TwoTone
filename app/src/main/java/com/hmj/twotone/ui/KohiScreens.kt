package com.hmj.twotone.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kohi.Advice
import app.kohi.Bean as KohiModel
import app.kohi.Methods
import app.kohi.Taste
import com.hmj.twotone.coffee.Cup
import com.hmj.twotone.coffee.DailyBrew
import com.hmj.twotone.coffee.KohiBean
import com.hmj.twotone.coffee.KohiLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Your Coffee app's beans and brews. With Coffee's direct link this is the same coffee as in
 * the app, both ways and straight away; otherwise it is read from Coffee's backup folder.
 */
@Composable
fun KohiScreen(onBack: () -> Unit, onUnlinked: () -> Unit) {
    // A field being typed in is shown as its own page on top, in this same window (a separate
    // dialog window never got the Kompakt's keyboard to come up). The page underneath stays
    // as it was, so a brew half filled in is kept.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { KohiEdit.current = null } }
    Box(Modifier.fillMaxSize()) {
        KohiScreenContent(onBack, onUnlinked)
        KohiEdit.current?.let { req ->
            // Covers the page underneath, taps included.
            Box(Modifier.fillMaxSize().press { }) { KohiEditPage(req) }
        }
    }
}

/** What is being typed in: its label, the value, and where the text goes. */
class KohiEditRequest(val label: String, val value: String, val onChange: (String) -> Unit)

object KohiEdit {
    var current by mutableStateOf<KohiEditRequest?>(null)
}

@Composable
private fun KohiEditPage(req: KohiEditRequest) {
    val palette = LocalPalette.current
    val focus = remember(req) { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var text by remember(req) { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(req.value, androidx.compose.ui.text.TextRange(req.value.length))) }
    fun done() { keyboard?.hide(); KohiEdit.current = null }
    BackHandler { done() }
    PageColumn {
        PageHeader(req.label, { done() })
        androidx.compose.foundation.text.BasicTextField(
            value = text,
            onValueChange = { v -> val clean = v.copy(text = v.text.replace("\n", "")); text = clean; req.onChange(clean.text) },
            singleLine = true,
            textStyle = textStyle(22f),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.ink),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { done() }),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)
                .border(2.dp, palette.ink).padding(horizontal = 10.dp, vertical = 10.dp)
                .focusRequester(focus)
        )
        ListRow("done", bold = true, trailing = "") { done() }
        Spacer(Modifier.weight(1f))
    }
    // The same way the notes page brings up the keyboard, which works on the Kompakt.
    LaunchedEffect(req) { focus.requestFocus() }
}

@Composable
private fun KohiScreenContent(onBack: () -> Unit, onUnlinked: () -> Unit) {
    val ctx = LocalContext.current
    val tick = LocalResumeTick.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var showFinished by rememberSaveable { mutableStateOf(false) }
    var openId by remember { mutableStateOf<String?>(null) }
    var logging by remember { mutableStateOf(false) }
    var logFor by remember { mutableStateOf<String?>(null) }
    var byDay by remember { mutableStateOf(false) }
    var compassFor by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableStateOf(0) }
    val brews by produceState(emptyList<DailyBrew>(), tick, version) {
        value = withContext(Dispatchers.IO) { try { KohiLink.brews(ctx) } catch (e: Exception) { emptyList() } }
    }
    val result by produceState<Result<List<KohiBean>>?>(null, tick, version) {
        value = withContext(Dispatchers.IO) { runCatching { KohiLink.read(ctx) } }
    }

    val beansNow = result?.getOrNull().orEmpty()
    // Both logs together: cups logged here, and cups kept in the Coffee app itself.
    val allBrews = (brews + beansNow.flatMap { it.ownBrews }).sortedByDescending { it.time }
    fun inBackground(work: () -> Unit) {
        scope.launch {
            val error = withContext(Dispatchers.IO) { try { work(); null } catch (e: Exception) { e.message ?: "That didn't work." } }
            if (error != null) android.widget.Toast.makeText(ctx, error, android.widget.Toast.LENGTH_LONG).show()
            version++
        }
    }

    if (logging) {
        LogBrewPage(
            beans = beansNow.filter { !it.finished },
            past = allBrews,
            startBeanId = logFor,
            onSaved = { logging = false; logFor = null; version++ },
            onBack = { logging = false; logFor = null }
        )
        return
    }
    if (byDay) {
        BrewsByDayPage(allBrews, onDelete = { b ->
            inBackground {
                if (b.fromCoffee) KohiLink.removeBrew(ctx, b.beanId, b.brewId) else KohiLink.saveBrews(ctx, removeId = b.id)
            }
        }, onBack = { byDay = false })
        return
    }
    val compassBean = beansNow.firstOrNull { it.id == compassFor }
    if (compassBean != null) {
        BackHandler { compassFor = null }
        val model = compassBean.model
        val last = model?.brews?.firstOrNull()
        CompassPage(
            title = compassBean.name.lowercase(),
            taste = last?.taste.orEmpty(),
            strength = last?.strength.orEmpty(),
            counts = model?.let { Taste.counts(it.brews.take(10)) },
            advice = last?.let { Advice.next(it) }.orEmpty(),
            espresso = last?.method == Methods.ESPRESSO.name,
            intro = if (last == null) "No brews yet." else "Where your last ${minOf(10, model?.brews?.size ?: 0)} brews landed; the latest is filled in.",
            onPick = null,
            onBack = { compassFor = null }
        )
        return
    }

    val bean = beansNow.firstOrNull { it.id == openId }
    if (bean != null) {
        BackHandler { openId = null }
        val model = bean.model
        val today = KohiModel.today()
        val actions = mutableListOf<@Composable () -> Unit>()
        if (!bean.finished) actions.add { ListRow("+ log a brew with these", bold = true, trailing = "") { logFor = bean.id; logging = true } }
        if (model != null) {
            val last = model.brews.firstOrNull()
            val next = last?.let { Advice.next(it) }.orEmpty()
            actions.add {
                ListRow("taste compass", trailing = if (model.brews.isEmpty()) "▸" else "${model.brews.size} brews ▸") { compassFor = bean.id }
            }
            if (next.isNotEmpty()) actions.add { TextRow("next time: " + next.lowercase(), size = 15f) }
            if (KohiLink.live) {
                if (model.opened <= 0 && !model.finished) actions.add {
                    ListRow("opened the bag today", trailing = "") { inBackground { KohiLink.setBag(ctx, bean.id, opened = today) } }
                }
                actions.add {
                    ListRow(if (model.finished) "not finished after all" else "mark the bag finished", trailing = "") {
                        inBackground { KohiLink.setBag(ctx, bean.id, finishedOn = if (model.finished) 0L else today) }
                    }
                }
                val lasted = model.lasted()
                if (lasted.isNotEmpty()) actions.add { TextRow((if (model.finished) "lasted " else "open ") + lasted.lowercase(), size = 15f) }
            }
        }
        PageColumn {
            PageHeader(bean.name.lowercase(), onBack = { openId = null })
            val rows: List<@Composable () -> Unit> = actions + bean.lines.map { line ->
                @Composable {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
                        BasicText(line.first, Modifier.width(110.dp), style = textStyle(14f), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        BasicText(line.second, Modifier.weight(1f), style = textStyle(18f), maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            } + listOf<@Composable () -> Unit>({ ListRow("change it in coffee") { KohiLink.openApp(ctx) } })
            PagedList(rows, Modifier.weight(1f), resetKey = bean.id) { it() }
            FooterLine(if (bean.finished) "finished bag" else "in use")
        }
        return
    }

    PageColumn {
        PageHeader("coffee", onBack)
        val r = result
        when {
            r == null -> Hint("Reading your Coffee app's beans.")
            r.isFailure -> {
                Hint(r.exceptionOrNull()?.message ?: "The beans couldn't be read.")
                if (KohiLink.folder(ctx) != null) {
                    ListRow("stop using the coffee app's folder", trailing = "") { KohiLink.unlink(ctx); onUnlinked() }
                }
            }
            else -> {
                val all = r.getOrThrow()
                val shown = all.filter { showFinished || !it.finished }
                val today = java.time.LocalDate.now().toString()
                val todays = allBrews.count { it.date == today }
                val rows: List<KohiBean?> = listOf<KohiBean?>(KohiBean("+log", "", "", false, emptyList(), 0), KohiBean("+days", "", "", false, emptyList(), 0), null) + shown
                PagedList(rows, Modifier.weight(1f), resetKey = shown.size) { b ->
                    if (b?.id == "+log") ListRow("+ log a brew", bold = true, trailing = if (todays > 0) "$todays today" else "") { logging = true }
                    else if (b?.id == "+days") ListRow("brews by day", trailing = "${allBrews.size} ▸") { byDay = true }
                    else if (b == null) ListRow("add or change beans in coffee") {
                        if (!KohiLink.openApp(ctx)) android.widget.Toast.makeText(ctx, "The Coffee app isn't installed.", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    else ListRow(b.name.lowercase(), trailing = if (b.finished) "finished" else b.roaster.lowercase().take(14)) { openId = b.id }
                }
                Column(Modifier.press { showFinished = !showFinished }) {
                    FooterLine(
                        "${all.count { !it.finished }} in use · ${all.count { it.finished }} finished · " +
                            (if (KohiLink.live) "live with coffee · " else "") +
                            "tap to " + if (showFinished) "hide finished" else "show finished"
                    )
                }
            }
        }
    }
}

/** Choose the folder where the Coffee app keeps coffee-beans.json (only for a Coffee without the direct link). */
@Composable
fun KohiLinkScreen(onLinked: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) { KohiLink.link(ctx, tree); onLinked() }
    }
    PageColumn {
        PageHeader("your coffee app", onBack)
        Hint(
            "With the newest Coffee app installed, Two Tone uses its coffee directly and nothing needs choosing. " +
                "An older Coffee keeps coffee-beans.json in its backup folder (Coffee > More): choose the same folder here."
        )
        ListRow("choose the folder", onPress = { pick.launch(null) })
        Hint("Adding and editing beans stay in Coffee.")
    }
}


/** "today", "yesterday" or "thu 5 nov" for an ISO date. */
private fun dayLabel(iso: String): String {
    val d = try { java.time.LocalDate.parse(iso) } catch (e: Exception) { return iso }
    val today = java.time.LocalDate.now()
    return when (d) {
        today -> "today"
        today.minusDays(1) -> "yesterday"
        else -> d.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.getDefault())).lowercase()
    }
}

/**
 * Log a cup: choose the beans, and your last brew of them (or Coffee's recipe for them) fills
 * in, with the fields the method needs. Change anything, say how it tasted on the compass,
 * set the day (today unless you say), save. Same rules as the Coffee app.
 */
@Composable
private fun LogBrewPage(beans: List<KohiBean>, past: List<DailyBrew>, startBeanId: String?, onSaved: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    BackHandler { onBack() }
    // Start from the beans asked for, else the beans you brewed last, if they're still in use.
    val startBean = beans.firstOrNull { it.id == startBeanId }
        ?: past.firstOrNull()?.let { p -> beans.firstOrNull { it.id == p.beanId } } ?: beans.firstOrNull()
    var bean by remember { mutableStateOf(startBean) }
    var cup by remember { mutableStateOf(Cup.startingFrom(startBean)) }
    var picking by remember { mutableStateOf(false) }
    var pickingMethod by remember { mutableStateOf(false) }
    var tasting by remember { mutableStateOf(false) }
    var daysAgo by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }

    if (picking) {
        BackHandler { picking = false }
        PageColumn {
            PageHeader("which beans", onBack = { picking = false })
            PagedList(beans, Modifier.weight(1f)) { b ->
                ListRow(b.name.lowercase(), trailing = if (b.id == bean?.id) "•" else b.roaster.lowercase().take(12)) {
                    bean = b
                    cup = Cup.startingFrom(b).copy(rating = cup.rating, note = cup.note)
                    picking = false
                }
            }
        }
        return
    }
    if (pickingMethod) {
        BackHandler { pickingMethod = false }
        PageColumn {
            PageHeader("method", onBack = { pickingMethod = false })
            PagedList(Methods.ALL.toList(), Modifier.weight(1f)) { m ->
                ListRow(m.name.lowercase(), trailing = if (m.name == cup.method) "•" else "") {
                    cup = cup.copy(method = m.name)
                    pickingMethod = false
                }
            }
        }
        return
    }
    if (tasting) {
        BackHandler { tasting = false }
        CompassPage(
            title = "how was it?",
            taste = cup.taste, strength = cup.strength, counts = null,
            advice = Advice.next(cup.toBrew()),
            espresso = cup.method == Methods.ESPRESSO.name,
            intro = "Tap where this cup landed. The middle is the goal.",
            onPick = { t, s -> cup = cup.copy(taste = t, strength = s) },
            onBack = { tasting = false }
        )
        return
    }

    val m = Methods.get(cup.method)
    val date = java.time.LocalDate.now().minusDays(daysAgo.toLong())
    val rows = mutableListOf<@Composable () -> Unit>(
        { ListRow("beans", trailing = bracket(bean?.name?.lowercase() ?: "choose")) { picking = true } },
        {
            ListRow("day", trailing = bracket(dayLabel(date.toString())), onLongPress = { daysAgo = 0 }) {
                daysAgo = (daysAgo + 1) % 8   // tap: a day earlier (up to a week); hold: today
            }
        },
        { ListRow("method", trailing = bracket(cup.method.lowercase().ifBlank { "choose" })) { pickingMethod = true } },
        { KohiField(m.brewerLabel.lowercase(), cup.brewer) { cup = cup.copy(brewer = it) } }
    )
    if (m.hasTemp) rows.add { KohiField("water °c", cup.temp) { cup = cup.copy(temp = it) } }
    rows.add { KohiField("grind", cup.grind) { cup = cup.copy(grind = it) } }
    rows.add { KohiField("coffee g", cup.dose) { cup = cup.withDose(it) } }
    rows.add { KohiField("ratio 1:", cup.ratio) { cup = cup.withRatio(it) } }
    rows.add { KohiField(shortLabel(m.waterLabel), cup.water) { cup = cup.withWater(it) } }
    rows.add { KohiField(shortLabel(m.timeLabel), cup.time) { cup = cup.copy(time = it) } }
    m.extras.forEach { f ->
        if (f.kind == Methods.CHOICE) {
            rows.add {
                val now = cup.extras[f.id].orEmpty()
                ListRow(shortLabel(f.label), trailing = bracket(now.lowercase().ifBlank { "none" })) {
                    // Tap: the next choice, then none again.
                    val i = f.choices.indexOf(now)
                    cup = cup.withExtra(f.id, if (i + 1 < f.choices.size) f.choices[i + 1] else "")
                }
            }
        } else {
            rows.add { KohiField(shortLabel(f.label), cup.extras[f.id].orEmpty()) { cup = cup.withExtra(f.id, it) } }
        }
    }
    rows.add {
        ListRow("taste", trailing = bracket(Taste.describe(cup.taste, cup.strength).ifBlank { "compass ▸" })) { tasting = true }
    }
    val advice = Advice.next(cup.toBrew())
    if (advice.isNotEmpty()) rows.add { TextRow("next time: " + advice.lowercase(), size = 15f) }
    rows.add { ListRow("rating", trailing = if (cup.rating == 0) "[none]" else "[" + "★".repeat(cup.rating) + "☆".repeat(5 - cup.rating) + "]") { cup = cup.copy(rating = (cup.rating + 1) % 6) } }
    rows.add { KohiField("note", cup.note) { cup = cup.copy(note = it) } }
    rows.add {
        ListRow("save", bold = true, trailing = "") {
            val b = bean ?: run { message = "Choose the beans first."; return@ListRow }
            val now = System.currentTimeMillis()
            val at = if (daysAgo == 0) now else date.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            scope.launch {
                message = try {
                    withContext(Dispatchers.IO) {
                        if (KohiLink.live) {
                            KohiLink.putBrew(ctx, b.id, cup.toBrew().apply { this.at = at })
                        } else {
                            // An older Coffee without the direct link: the brews file beside its beans.
                            KohiLink.saveBrews(ctx, add = DailyBrew(
                                now, b.id, b.name, date.toString(), at,
                                listOf(cup.method, cup.brewer).filter { it.isNotBlank() }.joinToString(" "),
                                cup.temp.trim(), cup.grind.trim(), cup.dose.trim(), cup.water.trim(), cup.rating, cup.note.trim()
                            ))
                        }
                    }
                    null
                }
                catch (e: SecurityException) {
                    // Linked before brews existed, with permission to read only: ask for the folder again.
                    KohiLink.unlink(ctx)
                    "Two Tone may only read that folder so far. Go back, and choose the same folder again to allow writing the brews file."
                }
                catch (e: Exception) { e.message ?: "The brew couldn't be saved." }
                if (message == null) onSaved()
            }
        }
    }
    PageColumn {
        PageHeader("log a brew", onBack)
        message?.let { Hint(it) }
        PagedList(rows, Modifier.weight(1f)) { it() }
        FooterLine("filled in from your last brew · tap day for a day earlier")
    }
}

/** "In the cup (g)" → "in the cup g": the method's own names, short enough for a row. */
private fun shortLabel(label: String) = label.lowercase().replace("(", "").replace(")", "")

/**
 * The taste compass: where a cup landed. Left to right is extraction (sour, balanced,
 * bitter), top to bottom strength (strong, just right, weak); the middle is the goal.
 * With [onPick] a cell can be tapped (again to clear it); with [counts] each cell shows how
 * many brews landed there. After Barista Hustle's Coffee Compass and Espresso Compass.
 */
@Composable
private fun CompassPage(
    title: String,
    taste: String,
    strength: String,
    counts: Array<IntArray>?,
    advice: String,
    espresso: Boolean,
    intro: String,
    onPick: ((String, String) -> Unit)?,
    onBack: () -> Unit
) {
    val p = LocalPalette.current
    var words by remember { mutableStateOf("") }
    PageColumn {
        PageHeader(title, onBack)
        Hint(intro)
        Column(Modifier.padding(horizontal = 14.dp)) {
            BasicText("↑ stronger", Modifier.fillMaxWidth(), style = textStyle(13f).copy(textAlign = TextAlign.Center))
            val sr = Taste.STRENGTHS.indexOf(strength)
            val sc = Taste.TASTES.indexOf(taste)
            for (r in 0 until 3) {
                Row(Modifier.fillMaxWidth()) {
                    for (c in 0 until 3) {
                        val exact = r == sr && c == sc
                        val partial = !exact && ((sr < 0 && c == sc) || (sc < 0 && r == sr))
                        val centre = r == 1 && c == 1
                        val n = counts?.get(r)?.get(c) ?: 0
                        val cell = Modifier.weight(1f).height(66.dp).padding(3.dp)
                            .background(if (exact) p.ink else Color.Transparent)
                            .border(if (partial) 3.dp else if (centre) 2.dp else 1.dp, p.ink)
                        Box(
                            if (onPick != null) cell.press {
                                val same = Taste.TASTES[c] == taste && Taste.STRENGTHS[r] == strength
                                if (same) onPick("", "") else onPick(Taste.TASTES[c], Taste.STRENGTHS[r])
                            } else cell,
                            contentAlignment = Alignment.Center
                        ) {
                            BasicText(
                                Taste.WORDS[r][c] + if (n > 0) "\n" + (if (n == 1) "1 brew" else "$n brews") else "",
                                Modifier.padding(2.dp),
                                style = textStyle(13f, bold = exact || centre, color = if (exact) p.paper else p.ink).copy(textAlign = TextAlign.Center),
                                maxLines = 3, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth()) {
                BasicText("← sour", Modifier.weight(1f), style = textStyle(13f))
                BasicText("↓ weaker", Modifier.weight(1f), style = textStyle(13f).copy(textAlign = TextAlign.Center))
                BasicText("bitter →", Modifier.weight(1f), style = textStyle(13f).copy(textAlign = TextAlign.End))
            }
        }
        if (onPick != null) {
            KohiField("in a word", words) {
                words = it
                val found = Taste.lookup(it)
                if (found[0].isNotEmpty() || found[1].isNotEmpty()) {
                    onPick(found[0].ifEmpty { taste }, found[1].ifEmpty { strength })
                }
            }
        }
        if (advice.isNotEmpty()) Hint("next time: " + advice.lowercase())
        Hint(if (espresso) Taste.ESPRESSO_NOTE.lowercase() else Taste.FOOTNOTE.lowercase())
    }
}

@Composable
private fun KohiField(label: String, value: String, onChange: (String) -> Unit) {
    // The field opens its own small page at the top of the screen to type in. Typing inside the
    // paged list didn't work well: the keyboard covered the lower rows, or the box lost focus.
    Row(
        Modifier.fillMaxWidth().height(rowHeight()).press { KohiEdit.current = KohiEditRequest(label, value, onChange) }.padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FitText(label, textStyle(14f), Modifier.width(110.dp))
        FitText(value.ifEmpty { "—" }, textStyle(18f, bold = value.isNotEmpty()), Modifier.weight(1f))
    }
}

/** Every logged cup, under its day, newest first. Hold one to delete it. */
@Composable
private fun BrewsByDayPage(brews: List<DailyBrew>, onDelete: (DailyBrew) -> Unit, onBack: () -> Unit) {
    BackHandler { onBack() }
    val rows = mutableListOf<@Composable () -> Unit>()
    brews.groupBy { it.date }.toList().sortedByDescending { it.first }.forEach { (day, list) ->
        rows.add(@Composable { SectionBar(dayLabel(day), if (list.size == 1) "1 cup" else "${list.size} cups") })
        list.forEach { b ->
            rows.add(@Composable {
                val detail = listOf(b.method, b.temp.takeIf { it.isNotBlank() }?.let { "$it °c" }, b.grind.takeIf { it.isNotBlank() }?.let { "grind $it" },
                    b.dose.takeIf { it.isNotBlank() }?.let { "$it g" }, b.water.takeIf { it.isNotBlank() }?.let { "$it ml" },
                    Taste.describe(b.taste, b.strength).takeIf { it.isNotBlank() })
                    .filter { !it.isNullOrBlank() }.joinToString(" · ")
                val deletable = !b.fromCoffee || (KohiLink.live && b.brewId.isNotEmpty())
                Column(
                    Modifier.fillMaxWidth().height(rowHeight(26f)).press(onLongPress = { if (deletable) onDelete(b) }) { }.padding(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    Row {
                        BasicText(b.beanName.lowercase() + if (b.fromCoffee && !KohiLink.live) " · coffee" else "", Modifier.weight(1f), style = textStyle(18f), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        if (b.rating > 0) BasicText("★".repeat(b.rating), style = textStyle(15f), maxLines = 1)
                    }
                    BasicText(listOf(detail, b.note).filter { it.isNotBlank() }.joinToString(" · "), style = textStyle(13f), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            })
        }
    }
    PageColumn {
        PageHeader("brews by day", onBack)
        if (rows.isEmpty()) Hint("No brews logged yet.")
        PagedList(rows, Modifier.weight(1f), resetKey = brews.size) { it() }
        FooterLine(if (KohiLink.live) "the same brews as in coffee · hold a cup to delete it" else "with the coffee app's own brews · hold a cup logged here to delete it")
    }
}


/**
 * Logs one cup of [bean] with its usual recipe, today, now: the "+ cup" on the home coffee
 * card. Call off the main thread. Returns null when saved, otherwise what went wrong.
 */
fun quickCup(ctx: android.content.Context, bean: com.hmj.twotone.coffee.KohiBean): String? = try {
    val cup = com.hmj.twotone.coffee.Cup.startingFrom(bean)
    val now = System.currentTimeMillis()
    if (com.hmj.twotone.coffee.KohiLink.live) {
        com.hmj.twotone.coffee.KohiLink.putBrew(ctx, bean.id, cup.toBrew().apply { this.at = now })
    } else {
        com.hmj.twotone.coffee.KohiLink.saveBrews(ctx, add = com.hmj.twotone.coffee.DailyBrew(
            now, bean.id, bean.name, java.time.LocalDate.now().toString(), now,
            listOf(cup.method, cup.brewer).filter { it.isNotBlank() }.joinToString(" "),
            cup.temp.trim(), cup.grind.trim(), cup.dose.trim(), cup.water.trim(), 0, ""
        ))
    }
    null
} catch (e: Exception) { e.message ?: "The cup couldn't be saved." }
