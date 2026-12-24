package com.hmj.twotone

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.hmj.twotone.calendar.CalEvent
import com.hmj.twotone.calendar.loadEvents
import com.hmj.twotone.clock.AlarmStore
import com.hmj.twotone.coffee.Bean
import com.hmj.twotone.ui.AlarmEditScreen
import com.hmj.twotone.ui.ChargingScreen
import com.hmj.twotone.ui.ClockScreen
import com.hmj.twotone.ui.BooksScreen
import com.hmj.twotone.ui.ReaderScreen
import com.hmj.twotone.ui.MusicFolderScreen
import com.hmj.twotone.ui.MusicSettingsScreen
import com.hmj.twotone.ui.StopwatchScreen
import com.hmj.twotone.ui.TimerScreen
import com.hmj.twotone.coffee.CoffeeStore
import com.hmj.twotone.notes.NotesStore
import com.hmj.twotone.ui.BeanEditScreen
import com.hmj.twotone.ui.BeansScreen
import com.hmj.twotone.ui.BrewDetailScreen
import com.hmj.twotone.ui.BrewScreen
import com.hmj.twotone.ui.CoffeeScreen
import com.hmj.twotone.ui.FontSlot
import com.hmj.twotone.ui.ImportBeanScreen
import com.hmj.twotone.ui.LocalPixelGrids
import com.hmj.twotone.ui.PixelGrids
import com.hmj.twotone.ui.TEXT_SIZES
import com.hmj.twotone.ui.LocalTextSizeStep
import com.hmj.twotone.ui.LocalOwnStatusBar
import androidx.compose.foundation.layout.statusBarsPadding
import com.hmj.twotone.ui.pixelGrid
import com.hmj.twotone.ui.LocalSmallFontFamily
import com.hmj.twotone.ui.LocalFontScales
import com.hmj.twotone.ui.AppsScreen
import com.hmj.twotone.ui.CalendarScreen
import com.hmj.twotone.ui.ClockStyle
import com.hmj.twotone.ui.FontsScreen
import com.hmj.twotone.ui.HomeListScreen
import com.hmj.twotone.ui.HomeRow
import com.hmj.twotone.ui.HomeScreen
import com.hmj.twotone.ui.InkOnPaper
import androidx.compose.ui.graphics.luminance
import com.hmj.twotone.ui.LocalFontFamily
import com.hmj.twotone.ui.LocalPalette
import com.hmj.twotone.ui.LocalResumeTick
import com.hmj.twotone.ui.LocalTextScale
import com.hmj.twotone.ui.MusicScreen
import com.hmj.twotone.ui.NoteEditScreen
import com.hmj.twotone.ui.NotesScreen
import com.hmj.twotone.ui.Palette
import com.hmj.twotone.ui.PaperOnInk
import com.hmj.twotone.ui.PhoneScreen
import com.hmj.twotone.ui.PickAppScreen
import com.hmj.twotone.ui.SectionDetailScreen
import com.hmj.twotone.ui.SectionsScreen
import com.hmj.twotone.ui.SettingsScreen
import com.hmj.twotone.ui.WeatherPlaceScreen
import com.hmj.twotone.ui.WeatherScreen
import com.hmj.twotone.ui.resolveFont
import com.hmj.twotone.weather.Forecast
import com.hmj.twotone.weather.Place
import com.hmj.twotone.weather.WeatherApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/** Every page the launcher can show. The back button walks back through them. */
sealed interface Page {
    data object Home : Page
    data object Apps : Page
    data object Settings : Page
    data object HomeList : Page
    data object Sections : Page
    data object WeatherPlace : Page
    data object Music : Page
    data object Weather : Page
    data object Notes : Page
    data object Phone : Page
    data object Calendar : Page
    data class SectionDetail(val section: Section) : Page
    data class PickApp(val section: Section) : Page
    data object Clock : Page
    data object MusicSettings : Page
    data object MusicStats : Page
    data class CardChooser(val slot: String) : Page
    data class ButtonEdit(val key: String) : Page
    data object MusicFolder : Page
    data object Books : Page
    data object News : Page
    data object NewsSources : Page
    data object NewsLink : Page
    data class Article(val link: String, val storyId: String? = null, val savedId: String? = null) : Page
    data object StatusPanel : Page
    data object AddToHome : Page
    data object Search : Page
    data object Backup : Page
    data object KohiLink : Page
    data object Notifications : Page
    data object StatusBarSettings : Page
    data object Eink : Page
    data class Reader(val bookId: String) : Page
    data object Timer : Page
    data object Focus : Page
    data object Trains : Page
    data object AddStation : Page
    data object NsKey : Page
    data object PlanTrip : Page
    data class PickTripStation(val which: String) : Page
    data object TripResults : Page
    data object TripDetail : Page
    data class Departures(val code: String, val name: String, val short: String) : Page
    data object AddPlace : Page
    data object Stopwatch : Page
    data class AlarmEdit(val id: Int) : Page
    data class NoteEdit(val path: String) : Page
    data object NoteRecord : Page
    data object NotesPlace : Page
    data class Shared(val text: String, val subject: String) : Page
    data class Fonts(val slot: FontSlot) : Page
    data object Coffee : Page
    data object Beans : Page
    data object ImportBean : Page
    data object NewBrew : Page
    data class BeanEdit(val id: Long) : Page
    data class BrewDetail(val id: Long) : Page
}

class MainActivity : ComponentActivity() {

    private lateinit var prefs: Prefs
    private lateinit var notes: NotesStore
    private lateinit var coffee: CoffeeStore
    /** Beans read from a shop page, shown for checking before they are saved. */
    private var beanDraft: Bean? = null
    /** The trip opened from the results, for its detail page. */
    private var chosenTrip: com.hmj.twotone.trains.Trip? = null

    private val stack = mutableStateListOf<Page>(Page.Home)
    private val apps = mutableStateOf<List<AppEntry>>(emptyList())
    private val resumeTick = mutableIntStateOf(0)
    private val forecast = mutableStateOf<Forecast?>(null)
    private val weatherLoading = mutableStateOf(false)
    private val weatherError = mutableStateOf<String?>(null)
    /** Next events for the home screen; null when calendar permission isn't given. */
    private val homeEvents = mutableStateOf<List<CalEvent>?>(null)

