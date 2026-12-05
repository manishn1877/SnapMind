package app.snapmind.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class NoteMode(val label: String, val explanation: String) {
    AUTOMATIC("Automatic", "Notes and watchlist entries are created as screenshots arrive. Uncertain matches still ask."),
    SUGGESTION("Suggestion", "SnapMind proposes notes and entries; nothing is added until you approve."),
    MANUAL("Manual", "Screenshots are indexed for search only. Notes are made when you ask."),
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class Prefs(
    val noteMode: NoteMode = NoteMode.SUGGESTION,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val gridColumns: Int = 3,
    val notifyOnScreenshot: Boolean = true,
    val bubbleAction: Boolean = false,
    val initialScanDone: Boolean = false,
)

class Settings(context: Context) {
    private val store = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())
    val prefs: StateFlow<Prefs> get() = state
    val current: Prefs get() = state.value

    private fun read() = Prefs(
        noteMode = NoteMode.entries.firstOrNull { it.name == store.getString("noteMode", null) } ?: NoteMode.SUGGESTION,
        theme = ThemeMode.entries.firstOrNull { it.name == store.getString("theme", null) } ?: ThemeMode.SYSTEM,
        dynamicColor = store.getBoolean("dynamicColor", true),
        gridColumns = store.getInt("gridColumns", 3).coerceIn(2, 6),
        notifyOnScreenshot = store.getBoolean("notify", true),
        bubbleAction = store.getBoolean("bubble", false),
        initialScanDone = store.getBoolean("initialScanDone", false),
    )

    @Synchronized
    fun update(change: (Prefs) -> Prefs) {
        val p = change(state.value)
        store.edit()
            .putString("noteMode", p.noteMode.name)
            .putString("theme", p.theme.name)
            .putBoolean("dynamicColor", p.dynamicColor)
            .putInt("gridColumns", p.gridColumns)
            .putBoolean("notify", p.notifyOnScreenshot)
            .putBoolean("bubble", p.bubbleAction)
            .putBoolean("initialScanDone", p.initialScanDone)
            .apply()
        state.value = p
    }
}
