package app.snapmind.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class NoteMode(val label: String, val explanation: String) {
    AUTOMATIC("Automatic", "Anime, movies, shows and words are added as screenshots arrive, and notes only for screenshots clearly about one thing. Anything unclear is left alone."),
    /** Retired in 0.3.0; stored values are read as AUTOMATIC. */
    SUGGESTION("Suggestion", "Retired"),
    MANUAL("Manual", "Screenshots are indexed for search only. Notes are made when you ask."),
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class Prefs(
    val noteMode: NoteMode = NoteMode.AUTOMATIC,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val gridColumns: Int = 3,
    val notifyOnScreenshot: Boolean = true,
    val bubbleAction: Boolean = false,
    val initialScanDone: Boolean = false,
    /** 0 = system/dynamic colours, 1.. = a fixed accent from [Accents]. */
    val accent: Int = 0,
    val compact: Boolean = false,
    val reduceAnimations: Boolean = false,
    /** Classifications below this confidence go to the review queue. */
    val confidenceThreshold: Float = 0.5f,
    val detectVocabulary: Boolean = true,
    val autoUpdateCheck: Boolean = false,
    val includePrerelease: Boolean = false,
    val lastUpdateCheck: Long = 0,
    val notifiedVersion: String = "",
    val availableVersion: String = "",
    val notesSort: String = "UPDATED",
    /** Keep screenshots that became watchlist entries out of the main gallery stream (they stay in the Watch album). */
    val tuckWatchShots: Boolean = true,
    val tidiedV3: Boolean = false,
    val filledV031: Boolean = false,
    val sortedV036: Boolean = false,
    val cleanedV037: Boolean = false,
    /** Online name lookup: "" not asked yet, "on" or "off". */
    val lookup: String = "",
    val askBeforeAdding: Boolean = false,
    /** Name of an [app.snapmind.processing.OcrScript]. */
    val ocrScript: String = "LATIN",
)

class Settings(context: Context) {
    private val store = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())
    val prefs: StateFlow<Prefs> get() = state
    val current: Prefs get() = state.value

    private fun read() = Prefs(
        noteMode = NoteMode.entries.firstOrNull { it.name == store.getString("noteMode", null) }?.takeIf { it != NoteMode.SUGGESTION } ?: NoteMode.AUTOMATIC,
        theme = ThemeMode.entries.firstOrNull { it.name == store.getString("theme", null) } ?: ThemeMode.SYSTEM,
        dynamicColor = store.getBoolean("dynamicColor", true),
        gridColumns = store.getInt("gridColumns", 3).coerceIn(2, 6),
        notifyOnScreenshot = store.getBoolean("notify", true),
        bubbleAction = store.getBoolean("bubble", false),
        initialScanDone = store.getBoolean("initialScanDone", false),
        accent = store.getInt("accent", 0).coerceIn(0, 5),
        compact = store.getBoolean("compact", false),
        reduceAnimations = store.getBoolean("reduceAnimations", false),
        confidenceThreshold = store.getFloat("confidence", 0.5f).coerceIn(0.2f, 0.9f),
        detectVocabulary = store.getBoolean("detectVocabulary", true),
        autoUpdateCheck = store.getBoolean("autoUpdateCheck", false),
        includePrerelease = store.getBoolean("includePrerelease", false),
        lastUpdateCheck = store.getLong("lastUpdateCheck", 0),
        notifiedVersion = store.getString("notifiedVersion", "") ?: "",
        availableVersion = store.getString("availableVersion", "") ?: "",
        notesSort = store.getString("notesSort", "UPDATED") ?: "UPDATED",
        tuckWatchShots = store.getBoolean("tuckWatchShots", true),
        tidiedV3 = store.getBoolean("tidiedV3", false),
        filledV031 = store.getBoolean("filledV031", false),
        sortedV036 = store.getBoolean("sortedV036", false),
        cleanedV037 = store.getBoolean("cleanedV037", false),
        lookup = store.getString("lookup", "").orEmpty(),
        askBeforeAdding = store.getBoolean("askBeforeAdding", false),
        ocrScript = store.getString("ocrScript", "LATIN") ?: "LATIN",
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
            .putInt("accent", p.accent).putBoolean("compact", p.compact).putBoolean("reduceAnimations", p.reduceAnimations)
            .putFloat("confidence", p.confidenceThreshold).putBoolean("detectVocabulary", p.detectVocabulary)
            .putBoolean("autoUpdateCheck", p.autoUpdateCheck).putBoolean("includePrerelease", p.includePrerelease)
            .putString("availableVersion", p.availableVersion).putLong("lastUpdateCheck", p.lastUpdateCheck).putString("notifiedVersion", p.notifiedVersion).putString("notesSort", p.notesSort).putBoolean("tuckWatchShots", p.tuckWatchShots).putBoolean("tidiedV3", p.tidiedV3).putBoolean("filledV031", p.filledV031).putBoolean("askBeforeAdding", p.askBeforeAdding)
            .putString("ocrScript", p.ocrScript)
            .putBoolean("sortedV036", p.sortedV036)
            .putBoolean("cleanedV037", p.cleanedV037)
            .putString("lookup", p.lookup)
            .apply()
        state.value = p
    }
}
