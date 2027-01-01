package app.snapmind.ai

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.snapmind.app
import app.snapmind.core.AiReading
import app.snapmind.core.Category
import app.snapmind.core.CommentAnswers
import app.snapmind.data.Repository
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

object AiRunner {
    /** Screenshots that are likely private are never sent. */
    private val private = setOf(Category.CHATS, Category.PAYMENTS, Category.DOCUMENTS)

    data class Outcome(val sent: Int, val more: Boolean)

    /** Reads up to [limit] screenshots that the AI has not seen. Stops at the first service error. */
    suspend fun run(repo: Repository, store: AiStore, transport: AiTransport, askFirst: Boolean, limit: Int, pauseMillis: Long = 0): Outcome {
        val done = store.done()
        var sent = 0
        for (shot in repo.shots.all()) {
            val config = store.current
            // Checked each time, so turning AI off stops it at once.
            if (!config.enabled) break
            if (shot.hidden || shot.missing || shot.id.toString() in done || Category.from(shot.category) in private) continue
            val text = repo.textOf(shot.id) ?: continue
            // Too little to say anything, or already answered on the phone.
            if (text.length < 20 || CommentAnswers.find(text) != null) continue
            if (sent >= limit) return Outcome(sent, true)
            val key = store.apiKey() ?: throw AiException("Enter the API key again", retry = false)
            if (sent > 0) delay(pauseMillis)
            val reply = withContext(Dispatchers.IO) { transport.ask(config, key, text) }
            sent++
            AiReading.parse(reply, text)?.let { repo.addAiFinding(shot.id, it, askFirst) }
            store.markDone(shot.id)
        }
        return Outcome(sent, false)
    }
}

class AiWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        if (!app.ai.current.enabled) return Result.success()
        return try {
            // Paced to stay within free usage limits.
            val outcome = AiRunner.run(app.repository, app.ai, HttpAiTransport, app.settings.current.askBeforeAdding, limit = 10, pauseMillis = 4_000)
            app.ai.setError("")
            if (outcome.more) enqueue(applicationContext)
            Result.success()
        } catch (e: AiException) {
            fail(e.message.orEmpty(), e.retry)
        } catch (e: IOException) {
            Log.w("SnapMind", "AI reading could not connect", e)
            fail("Could not reach the service", true)
        }
    }

    private fun fail(message: String, retry: Boolean): Result {
        applicationContext.app.ai.setError(message)
        return if (retry && runAttemptCount < 5) Result.retry() else Result.success()
    }

    companion object {
        private const val NAME = "ai-read"

        fun enqueue(context: Context) {
            if (!context.app.ai.current.enabled) return
            WorkManager.getInstance(context).enqueueUniqueWork(
                NAME, ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<AiWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build(),
            )
        }

        fun cancel(context: Context) { WorkManager.getInstance(context).cancelUniqueWork(NAME) }
    }
}