    /** 0 = normal, 1 = the whole screen in ink for a moment (clears E-ink ghosting). */
    private val refreshPhase = mutableIntStateOf(0)
    private val phoneStatus = mutableStateOf(com.hmj.twotone.ui.PhoneStatus())

    private fun updateStatus() {
        phoneStatus.value = com.hmj.twotone.ui.readStatus(this, batteryLevel.intValue, charging.value)
    }

    /** Hides or shows Android's status bar to match the setting. */
    private fun applyStatusBar() {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        if (prefs.ownStatusBar) {
            c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        } else {
            c.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        }
    }

    /** Opens KompaktOS's own settings app (where the e-ink modes are), if it can be found. */
    private fun openKompaktSettings() {
        val app = apps.value.firstOrNull { it.label.equals("Kompakt", ignoreCase = true) }
            ?: apps.value.firstOrNull { it.pkg.contains("mudita", ignoreCase = true) && it.label.contains("kompakt", ignoreCase = true) }
            ?: apps.value.firstOrNull { it.pkg.contains("mudita", ignoreCase = true) && "setting" in it.pkg.lowercase() }
        if (app != null) launchApp(app)
        else {
            Toast.makeText(this, "The Kompakt settings app wasn't found; opening Android settings.", Toast.LENGTH_LONG).show()
            openIntent(Intent(Settings.ACTION_DISPLAY_SETTINGS))
        }
    }

