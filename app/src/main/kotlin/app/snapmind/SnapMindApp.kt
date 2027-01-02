package app.snapmind

import android.app.Application
import app.snapmind.update.UpdateWorker
import app.snapmind.update.UpdateMonitor
import android.content.Context
import android.util.Log
import android.widget.Toast
import app.snapmind.ai.AiStore
import app.snapmind.ai.AiWorker
import app.snapmind.lookup.LookupWorker
import app.snapmind.data.AppDatabase
import app.snapmind.data.NoteMode
import app.snapmind.data.Repository
import app.snapmind.data.Settings
import app.snapmind.processing.Notifications
import app.snapmind.processing.Work
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SnapMindApp : Application() {
    val settings by lazy { Settings(this) }
    val ai by lazy { AiStore(this) }
    val repository by lazy { Repository(AppDatabase.create(this)) }

    /** Outlives screens, so a save is not cancelled by navigating away. Failures are shown, not swallowed. */
    val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, e ->
            Log.e("SnapMind", "Operation failed", e)
            Toast.makeText(this, "Something went wrong: ${e.message ?: e.javaClass.simpleName}", Toast.LENGTH_LONG).show()
        },
    )

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        scope.launch { Work.ensureScheduled(this@SnapMindApp) }
        UpdateWorker.apply(this, settings.current.autoUpdateCheck)
        scope.launch { UpdateMonitor.checkAutomatically(this@SnapMindApp, onlyIfDue = true) }
        scope.launch {
            repository.purgeOldTrash()
            if (!settings.current.filledV031 && settings.current.noteMode != NoteMode.MANUAL) { repository.fillNotes(); settings.update { it.copy(filledV031 = true) } }
            if (!settings.current.tidiedV3) { repository.tidyAutoNotes(); settings.update { it.copy(tidiedV3 = true) } }
            // Sort screenshots read by earlier versions into anime, movies, shows and words, once.
            if (!settings.current.sortedV036 && settings.current.noteMode != NoteMode.MANUAL) { repository.fillTopics(settings.current.askBeforeAdding, settings.current.detectVocabulary); settings.update { it.copy(sortedV036 = true) } }
            if (!settings.current.cleanedV037) { repository.recleanText(); settings.update { it.copy(cleanedV037 = true) } }
            // Start afresh in case an earlier run is stuck waiting to retry.
            if (repository.shots.pending(1).isNotEmpty()) Work.readText(this@SnapMindApp, restart = true)
            LookupWorker.enqueue(this@SnapMindApp)
            AiWorker.enqueue(this@SnapMindApp)
        }
    }
}

val Context.app: SnapMindApp get() = applicationContext as SnapMindApp
