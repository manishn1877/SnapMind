package app.snapmind.lookup

import app.snapmind.core.TitleNormalizer
import app.snapmind.core.ScreenshotAnalyzer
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
import app.snapmind.core.AiFinding
import app.snapmind.core.AiTopic
import app.snapmind.core.Category
import app.snapmind.core.Lookup
import app.snapmind.core.MediaKind
import app.snapmind.data.Repository
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Returns the reply body, or null when the service has nothing under that address (404). */
fun interface LookupTransport {
    fun fetch(url: String, body: String?): String?
}

object HttpLookup : LookupTransport {
    override fun fetch(url: String, body: String?): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "SnapMind (https://github.com/manishn1877/SnapMind)")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("Accept", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            if (code == 404) return null
            if (code !in 200..299) throw IOException("Lookup service answered $code")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}

/** Free public services that need no account or key. Only a possible name or a single word is sent. */
class Services(private val transport: LookupTransport) {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    fun wikipedia(name: String): List<Lookup.Page> {
        val reply = transport.fetch("https://en.wikipedia.org/w/api.php?action=query&format=json&generator=search&gsrlimit=10&prop=description&gsrsearch=${enc(name)}", null) ?: return emptyList()
        return parse { root ->
            val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return@parse emptyList()
            pages.keys().asSequence().map { pages.getJSONObject(it) }.sortedBy { it.optInt("index") }
                .map { Lookup.Page(it.getString("title"), it.optString("description")) }.toList()
        }(reply)
    }

    fun anime(name: String): List<Lookup.Page> {
        val body = JSONObject().put("query", "query(\$s:String){Page(perPage:5){media(search:\$s,type:ANIME){title{romaji english} synonyms}}}")
            .put("variables", JSONObject().put("s", name)).toString()
        val reply = transport.fetch("https://graphql.anilist.co", body) ?: return emptyList()
        return parse { root ->
            val media = root.getJSONObject("data").getJSONObject("Page").getJSONArray("media")
            (0 until media.length()).flatMap { i ->
                val m = media.getJSONObject(i)
                val t = m.getJSONObject("title")
                val other = m.optJSONArray("synonyms")
                val names = listOf("english", "romaji").map { t.optString(it) } + (0 until (other?.length() ?: 0)).map { other!!.optString(it) }
                names.filter { it.isNotBlank() && it != "null" }
                    // "Frieren: Beyond Journey's End" is what people mean by "Frieren".
                    .flatMap { listOf(it, it.substringBefore(':').trim()) }.filter { it.length >= 3 }.distinct()
                    .map { Lookup.Page(it, "an anime listed on AniList") }
            }
        }(reply)
    }

    /** TVmaze (CC BY-SA) knows television series. */
    fun shows(name: String): List<Lookup.Page> {
        val reply = transport.fetch("https://api.tvmaze.com/search/shows?q=${enc(name)}", null) ?: return emptyList()
        return try {
            val found = JSONArray(reply)
            (0 until found.length()).map { i ->
                val show = found.getJSONObject(i).getJSONObject("show")
                val year = show.optString("premiered").take(4).takeIf { y -> y.length == 4 && y.all(Char::isDigit) }
                val anime = show.optString("type") == "Animation" && show.optString("language") == "Japanese"
                val what = if (anime) "a Japanese anime series" else "a television series"
                Lookup.Page(show.getString("name"), what + (year?.let { " first shown in $it" } ?: ""))
            }
        } catch (e: JSONException) {
            throw IOException("Unreadable reply from the lookup service", e)
        }
    }

    fun meaning(word: String): String? {
        val reply = transport.fetch("https://api.dictionaryapi.dev/api/v2/entries/en/${enc(word)}", null) ?: return null
        return try {
            JSONArray(reply).getJSONObject(0).getJSONArray("meanings").getJSONObject(0).getJSONArray("definitions").getJSONObject(0).getString("definition")
        } catch (e: JSONException) {
            null
        }
    }

    private fun <T> parse(read: (JSONObject) -> List<T>): (String) -> List<T> = { reply ->
        try { read(JSONObject(reply)) } catch (e: JSONException) { throw IOException("Unreadable reply from the lookup service", e) }
    }
}

object LookupRunner {
    private val private = setOf(Category.CHATS, Category.PAYMENTS, Category.DOCUMENTS)
    private const val DONE = "lookup"

    private fun topicOf(kind: MediaKind) = when (kind) {
        MediaKind.ANIME -> AiTopic.ANIME
        MediaKind.MOVIE, MediaKind.DOCUMENTARY -> AiTopic.MOVIE
        else -> AiTopic.TV
    }

    /** A screenshot that was read again is looked up again; its words may have changed. */
    fun again(context: Context, shotId: Long) {
        val store = context.getSharedPreferences(DONE, Context.MODE_PRIVATE)
        val done = store.getStringSet("done", emptySet()).orEmpty()
        if (shotId.toString() in done) store.edit().putStringSet("done", done - shotId.toString()).apply()
    }