    // ---- charging page
    private val charging = mutableStateOf(false)
    private val batteryLevel = mutableIntStateOf(-1)
    /** Tapped away; comes back next time the phone is plugged in. */
    private val chargingDismissed = mutableStateOf(false)
    private val batteryReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: Intent) {
            val status = intent.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
            val plugged = intent.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0
            val now = plugged || status == android.os.BatteryManager.BATTERY_STATUS_CHARGING
            if (!now) chargingDismissed.value = false
            val level = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
            val percent = if (level >= 0 && scale > 0) level * 100 / scale else batteryLevel.intValue
            // Android also sends this for every change in temperature or voltage.
            if (now == charging.value && percent == batteryLevel.intValue) return
            charging.value = now
            batteryLevel.intValue = percent
            updateStatus()
        }
    }

    private fun chargingPageWanted(hour: Int): Boolean {
        if (!charging.value || chargingDismissed.value || stack.last() != Page.Home) return false
        return when (prefs.chargingClock) {
            2 -> true
            1 -> hour >= 21 || hour < 7
            else -> false
        }
    }
    private var leftForAnotherApp = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        removeOldMaps()
        prefs = Prefs(this)
        // Draw edge to edge, and hide Android's status bar before the first frame,
        // so the page never changes size afterwards.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // Paint the window in the page colour straight away, so a black page never starts with a white flash.
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(if (prefs.darkNow(this)) android.graphics.Color.BLACK else android.graphics.Color.WHITE))
        applyStatusBar()
        notes = NotesStore(this)
        coffee = CoffeeStore(this)
        AlarmStore.scheduleAll(this)
        // Bring back the last music queue (paused), if the phone allows reading music.
        if (ContextCompat.checkSelfPermission(this, com.hmj.twotone.ui.audioPermission()) == PackageManager.PERMISSION_GRANTED) {
            lifecycleScope.launch { com.hmj.twotone.music.Music.load(this@MainActivity) }
        }
        handleIntent(intent)
        loadCachedWeather()
        getSystemService(android.content.pm.LauncherApps::class.java).registerCallback(appsCallback)

        setContent {
            val palette = com.hmj.twotone.ui.paletteFor(prefs)
            val scale = TEXT_SIZES[prefs.textSize.coerceIn(0, TEXT_SIZES.lastIndex)].second
            val font = remember(prefs.font, prefs.fontStamp) { resolveFont(this@MainActivity, prefs.font, FontSlot.LARGE) }
            // Next to UNSCII 16, small text uses UNSCII 8 (when its file is there), drawn at 3 × 8 = 24 px.
            val smallChoice = if (prefs.font == "unscii16" && com.hmj.twotone.ui.isAssetFontPresent(this@MainActivity, "unscii8")) "unscii8" else prefs.font
            val smallFont = remember(smallChoice, prefs.fontStamp) { resolveFont(this@MainActivity, smallChoice, FontSlot.LARGE) }
            LaunchedEffect(palette) { colourSystemBars(palette) }

            CompositionLocalProvider(
                LocalPalette provides palette,
                LocalTextScale provides scale,
                LocalTextSizeStep provides prefs.textSize,
                LocalFontFamily provides font,
                LocalSmallFontFamily provides smallFont,
                LocalFontScales provides com.hmj.twotone.ui.FontScales(com.hmj.twotone.ui.fontScale(prefs.font), com.hmj.twotone.ui.fontScale(smallChoice)),
                LocalOwnStatusBar provides prefs.ownStatusBar,
                // Normal screens: no pixel sizes, so text follows the phone's font size and fits.
                LocalPixelGrids provides if (!prefs.eInk) PixelGrids(0f, 0f) else PixelGrids(
                    large = pixelGrid(prefs.font, FontSlot.LARGE, prefs.pixelSnap),
                    small = pixelGrid(smallChoice, FontSlot.LARGE, prefs.pixelSnap)
                ),
                LocalResumeTick provides resumeTick.intValue
            ) {
                Box(Modifier.fillMaxSize().background(palette.paper)) {
                    BackHandler { pop() }
                    // The one beat everything on screen follows (see Minute).
                    LaunchedEffect(Visible.on) {
                        while (Visible.on) { delay(Minute.untilNext()); updateStatus(); Minute.update(all = false) }
                    }
                    // Read here, so "at night" starts and ends on time.
                    // Only the hour counts: without this the whole page would be worked out anew every minute.
                    val hour by remember { androidx.compose.runtime.derivedStateOf { Minute.now.hour } }
                    val showCharging = chargingPageWanted(hour)
                    LaunchedEffect(showCharging) {
                        if (showCharging) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    LaunchedEffect(prefs.ownStatusBar) { applyStatusBar() }
                    // Clean refreshes asked for by page turns
                    com.hmj.twotone.Ghosting.everyTurns = if (!com.hmj.twotone.ui.isEInkDevice) 0 else when (prefs.refreshMode) { 2 -> 10; 3 -> 5; else -> 0 }
                    val ghostRequests = com.hmj.twotone.Ghosting.requests.intValue
                    LaunchedEffect(ghostRequests) { if (ghostRequests > 0 && com.hmj.twotone.ui.isEInkDevice) refreshPhase.intValue = 1 }

                    if (showCharging) ChargingScreen(batteryLevel.intValue) { chargingDismissed.value = true }
                    else androidx.compose.foundation.layout.Column(
                        // Keep clear of a camera notch or punch hole (none on the Kompakt). With Android's
                        // bar showing, the page already starts below it, so only the sides are kept clear.
                        Modifier.fillMaxSize().windowInsetsPadding(
                            if (prefs.ownStatusBar) androidx.compose.foundation.layout.WindowInsets.displayCutout
                            else androidx.compose.foundation.layout.WindowInsets.displayCutout.only(androidx.compose.foundation.layout.WindowInsetsSides.Horizontal)
                        )
                    ) {
                        if (prefs.ownStatusBar) {
                            androidx.compose.foundation.layout.Box {
                                com.hmj.twotone.ui.LauncherStatusBar(
                                    phoneStatus.value, prefs.statusItems,
                                    // The home page shows the time large already.
                                    showTime = stack.last() != Page.Home,
                                    notificationCount = com.hmj.twotone.notify.Notifications.list.size,
                                    onBell = { if (stack.last() != Page.Notifications) push(Page.Notifications) },
                                    onNote = { com.hmj.twotone.notify.Notifications.open(it) },
                                    // Hold: Two Tone's own status page.
                                    onLongPress = { if (stack.last() != Page.StatusPanel) push(Page.StatusPanel) },
                                    // Right side: Android's quick settings.
                                    onRightPress = { openSystemShade(settings = true) }
                                ) {
                                    // Left and middle: Android's notifications.
                                    openSystemShade()
                                }
                            }
                        }
                        androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { PageContent(stack.last()) }
                    }

                    // Clean refresh: one frame of ink, then the page again. What was left behind on the
                    // paper is wiped, with one full-screen update fewer than going through white as well.
                    val phase = refreshPhase.intValue
                    if (phase != 0) {
                        Box(Modifier.fillMaxSize().background(palette.ink))
                    }
                    LaunchedEffect(phase) {
                        if (phase != 0) { delay(160); refreshPhase.intValue = 0 }
                    }
                }
            }
        }
    }

    @Composable
    private fun PageContent(page: Page) {
        when (page) {
            Page.Home -> if (prefs.homeLayout == "cards") com.hmj.twotone.ui.CardsHome(
                rows = homeRows(),
                small = com.hmj.twotone.ui.HomeWidget.of(prefs.homeSmall, com.hmj.twotone.ui.HomeWidget.CLOCK),
                wide = com.hmj.twotone.ui.HomeWidget.of(prefs.homeWide, com.hmj.twotone.ui.HomeWidget.NOTES),
                forecast = forecast.value,
                hasPlace = prefs.place != null,
                events = homeEvents.value,
                notes = notes.notes,
                reloadNotes = { notes.reload() },
                onOpen = { t ->
                    when (t) {
                        com.hmj.twotone.ui.HomeTarget.CLOCK -> openSection(Section.CLOCK)
                        com.hmj.twotone.ui.HomeTarget.WEATHER -> openSection(Section.WEATHER)
                        com.hmj.twotone.ui.HomeTarget.NOTES -> openSection(Section.NOTES)
                        com.hmj.twotone.ui.HomeTarget.COFFEE -> openSection(Section.COFFEE)
                        com.hmj.twotone.ui.HomeTarget.CALENDAR -> openSection(Section.CALENDAR)
                        com.hmj.twotone.ui.HomeTarget.MUSIC -> openSection(Section.MUSIC)
                        com.hmj.twotone.ui.HomeTarget.LISTENING -> { push(Page.Music); push(Page.MusicStats) }
                        com.hmj.twotone.ui.HomeTarget.BATTERY -> try {
                            startActivity(android.content.Intent(android.content.Intent.ACTION_POWER_USAGE_SUMMARY))
                        } catch (e: Exception) { }
                    }
                },
                onNote = { path -> push(Page.Notes); push(Page.NoteEdit(path)) },
                homeNote = prefs.homeNote,
                onPinNote = { prefs.setHomeNote(it) },
                onChoose = { push(Page.CardChooser(it)) },
                onEditButton = { push(Page.ButtonEdit(it)) },
                onSearch = { push(Page.Search) },
                onToggleTask = { n, line ->
                    val lines = n.text.lines().toMutableList()
                    val m = com.hmj.twotone.notes.Note.TASK.find(lines[line])
                    if (m != null) {
                        val done = m.groupValues[2] != " "
                        lines[line] = m.groupValues[1] + (if (done) "[ ] " else "[x] ") + m.groupValues[3]
                        val text = lines.joinToString("\n")
                        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) { notes.save(n.path, n.title, text) }
                    }
                }
            ) else if (prefs.homeLayout == "simple") com.hmj.twotone.ui.SimpleHome(
                rows = homeRows(),
                clockStyle = ClockStyle.of(prefs.clock),
                battery = batteryLevel.intValue,
                forecast = if (prefs.showWeather) forecast.value else null,
                events = if (prefs.showCalendar) homeEvents.value else null,
                onClockTap = { openSection(Section.CLOCK) },
                onClockLongPress = { refreshPhase.intValue = 1 },
                onCalendar = { openSection(Section.CALENDAR) },
                onMusic = { openSection(Section.MUSIC) },
                onSearch = { push(Page.Search) }
            ) else HomeScreen(
                rows = homeRows(),
                clockStyle = ClockStyle.of(prefs.clock),
                showWeather = prefs.showWeather,
                showCalendar = prefs.showCalendar,
                forecast = forecast.value,
                hasPlace = prefs.place != null,
                events = homeEvents.value,
                onClockTap = { openSection(Section.CLOCK) },
                onClockLongPress = { refreshPhase.intValue = 1 },
                onWeather = { openSection(Section.WEATHER) },
                onCalendar = { openSection(Section.CALENDAR) },
                onMusic = { openSection(Section.MUSIC) },
                onSearch = { push(Page.Search) }
            )

            is Page.ButtonEdit -> {
                val list = prefs.pinned
                val i = list.indexOf(page.key)
                val app = apps.value.firstOrNull { it.key == page.key }
                fun move(by: Int) {
                    val l = prefs.pinned.toMutableList(); val a = l.indexOf(page.key); val b = a + by
                    if (a >= 0 && b in l.indices) { l[a] = l[b].also { l[b] = l[a] }; prefs.setPinned(l) }
                }
                com.hmj.twotone.ui.ButtonEditScreen(
                    label = labelOf(page.key),
                    canRename = app != null,
                    canEarlier = i > 0, canLater = i in 0 until list.lastIndex,
                    onEarlier = { move(-1) }, onLater = { move(1) },
                    onRename = { n -> app?.let { prefs.rename(it.key, n) } },
                    onRemove = { prefs.setPinned(prefs.pinned - page.key); pop() },
                    onBack = ::pop
                )
            }

            is Page.CardChooser -> {
                val small = page.slot == "small"
                val cur = if (small) com.hmj.twotone.ui.HomeWidget.of(prefs.homeSmall, com.hmj.twotone.ui.HomeWidget.CLOCK)
                    else com.hmj.twotone.ui.HomeWidget.of(prefs.homeWide, com.hmj.twotone.ui.HomeWidget.NOTES)
                com.hmj.twotone.ui.CardChooserScreen(
                    slot = page.slot, current = cur, notes = notes.notes, homeNote = prefs.homeNote,
                    onWidget = { w ->
                        if (small) prefs.setHomeSmall(w.id) else prefs.setHomeWide(w.id)
                        if (w != com.hmj.twotone.ui.HomeWidget.NOTES) pop()
                    },
                    onNote = { prefs.setHomeNote(it); pop() },
                    onBack = ::pop
                )
            }

            Page.Search -> com.hmj.twotone.ui.SearchScreen(search = ::searchEverything, onBack = ::pop)

            Page.Backup -> com.hmj.twotone.ui.BackupScreen(onBack = ::pop)

            Page.Apps -> AppsScreen(
                apps = apps.value,
                pinned = prefs.pinned,
                hidden = prefs.hiddenApps,
                nameOf = { prefs.nameOf(it) },
                onRename = { a, n -> prefs.rename(a.key, n) },
                onHide = { a, h -> prefs.setHidden(a.key, h) },
                onLaunch = ::launchApp,
                onTogglePin = { prefs.togglePinned(it.key) },
                onAppInfo = {
                    openIntent(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", it.pkg, null)))
                },
                onUninstall = { openIntent(Intent(Intent.ACTION_DELETE, Uri.parse("package:${it.pkg}"))) },
                onBack = ::pop
            )

            Page.Settings -> SettingsScreen(
                prefs = prefs,
                onEditHomeList = { push(Page.HomeList) },
                onSections = { push(Page.Sections) },
                onMusicSettings = { push(Page.MusicSettings) },
                onStatusBar = { push(Page.StatusBarSettings) },
                onBackup = { push(Page.Backup) },
                onEink = { push(Page.Eink) },
                onFonts = { push(Page.Fonts(it)) },
                onWeatherPlace = { push(Page.WeatherPlace) },
                onChooseHomeApp = ::chooseHomeApp,
                onAndroidSettings = { openIntent(Intent(Settings.ACTION_SETTINGS)) },
                onBack = ::pop
            )

            Page.HomeList -> HomeListScreen(
                pinned = prefs.pinned,
                labelOf = ::labelOf,
                onChange = prefs::setPinned,
                onAdd = { push(Page.AddToHome) },
                onBack = ::pop
            )

            Page.Sections -> SectionsScreen(
                handlerName = ::handlerName,
                onSection = { push(Page.SectionDetail(it)) },
                onBack = ::pop
            )

            is Page.SectionDetail -> SectionDetailScreen(
                section = page.section,
                handlerName = handlerName(page.section),
                onHome = page.section.key in prefs.pinned,
                onPickApp = { push(Page.PickApp(page.section)) },
                onToggleHome = { prefs.togglePinned(page.section.key) },
                onOpen = { openSection(page.section) },
                onBack = ::pop
            )

            is Page.PickApp -> PickAppScreen(
                title = "${page.section.label} opens",
                noAppLabel = "built-in ${page.section.label}",
                apps = apps.value,
                currentKey = prefs.sectionApp(page.section),
                onPick = { prefs.setSectionApp(page.section, it?.key); pop() },
                onBack = ::pop
            )

            Page.Clock -> ClockScreen(
                onEditAlarm = { push(Page.AlarmEdit(it)) },
                onTimer = { push(Page.Timer) },
                onStopwatch = { push(Page.Stopwatch) },
                onBack = ::pop,
                onFocus = { push(Page.Focus) },
                onAddPlace = { push(Page.AddPlace) }
            )

            Page.Focus -> com.hmj.twotone.ui.FocusScreen(onBack = ::pop)

            Page.Trains -> com.hmj.twotone.ui.TrainsScreen(
                onStation = { push(Page.Departures(it.code, it.name, it.short)) },
                onAdd = { push(Page.AddStation) },
                onKey = { push(Page.NsKey) },
                onBack = ::pop,
                onPlan = { push(Page.PlanTrip) },
                onTrips = { push(Page.TripResults) }
            )


            Page.PlanTrip -> com.hmj.twotone.ui.PlanTripScreen(
                onPickFrom = { push(Page.PickTripStation("from")) },
                onPickTo = { push(Page.PickTripStation("to")) },
                onSearch = { push(Page.TripResults) },
                onBack = ::pop
            )

            is Page.PickTripStation -> com.hmj.twotone.ui.AddStationScreen(
                onBack = ::pop,
                title = if (page.which == "from") "from" else "to",
                onPick = { s ->
                    if (page.which == "from") com.hmj.twotone.ui.TripDraft.from = s else com.hmj.twotone.ui.TripDraft.to = s
                    pop()
                }
            )

            Page.TripResults -> com.hmj.twotone.ui.TripResultsScreen(onTrip = { chosenTrip = it; push(Page.TripDetail) }, onBack = ::pop)

            Page.TripDetail -> {
                val t = chosenTrip
                if (t != null) com.hmj.twotone.ui.TripDetailScreen(t, onBack = ::pop)
                else com.hmj.twotone.ui.PageColumn { com.hmj.twotone.ui.PageHeader("trip", ::pop); com.hmj.twotone.ui.Hint("Search again to see this trip.") }
            }

            is Page.Departures -> com.hmj.twotone.ui.DeparturesScreen(com.hmj.twotone.trains.Station(page.code, page.name, page.short), onBack = ::pop)

            Page.AddStation -> com.hmj.twotone.ui.AddStationScreen(onBack = ::pop)

            Page.NsKey -> com.hmj.twotone.ui.NsKeyScreen(onBack = ::pop)

            Page.AddPlace -> com.hmj.twotone.ui.AddPlaceScreen(onBack = ::pop)

            is Page.AlarmEdit -> AlarmEditScreen(page.id, onDone = ::pop, onBack = ::pop)

            Page.Timer -> TimerScreen(onBack = ::pop)

            Page.Stopwatch -> StopwatchScreen(onBack = ::pop)

            is Page.Fonts -> FontsScreen(prefs, onBack = ::pop)

            Page.KohiLink -> com.hmj.twotone.ui.KohiLinkScreen(onLinked = { pop(); stack.removeAll { it == Page.Coffee }; push(Page.Coffee) }, onBack = ::pop)

            Page.Coffee -> if (com.hmj.twotone.coffee.KohiLink.linked(this)) com.hmj.twotone.ui.KohiScreen(
                onBack = ::pop,
                onUnlinked = { pop(); push(Page.Coffee) }
            ) else CoffeeScreen(
                store = coffee,
                onNewBrew = { push(Page.NewBrew) },
                onBeans = { push(Page.Beans) },
                onBrew = { push(Page.BrewDetail(it)) },
                onBack = ::pop,
                onUseCoffeeApp = { push(Page.KohiLink) }
            )

            Page.Beans -> BeansScreen(
                store = coffee,
                onImport = { push(Page.ImportBean) },
                onAdd = { beanDraft = null; push(Page.BeanEdit(System.currentTimeMillis())) },
                onBean = { beanDraft = null; push(Page.BeanEdit(it)) },
                onBack = ::pop
            )

            Page.ImportBean -> ImportBeanScreen(
                onImported = { bean ->
                    beanDraft = bean
                    pop()
                    push(Page.BeanEdit(bean.id))
                },
                onBack = ::pop
            )

            is Page.BeanEdit -> BeanEditScreen(
                store = coffee,
                beanId = page.id,
                draft = beanDraft?.takeIf { it.id == page.id },
                onDone = { beanDraft = null; pop() },
                onBack = ::pop
            )

            Page.NewBrew -> BrewScreen(coffee, onSaved = ::pop, onBack = ::pop)

            is Page.BrewDetail -> BrewDetailScreen(
                store = coffee,
                brewId = page.id,
                onBrewAgain = { pop(); push(Page.NewBrew) },
                onDeleted = ::pop,
                onBack = ::pop
            )

            Page.WeatherPlace -> WeatherPlaceScreen(
                onPicked = { setPlace(it) },
                onBack = ::pop
            )

            Page.Weather -> WeatherScreen(
                forecast = forecast.value,
                hasPlace = prefs.place != null,
                loading = weatherLoading.value,
                error = weatherError.value,
                onRefresh = { refreshWeather(force = true) },
                onChangePlace = { push(Page.WeatherPlace) },
                onBack = ::pop
            )

            Page.Music -> MusicScreen(onBack = ::pop, onSettings = { push(Page.MusicSettings) }, onStats = { push(Page.MusicStats) })
            Page.MusicStats -> com.hmj.twotone.ui.MusicStatsScreen(onBack = ::pop)

            Page.MusicSettings -> MusicSettingsScreen(onFolder = { push(Page.MusicFolder) }, onBack = ::pop)

            Page.MusicFolder -> MusicFolderScreen(onBack = ::pop)

            Page.StatusPanel -> com.hmj.twotone.ui.StatusPanelScreen(
                prefs = prefs,
                status = phoneStatus.value,
                onClock = { push(Page.Clock) },
                onNotifications = { push(Page.Notifications) },
                onKompakt = ::openKompaktSettings,
                onBack = ::pop
            )

            Page.Notifications -> com.hmj.twotone.ui.NotificationsScreen(onBack = ::pop)

            Page.AddToHome -> com.hmj.twotone.ui.AddToHomeScreen(
                sections = Section.entries.filter { it.key !in prefs.pinned }.map { it.key to it.label },
                apps = apps.value.filter { it.key !in prefs.pinned }.map { it.key to it.label.lowercase() },
                onAdd = { key -> prefs.setPinned(prefs.pinned + key); pop() },
                onBack = ::pop
            )

            Page.StatusBarSettings -> com.hmj.twotone.ui.StatusBarSettingsScreen(prefs, onBack = ::pop)

            Page.Eink -> com.hmj.twotone.ui.EinkScreen(prefs, onKompakt = ::openKompaktSettings, onBack = ::pop)

            Page.News -> com.hmj.twotone.ui.NewsScreen(
                onStory = { push(Page.Article(it.link, storyId = it.id)) },
                onSaved = { id -> com.hmj.twotone.news.News.savedArticle(id)?.let { push(Page.Article(it.link, savedId = id)) } },
                onSources = { push(Page.NewsSources) },
                onReadLink = { push(Page.NewsLink) },
                onBack = ::pop
            )

            Page.NewsSources -> com.hmj.twotone.ui.NewsSourcesScreen(onBack = ::pop)

            Page.NewsLink -> com.hmj.twotone.ui.NewsLinkScreen(onRead = { pop(); push(Page.Article(it)) }, onBack = ::pop)

            is Page.Article -> com.hmj.twotone.ui.ArticleScreen(page.link, page.storyId, page.savedId, onBack = ::pop)

            Page.Books -> BooksScreen(onOpen = { push(Page.Reader(it)) }, onBack = ::pop)

            is Page.Reader -> ReaderScreen(page.bookId, onBack = ::pop)

            Page.Notes -> NotesScreen(
                notes,
                onOpen = { push(Page.NoteEdit(it)) },
                onRecord = { push(Page.NoteRecord) },
                onPlace = { push(Page.NotesPlace) },
                onBack = ::pop
            )

            Page.NoteRecord -> com.hmj.twotone.ui.RecordScreen(notes, onSaved = { pop(); push(Page.NoteEdit(it)) }, onBack = ::pop)

            Page.NotesPlace -> com.hmj.twotone.ui.NotesPlaceScreen(notes, onBack = ::pop)

            is Page.Shared -> com.hmj.twotone.ui.SharedScreen(
                text = page.text,
                subject = page.subject,
                onRead = { url -> pop(); push(Page.Article(url)) },
                onNote = { title, body ->
                    lifecycleScope.launch {
                        val n = withContext(Dispatchers.IO) { notes.reload(); notes.create(title, body) }
                        pop(); push(Page.Notes); push(Page.NoteEdit(n.path))
                    }
                },
                onBack = ::pop
            )

            is Page.NoteEdit -> NoteEditScreen(notes, page.path, onBack = ::pop)

            Page.Phone -> PhoneScreen(onBack = ::pop)

            Page.Calendar -> CalendarScreen(onBack = ::pop)
        }
    }

    // ---- navigation ---------------------------------------------------------

    private fun push(p: Page) { stack.add(p) }

    private fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }

    private fun goHome() {
        stack.clear()
        stack.add(Page.Home)
    }

    /** Opens the app chosen for [s], or the built-in version when none is chosen (or it was uninstalled). */
    private fun openSection(s: Section) {
        val app = prefs.sectionApp(s)?.let { key -> apps.value.firstOrNull { it.key == key } }
        if (app != null) {
            launchApp(app)
            return
        }
        push(
            when (s) {
                Section.PHONE -> Page.Phone
                Section.MUSIC -> Page.Music
                Section.NOTES -> Page.Notes
                Section.CALENDAR -> Page.Calendar
                Section.WEATHER -> if (prefs.place == null) Page.WeatherPlace else Page.Weather
                Section.COFFEE -> Page.Coffee
                Section.CLOCK -> Page.Clock
                Section.BOOKS -> Page.Books
                Section.NEWS -> Page.News
                Section.TRAINS -> Page.Trains
            }
        )
    }

    /** Search: every kind of thing, best matches (names starting with it) first. */
    private suspend fun searchEverything(q: String): List<com.hmj.twotone.ui.Found> {
        val out = mutableListOf<com.hmj.twotone.ui.Found>()
        fun rank(s: String) = if (s.startsWith(q, true)) 0 else 1
        apps.value.map { it to prefs.nameOf(it) }
            .filter { (a, n) -> n.contains(q, true) || a.label.contains(q, true) }
            .sortedBy { rank(it.second) }.take(12)
            .forEach { (a, n) -> out += com.hmj.twotone.ui.Found("app", n.lowercase()) { launchApp(a) } }
        Section.entries.filter { it.label.contains(q, true) }
            .forEach { s -> out += com.hmj.twotone.ui.Found("section", s.label) { openSection(s) } }
        com.hmj.twotone.ui.searchContacts(this, q).forEach { (name, number) ->
            out += com.hmj.twotone.ui.Found("contact", name.lowercase()) {
                openIntent(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
            }
        }
        if (notes.notes.isEmpty()) try { notes.reload() } catch (e: Exception) { }
        notes.notes.filter { it.title.contains(q, true) || it.text.contains(q, true) }
            .sortedBy { rank(it.title) }.take(15)
            .forEach { n -> out += com.hmj.twotone.ui.Found(if (n.isList) "list" else "note", n.title) { push(Page.Notes); push(Page.NoteEdit(n.path)) } }
        com.hmj.twotone.music.Music.tracks.filter { it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true) }
            .take(15).forEachIndexed { _, t ->
                out += com.hmj.twotone.ui.Found("song", "${t.title.lowercase()} · ${t.artist.lowercase()}") {
                    com.hmj.twotone.music.Music.play(this, listOf(t), 0); push(Page.Music)
                }
            }
        com.hmj.twotone.books.Library.load(this)
        com.hmj.twotone.books.Library.books.filter { it.title.contains(q, true) || it.author.contains(q, true) }
            .forEach { b -> out += com.hmj.twotone.ui.Found("book", b.title.lowercase()) { push(Page.Books); push(Page.Reader(b.id)) } }
        com.hmj.twotone.news.News.load(this)
        com.hmj.twotone.news.News.saved.filter { it.title.contains(q, true) }.take(10)
            .forEach { a -> out += com.hmj.twotone.ui.Found("saved story", a.title) { push(Page.Article(a.link, savedId = a.id)) } }
        return out
    }

    private fun homeRows(): List<HomeRow> {
        val byKey = apps.value.associateBy { it.key }
        val rows = prefs.pinned.mapNotNull { k ->
            val s = Section.fromKey(k)
            when {
                s != null -> HomeRow(k, s.label) { openSection(s) }
                byKey[k] != null -> byKey.getValue(k).let { a -> HomeRow(k, prefs.nameOf(a).lowercase()) { launchApp(a) } }
                else -> null
            }
        }
        return rows + HomeRow("_apps", "apps") { push(Page.Apps) } + HomeRow("_settings", "settings") { push(Page.Settings) }
    }

    private fun labelOf(key: String): String =
        Section.fromKey(key)?.label
            ?: apps.value.firstOrNull { it.key == key }?.let { prefs.nameOf(it).lowercase() }
            ?: "(app not installed)"

    private fun handlerName(s: Section): String {
        val key = prefs.sectionApp(s) ?: return "built-in"
        return apps.value.firstOrNull { it.key == key }?.label?.lowercase() ?: "built-in"
    }

    // ---- lifecycle ----------------------------------------------------------

    override fun onStart() {
        super.onStart()
        Minute.update(all = true)
        Visible.on = true
        com.hmj.twotone.notify.Notifications.catchUp()
        com.hmj.twotone.music.Music.catchUp()
        registerReceiver(batteryReceiver, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }

    override fun onStop() {
        Visible.on = false
        com.hmj.twotone.media.OtherPlayers.stop()
        try { unregisterReceiver(batteryReceiver) } catch (e: Exception) { }
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
        Minute.update(all = true)
        // Take the other app's playlists if they're newer (Music Wheel ↔ Two Tone). Each app also
        // hands its changes over by itself, and asking starts the other app when KompaktOS has
        // closed it, so this is only a check now and then.
        val sinceBoot = android.os.SystemClock.elapsedRealtime()
        if (partnerAskedAt == 0L || sinceBoot - partnerAskedAt > 30 * 60_000L) {
            partnerAskedAt = sinceBoot
            val appCtx = applicationContext
            Thread {
                com.hmj.twotone.music.Playlists.sync(appCtx)
                com.hmj.twotone.music.Listening.sync(appCtx, force = false)
            }.start()
        }
        if (leftForAnotherApp && prefs.refreshMode >= 1) refreshPhase.intValue = 1
        applyStatusBar()
        updateStatus()
        leftForAnotherApp = false
        if (appsChanged) reloadApps()
        refreshWeather(force = false)
        refreshHomeEvents()
        com.hmj.twotone.media.OtherPlayers.start(this)
        lifecycleScope.launch(Dispatchers.IO) { com.hmj.twotone.backup.Backup.dailyIfDue(this@MainActivity) }
    }

    /** When Music Wheel was last asked for its playlists (time since the phone started). */
    private var partnerAskedAt = 0L

    /** Whether apps were installed, updated or removed since the list was last read. */
    private var appsChanged = true

    /** Android says when an app comes, goes or changes, so the list isn't read again on every return home. */
    private val appsCallback = object : android.content.pm.LauncherApps.Callback() {
        private fun changed() { appsChanged = true; if (Visible.on) reloadApps() }
        override fun onPackageAdded(packageName: String?, user: android.os.UserHandle?) = changed()
        override fun onPackageRemoved(packageName: String?, user: android.os.UserHandle?) = changed()
        override fun onPackageChanged(packageName: String?, user: android.os.UserHandle?) = changed()
        override fun onPackagesAvailable(packageNames: Array<out String>?, user: android.os.UserHandle?, replacing: Boolean) = changed()
        override fun onPackagesUnavailable(packageNames: Array<out String>?, user: android.os.UserHandle?, replacing: Boolean) = changed()
    }

    private fun reloadApps() {
        appsChanged = false
        lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) { loadApps(this@MainActivity) }
            apps.value = list
            setUpHomeList(list)
        }
    }

    override fun onDestroy() {
        getSystemService(android.content.pm.LauncherApps::class.java).unregisterCallback(appsCallback)
        super.onDestroy()
    }

    /** Maps was taken out: free the space its map file (up to 850 MB) and cache used. */
    private fun removeOldMaps() {
        val sp = getSharedPreferences("twotone_maps", MODE_PRIVATE)
        if (sp.getBoolean("removed", false)) return
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { java.io.File(getExternalFilesDir(null), "maps").deleteRecursively() }
            runCatching { cacheDir.listFiles()?.filter { it.name.contains("twotone-map") }?.forEach { it.deleteRecursively() } }
            // A map moved to the SD card or another folder
            sp.getString("mapUri", null)?.let { u ->
                runCatching { android.provider.DocumentsContract.deleteDocument(contentResolver, Uri.parse(u)) }
            }
            sp.edit().clear().putBoolean("removed", true).apply()
        }
    }

    /** Pressing the home button always lands on the home page. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Home button → home; the music or alarm notification → that page. */
    // Home going back to the focus clock, with a safety catch: if it would happen over and over
    // (another screen fighting it), it stops and the clock is let go.
    private val homeRedirects = ArrayDeque<Long>()
    private fun homeRedirectAllowed(): Boolean {
        val now = System.currentTimeMillis()
        while (homeRedirects.isNotEmpty() && now - homeRedirects.first() > 15_000L) homeRedirects.removeFirst()
        if (homeRedirects.size >= 3) {
            com.hmj.twotone.clock.AlarmStore.setClockHeld(this, false)
            homeRedirects.clear()
            return false
        }
        homeRedirects.addLast(now)
        return true
    }

    /**
     * Opens Android's notification shade, as a swipe down would. Phones that don't allow this
     * get Android's own status bar for a few seconds instead, to swipe down from.
     */
    private fun openSystemShade(settings: Boolean = false) {
        val opened = try {
            @android.annotation.SuppressLint("WrongConstant")
            val sb = getSystemService("statusbar")
            sb!!.javaClass.getMethod(if (settings) "expandSettingsPanel" else "expandNotificationsPanel").invoke(sb)
            true
        } catch (e: Throwable) { false }
        if (!opened) {
            val c = WindowCompat.getInsetsController(window, window.decorView)
            c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
            window.decorView.postDelayed({ if (prefs.ownStatusBar) applyStatusBar() }, 5_000)
        }
    }

    private fun handleIntent(intent: Intent?) {
        when {
            intent == null -> Unit
            // Home pressed while the focus clock is held: straight back to the clock.
            intent.hasCategory(Intent.CATEGORY_HOME) && com.hmj.twotone.clock.AlarmStore.clockHeld(this) && homeRedirectAllowed() ->
                com.hmj.twotone.ui.openFullScreenTimer(this)
            intent.action == ACTION_OPEN_MUSIC -> { goHome(); push(Page.Music) }
            intent.action == ACTION_OPEN_CLOCK -> { goHome(); push(Page.Clock) }
            // "Share → Two Tone" from a browser: read the page as text
            // Shared from another app: read a link as text, or keep anything as a note
            intent.action == Intent.ACTION_SEND -> {
                val shared = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
                if (shared.isNotBlank()) { goHome(); push(Page.Shared(shared, subject)) }
            }
            intent.hasCategory(Intent.CATEGORY_HOME) -> goHome()
        }
    }

    companion object {
        const val ACTION_OPEN_MUSIC = "com.hmj.twotone.OPEN_MUSIC"
        const val ACTION_OPEN_CLOCK = "com.hmj.twotone.OPEN_CLOCK"
    }

    /** Volume keys turn pages on list screens, when that setting is on. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // Not on home (volume should stay volume there) and not in music (the wheel has the list).
        val onList = PageKeys.listening > 0 && stack.last() != Page.Music && stack.last() != Page.Home
        // In a book the volume keys always turn pages.
        if ((prefs.volumePaging && onList) || (stack.last() is Page.Reader && PageKeys.listening > 0)) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN -> { PageKeys.turns.tryEmit(1); return true }
                KeyEvent.KEYCODE_VOLUME_UP -> { PageKeys.turns.tryEmit(-1); return true }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    // ---- apps ---------------------------------------------------------------

    private fun launchApp(app: AppEntry) {
        openIntent(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(ComponentName(app.pkg, app.cls))
                .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        )
    }

    private fun openIntent(intent: Intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            leftForAnotherApp = true
        } catch (e: Exception) {
            Toast.makeText(this, "That can't be opened on this phone.", Toast.LENGTH_SHORT).show()
        }
    }

    /** Android's own picker, so any launcher can be the home screen again. */
    private fun chooseHomeApp() {
        try {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (e: Exception) {
            openIntent(Intent(Settings.ACTION_SETTINGS))
        }
    }

    /**
     * First run: phone, messages, coffee, music, camera, notes, calendar, weather.
     * After an update, any section that is new since last time is added to the top once;
     * sections you removed before stay removed.
     */
    private fun setUpHomeList(list: List<AppEntry>) {
        if (list.isEmpty()) return
        val allIds = Section.entries.map { it.id }.toSet()
        if (!prefs.hasSavedHomeList) {
            fun appFor(intent: Intent): String? {
                val pkg = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                    ?.activityInfo?.packageName
                return list.firstOrNull { it.pkg == pkg }?.key
            }
            val messages = appFor(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))
            val camera = appFor(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            prefs.setPinned(
                listOfNotNull(
                    Section.PHONE.key, messages, Section.COFFEE.key, Section.MUSIC.key, camera,
                    Section.NOTES.key, Section.CALENDAR.key, Section.WEATHER.key
                ).distinct()
            )
        } else {
            val seen = prefs.seenSections()
            val fresh = Section.entries.filter { it != Section.CLOCK && it.id !in seen && it.key !in prefs.pinned }.map { it.key }
            if (fresh.isNotEmpty()) prefs.setPinned(fresh + prefs.pinned)
        }
        prefs.markSectionsSeen(allIds)
    }

    // ---- weather and calendar ----------------------------------------------

    /** The hour the forecast on screen was read for: its list of hours starts there. */
    private var weatherHour = -1L
    private fun hourNow() = System.currentTimeMillis() / 3_600_000L

    private fun loadCachedWeather() {
        // Already read, and nothing in it has moved on
        if (forecast.value?.fetchedAt == prefs.weatherFetchedAt && weatherHour == hourNow()) return
        weatherHour = hourNow()
        val raw = prefs.weatherRaw ?: return
        val place = prefs.place ?: return
        forecast.value = try { WeatherApi.parse(raw, place.name, prefs.weatherFetchedAt) } catch (e: Exception) { null }
    }

    private fun setPlace(p: Place) {
        prefs.setPlace(p)
        forecast.value = null
        pop()
        if (stack.last() != Page.Weather && stack.last() != Page.Settings) push(Page.Weather)
        refreshWeather(force = true)
    }

    /** Fetches at most every 30 minutes unless [force] is set. */
    private fun refreshWeather(force: Boolean) {
        val place = prefs.place ?: return
        if (!force && System.currentTimeMillis() - prefs.weatherFetchedAt < 30 * 60 * 1000) {
            loadCachedWeather()
            // A cache from an older version may not read; then fetch fresh.
            if (forecast.value != null) return
        }
        if (weatherLoading.value) return
        weatherLoading.value = true
        weatherError.value = null
        lifecycleScope.launch {
            try {
                val now = System.currentTimeMillis()
                // "Where the phone is" follows the phone: the latest position it knows, each time.
                val where = if (place.name == "here") WeatherApi.lastKnownLocation(this@MainActivity)
                    ?.let { place.copy(lat = it.latitude, lon = it.longitude) } ?: place else place
                val raw = withContext(Dispatchers.IO) { WeatherApi.fetchForecast(where) }
                val parsed = withContext(Dispatchers.Default) { WeatherApi.parse(raw, place.name, now) }
                prefs.saveWeather(raw, now)
                weatherHour = hourNow()
                forecast.value = parsed
            } catch (e: Exception) {
                weatherError.value = WeatherApi.explain(e)
            } finally {
                weatherLoading.value = false
            }
        }
    }

    private fun refreshHomeEvents() {
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) { homeEvents.value = null; return }
        lifecycleScope.launch {
            val now = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val endOfTomorrow = LocalDate.now().plusDays(2).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            homeEvents.value = withContext(Dispatchers.IO) { loadEvents(this@MainActivity, now, endOfTomorrow) }
        }
    }

    @Suppress("DEPRECATION")
    private fun colourSystemBars(p: Palette) {
        window.statusBarColor = p.paper.toArgb()
        window.navigationBarColor = p.paper.toArgb()
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(p.paper.toArgb()))
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = p.paper.luminance() > 0.5f
            isAppearanceLightNavigationBars = p.paper.luminance() > 0.5f
        }
    }
}
