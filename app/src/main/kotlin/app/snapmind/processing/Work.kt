package app.snapmind.processing

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.snapmind.ai.AiWorker
import app.snapmind.lookup.LookupRunner
import app.snapmind.lookup.LookupWorker
import app.snapmind.app
import app.snapmind.data.OcrState
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit
import java.time.Duration

object Work {
    const val WATCH = "watch-media"
    const val PERIODIC = "periodic-scan"
    const val SCAN = "scan-now"
    const val OCR = "read-text"

    /** WorkManager persists these requests and restores them after a reboot. */
    fun ensureScheduled(context: Context) {
        val manager = WorkManager.getInstance(context)
        manager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<ScanWorker>(6, TimeUnit.HOURS).build())
        watch(context, ExistingWorkPolicy.KEEP)
    }

    fun watch(context: Context, policy: ExistingWorkPolicy) {
        val constraints = Constraints.Builder()
            .addContentUriTrigger(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true)
            .setTriggerContentUpdateDelay(Duration.ofSeconds(1))
            .setTriggerContentMaxDelay(Duration.ofSeconds(5))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            WATCH, policy,
            OneTimeWorkRequestBuilder<ScanWorker>().setConstraints(constraints)
                .setInputData(Data.Builder().putBoolean("watch", true).build()).build(),
        )
    }

    fun scanNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(SCAN, ExistingWorkPolicy.APPEND_OR_REPLACE, OneTimeWorkRequestBuilder<ScanWorker>().build())
    }

    /** [restart] drops any queued or delayed run and starts afresh. */
    fun readText(context: Context, restart: Boolean = false) {
        WorkManager.getInstance(context).enqueueUniqueWork(OCR, if (restart) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE, OneTimeWorkRequestBuilder<OcrWorker>().build())
    }

    fun cancelReading(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(OCR)
    }
}

class ScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        try {
            val added = Library.sync(applicationContext)
            val firstScan = !app.settings.current.initialScanDone
            if (Library.access(applicationContext) != MediaAccess.NONE) app.settings.update { it.copy(initialScanDone = true) }
            if (!firstScan && app.settings.current.notifyOnScreenshot) {
                val recent = System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(3)
                added.filter { it.dateAdded >= recent }.take(3).forEach { Notifications.detected(applicationContext, it) }
            }
            Work.readText(applicationContext)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SnapMind", "Scan failed", e)
            if (!inputData.getBoolean("watch", false)) return if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
        // A content trigger fires once; queue the next one behind this run.
        if (inputData.getBoolean("watch", false)) Work.watch(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }
}

class OcrWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        val repo = app.repository
        val reader = try {
            Ocr(OcrScript.from(app.settings.current.ocrScript))
        } catch (e: Exception) {
            // Without a recogniser nothing can be read. Say so instead of leaving everything "waiting".
            Log.e("SnapMind", "Text recognition could not start", e)
            for (waiting in repo.shots.pending(Int.MAX_VALUE)) {
                val shot = repo.shots.get(waiting.id) ?: continue
                repo.shots.update(shot.copy(ocrState = OcrState.FAILED, ocrError = "Text reader could not start (${e.javaClass.simpleName})"))
            }
            return Result.failure()
        }
        reader.use { ocr ->
            // Everything waiting is read in this run, and a failing image gets its three tries right away.
            // Handing failures to WorkManager's delayed retry used to leave the whole queue waiting.
            repeat(MAX_ATTEMPTS) {
                for (waiting in repo.shots.pending(Int.MAX_VALUE)) {
                    if (isStopped) return Result.retry()
                    val shot = repo.shots.get(waiting.id) ?: continue
                    try {
                        val result = ocr.read(applicationContext, Uri.parse(shot.uri))
                        repo.ingest(shot.id, result.text, result.boxesJson(), result.hash, app.settings.current.noteMode,
                            app.settings.current.confidenceThreshold.toDouble(), app.settings.current.detectVocabulary, app.settings.current.askBeforeAdding,
                            autoNotes = false, verifyOnline = app.settings.current.lookup == "on")
                        LookupRunner.again(applicationContext, shot.id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("SnapMind", "Text recognition failed for screenshot ${shot.id}", e)
                        val attempts = shot.ocrAttempts + 1
                        repo.shots.update(shot.copy(ocrAttempts = attempts, ocrState = if (attempts >= MAX_ATTEMPTS) OcrState.FAILED else OcrState.PENDING, ocrError = "${e.javaClass.simpleName}: ${e.message.orEmpty().take(120)}"))
                    } catch (e: OutOfMemoryError) {
                        Log.w("SnapMind", "Image too large to read: ${shot.id}", e)
                        repo.shots.update(shot.copy(ocrState = OcrState.FAILED, ocrError = "Image too large to read"))
                    }
                }
            }
        }
        LookupWorker.enqueue(applicationContext)
        AiWorker.enqueue(applicationContext)
        return Result.success()
    }

    private companion object { const val MAX_ATTEMPTS = 3 }
}