    fun forget(context: Context) { context.getSharedPreferences(DONE, Context.MODE_PRIVATE).edit().clear().apply() }

    /** Looks up names from up to [limit] screenshots. Returns true when more are waiting. */
    suspend fun run(context: Context, repo: Repository, transport: LookupTransport, enabled: () -> Boolean, askFirst: Boolean, limit: Int, pauseMillis: Long = 0): Boolean {
        val store = context.getSharedPreferences(DONE, Context.MODE_PRIVATE)
        val services = Services(transport)
        var searched = 0
        var failure: IOException? = null
        var failedInARow = 0
        // Screenshots that hit a service error go last, so one bad reply cannot hold up the rest.
        val retrying = store.getStringSet("retry", emptySet()).orEmpty()
        for (shot in repo.shots.all().sortedBy { it.id.toString() in retrying }) {
            if (!enabled()) return false
            val done = store.getStringSet("done", emptySet()).orEmpty()
            if (shot.hidden || shot.missing || shot.id.toString() in done || Category.from(shot.category) in private) continue
            val text = repo.textOf(shot.id) ?: continue
            // Titles the on-phone rules picked out are checked first; lists and comment replies name them.
            val claimed = ScreenshotAnalyzer.analyze(text, shot.displayName).watch?.titles.orEmpty()
                .filter { it.kind != MediaKind.BOOK && it.kind != MediaKind.GAME }
            val claims = claimed.associateBy { TitleNormalizer.key(it.title) }
            val candidates = (claimed.map { Lookup.Candidate(it.title, true) } + Lookup.candidates(text)).distinctBy { TitleNormalizer.key(it.name) }
            val word = if (candidates.isEmpty() || !candidates.first().sure) Lookup.soleWord(text) else null
            var incomplete = false
            // One service being down must not stop the others from being asked.
            suspend fun <T> ask(request: () -> T): T? = try {
                withContext(Dispatchers.IO) { request() }.also { failedInARow = 0 }
            } catch (e: IOException) {
                incomplete = true
                failure = e
                failedInARow++
                null
            }
            if (candidates.isNotEmpty() || word != null) {
                if (searched >= limit) break
                searched++
                var found = false
                for (c in candidates) {
                    if (searched > 1 || c != candidates.first()) delay(pauseMillis / 2)
                    val match = ask { Lookup.match(c.name, services.wikipedia(c.name)) }
                        ?: ask { Lookup.match(c.name, services.anime(c.name)) }
                        ?: ask { Lookup.match(c.name, services.shows(c.name)) }
                    if (match == null) {
                        // Not confirmed anywhere: offered in "to confirm", never added by itself.
                        val claim = claims[TitleNormalizer.key(c.name)]
                        if (claim != null && !incomplete) repo.addAiFinding(shot.id, AiFinding(topicOf(claim.kind), claim.title, "", false), askFirst)
                        continue
                    }
                    found = true
                    // Without any mention of films or shows the match is only offered, not added.
                    repo.addAiFinding(shot.id, AiFinding(topicOf(match.kind), match.title, Lookup.noteFor(match), c.sure), askFirst)
                }
                if (!found && word != null) {
                    val meaning = ask { services.meaning(word) }
                    if (meaning != null) repo.addAiFinding(shot.id, AiFinding(AiTopic.VOCABULARY, word.replaceFirstChar { it.uppercase() }, meaning, true), false)
                }
                delay(pauseMillis)
            }
            val failed = store.getStringSet("retry", emptySet()).orEmpty()
            store.edit()
                .putStringSet("done", if (incomplete) done else done + shot.id.toString())
                .putStringSet("retry", if (incomplete) failed + shot.id.toString() else failed - shot.id.toString())
                .apply()
            // Probably offline: stop and let the worker try again later.
            if (failedInARow >= 4) break
        }
        failure?.let { throw it }
        // A run that stopped at the limit has more to do.
        return searched >= limit
    }
}

class LookupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        return try {
            val more = LookupRunner.run(applicationContext, app.repository, HttpLookup, { app.settings.current.lookup == "on" }, app.settings.current.askBeforeAdding, limit = 15, pauseMillis = 1_000)
            if (more) enqueue(applicationContext)
            Result.success()
        } catch (e: IOException) {
            Log.w("SnapMind", "Online lookup could not finish", e)
            if (runAttemptCount < 5) Result.retry() else Result.success()
        }
    }

    companion object {
        private const val NAME = "lookup"

        fun enqueue(context: Context) {
            if (context.app.settings.current.lookup != "on") return
            WorkManager.getInstance(context).enqueueUniqueWork(
                NAME, ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<LookupWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build(),
            )
        }

        fun cancel(context: Context) { WorkManager.getInstance(context).cancelUniqueWork(NAME) }
    }
}
