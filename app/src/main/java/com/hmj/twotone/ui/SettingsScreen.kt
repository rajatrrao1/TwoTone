package com.hmj.twotone.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.hmj.twotone.Prefs

private class Setting(val label: String, val trailing: String, val action: () -> Unit)

@Composable
fun SettingsScreen(
    prefs: Prefs,
    onEditHomeList: () -> Unit,
    onSections: () -> Unit,
    onStatusBar: () -> Unit,
    onBackup: () -> Unit,
    onEink: () -> Unit,
    onMusicSettings: () -> Unit,
    onFonts: (FontSlot) -> Unit,
    onWeatherPlace: () -> Unit,

    onChooseHomeApp: () -> Unit,
    onAndroidSettings: () -> Unit,
    onBack: () -> Unit
) {
    val sizes = TEXT_SIZES.map { it.first }
    val clock = ClockStyle.of(prefs.clock)
    fun onOff(b: Boolean) = if (b) "on" else "off"

    val rows = listOf(
        Setting("home list", "▸", onEditHomeList),
        Setting("sections", "▸", onSections),
        Setting("music", "▸", onMusicSettings),
        Setting("status bar", if (prefs.ownStatusBar) "launcher's" else "android's", onStatusBar),
        Setting("e-ink", "▸", onEink),
        Setting("backup", "▸", onBackup),
        Setting("font", fontLabel(prefs.font)) { onFonts(FontSlot.LARGE) },
        Setting("your font file is a pixel font", onOff(prefs.pixelSnap)) { prefs.setPixelSnap(!prefs.pixelSnap) },
        Setting("text size", sizes[prefs.textSize.coerceIn(0, sizes.lastIndex)]) { prefs.setTextSize((prefs.textSize + 1) % sizes.size) },
        Setting("clock", clock.label) {
            val all = ClockStyle.entries
            prefs.setClock(all[(all.indexOf(clock) + 1) % all.size].id)
        },
        Setting("charging clock", listOf("off", "at night", "always")[prefs.chargingClock.coerceIn(0, 2)]) {
            prefs.setChargingClock((prefs.chargingClock + 1) % 3)
        },
        Setting("colours", listOf("light", "dark", "like the phone")[prefs.colours.coerceIn(0, 2)]) {
            prefs.setColours((prefs.colours + 1) % 3)
        },
        Setting("theme", themesFor(isEInkDevice).firstOrNull { it.id == prefs.theme }?.label ?: "black and white") {
            // Only themes this screen shows clearly (see themesFor).
            val list = themesFor(isEInkDevice)
            val i = list.indexOfFirst { it.id == prefs.theme }
            prefs.setTheme(list[(i + 1) % list.size].id)
        },
        Setting("depth", when (prefs.depth) { 2 -> "2-bit · smooth, four tones"; 8 -> "8-bit · smooth, colour"; else -> "1-bit · pixels, two colours" }) {
            prefs.setDepth(when (prefs.depth) { 1 -> 2; 2 -> 8; else -> 1 })
        },
        Setting("home layout", if (prefs.homeLayout == "cards") "cards" else "ledger") {
            prefs.setHomeLayout(if (prefs.homeLayout == "cards") "ledger" else "cards")
        },
        *(if (prefs.homeLayout == "cards") arrayOf(
            Setting("small card", HomeWidget.of(prefs.homeSmall, HomeWidget.CLOCK).label) {
                val l = HomeWidget.small; val i = l.indexOf(HomeWidget.of(prefs.homeSmall, HomeWidget.CLOCK))
                prefs.setHomeSmall(l[(i + 1) % l.size].id)
            },
            Setting("wide card", HomeWidget.of(prefs.homeWide, HomeWidget.NOTES).label) {
                val l = HomeWidget.wide; val i = l.indexOf(HomeWidget.of(prefs.homeWide, HomeWidget.NOTES))
                prefs.setHomeWide(l[(i + 1) % l.size].id)
            }
        ) else emptyArray()),
        Setting("weather on home", onOff(prefs.showWeather)) { prefs.setShowWeather(!prefs.showWeather) },
        Setting("calendar on home", onOff(prefs.showCalendar)) { prefs.setShowCalendar(!prefs.showCalendar) },
        Setting("weather place", prefs.place?.name?.substringBefore(",") ?: "none", onWeatherPlace),
        Setting("volume keys turn pages", onOff(prefs.volumePaging)) { prefs.setVolumePaging(!prefs.volumePaging) },
        Setting("choose home screen app", "▸", onChooseHomeApp),
        Setting("android settings", "▸", onAndroidSettings)
    )

    PageColumn {
        PageHeader("settings", onBack)
        PagedList(rows, Modifier.weight(1f)) { s -> ListRow(s.label, trailing = bracket(s.trailing), onPress = s.action) }
    }
}
