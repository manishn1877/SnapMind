package app.snapmind.data

import androidx.room.withTransaction
import app.snapmind.core.TitleNormalizer
import app.snapmind.core.MediaKind
import app.snapmind.core.WatchStatus
import org.json.JSONArray
import org.json.JSONObject

/**
 * Export of user-created data as JSON. Images are not included; on restore, screenshots are matched
 * to files already on the device by name and size. Restore merges and never lowers progress.
 */
class Backup(private val repo: Repository) {
    companion object {
        const val FORMAT = "snapmind-backup"
        const val VERSION = 2
        const val MAX_BYTES = 30 * 1024 * 1024
    }

    private inline fun <T> array(items: List<T>, f: (T) -> JSONObject) = JSONArray().also { a -> items.forEach { a.put(f(it)) } }
    private fun JSONObject.objects(name: String): List<JSONObject> =
        optJSONArray(name)?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()
    private fun JSONObject.textOrNull(name: String): String? = if (isNull(name)) null else optString(name)
    private fun JSONObject.longOrNull(name: String): Long? = if (isNull(name)) null else getLong(name)

    suspend fun export(): String = repo.db.withTransaction {
        val tags = repo.organize.allTags().associate { it.id to it.name }
        val labelsByNote = repo.notes.labels().groupBy({ it.noteId }, { it.label })
        JSONObject()
            .put("format", FORMAT).put("version", VERSION)
            .put("screenshots", array(repo.shots.all()) { s ->
                JSONObject().put("id", s.id).put("name", s.displayName).put("size", s.sizeBytes)
                    .put("favorite", s.favorite).put("hidden", s.hidden)
                    .put("category", s.category).put("categoryManual", s.categoryManual)
            })
            .put("textCorrections", array(repo.shots.textCorrections()) { JSONObject().put("shot", it.screenshotId).put("text", it.text).put("at", it.updatedAt) })
            .put("tags", array(repo.organize.manualTags()) { JSONObject().put("shot", it.screenshotId).put("name", tags[it.tagId]) })
            .put("collections", array(repo.organize.collections()) { c ->
                JSONObject().put("id", c.id).put("name", c.name).put("color", c.color).put("emoji", c.emoji)
            })
            .put("members", array(repo.organize.members()) { JSONObject().put("collection", it.collectionId).put("shot", it.screenshotId) })
            .put("notes", array(repo.notes.all()) { n ->
                JSONObject().put("kind", n.kind).put("title", n.title).put("generated", n.generated)
                    .put("userText", n.userText ?: JSONObject.NULL).put("key", n.dedupeKey ?: JSONObject.NULL)
                    .put("created", n.createdAt).put("updated", n.updatedAt)
                    .put("id", n.id).put("pinned", n.pinned).put("archived", n.archived)
                    .put("trashed", n.trashedAt ?: JSONObject.NULL).put("color", n.color).put("source", n.source)
            })
            .also { root ->
                val notes = root.getJSONArray("notes")
                for (i in 0 until notes.length()) {
                    val n = notes.getJSONObject(i)
                    n.put("labels", JSONArray(labelsByNote[n.getLong("id")].orEmpty()))
                    n.put("items", array(repo.notes.items(n.getLong("id"))) { JSONObject().put("text", it.text).put("checked", it.checked).put("position", it.position) })
                }
            }
            .put("noteSources", array(repo.notes.attachments()) { JSONObject().put("note", it.noteId).put("shot", it.screenshotId) })
            .put("titles", array(repo.watch.all()) { t ->
                JSONObject().put("id", t.id).put("title", t.title).put("kind", t.kind).put("status", t.status)
                    .put("rating", t.rating ?: JSONObject.NULL).put("notes", t.notes)
                    .put("completed", t.completedAt ?: JSONObject.NULL).put("created", t.createdAt).put("removed", t.removed)
                    .put("year", t.year ?: JSONObject.NULL).put("genre", t.genre).put("sourceLink", t.sourceLink)
                    .put("started", t.startedAt ?: JSONObject.NULL).put("source", t.source).put("edited", t.userEdited)
            })
            .put("vocab", array(repo.vocab.all()) { v ->
                JSONObject().put("id", v.id).put("word", v.word).put("meaning", v.meaning).put("explanation", v.explanation)
                    .put("example", v.example).put("context", v.context).put("synonyms", v.synonyms).put("antonyms", v.antonyms)
                    .put("pronunciation", v.pronunciation).put("pos", v.partOfSpeech).put("status", v.status).put("notes", v.notes)
                    .put("source", v.source).put("edited", v.userEdited).put("removed", v.removed)
                    .put("created", v.createdAt).put("updated", v.updatedAt)
            })
            .put("vocabSources", array(repo.vocab.attachments()) { JSONObject().put("vocab", it.vocabId).put("shot", it.screenshotId) })
            .put("savedLinks", array(repo.links.savedAll()) { l ->
                JSONObject().put("url", l.url).put("key", l.dedupeKey).put("title", l.title).put("description", l.description)
                    .put("domain", l.domain).put("category", l.category).put("source", l.source).put("created", l.createdAt)
                    .put("shot", l.screenshotId ?: JSONObject.NULL).put("note", l.noteId ?: JSONObject.NULL)
            })
            .put("corrections", array(repo.misc.corrections()) { JSONObject().put("key", it.key).put("category", it.category).put("at", it.updatedAt) })
            .put("titleSources", array(repo.watch.attachments()) { JSONObject().put("title", it.titleId).put("shot", it.screenshotId) })
            .put("lists", array(repo.watch.lists()) { JSONObject().put("id", it.id).put("name", it.name).put("kind", it.kind) })
            .put("entries", array(repo.watch.entries()) { JSONObject().put("list", it.listId).put("title", it.titleId) })
            .put("links", array(repo.links.all()) { l ->
                JSONObject().put("shot", l.screenshotId).put("type", l.type).put("value", l.value)
                    .put("domain", l.domain ?: JSONObject.NULL).put("key", l.dedupeKey).put("edited", l.userEdited).put("dismissed", l.dismissed)
            })
            .put("reminders", array(repo.misc.allReminders()) { r ->
                JSONObject().put("title", r.title).put("due", r.dueAt).put("done", r.done)
                    .put("shot", r.screenshotId ?: JSONObject.NULL).put("note", r.noteId ?: JSONObject.NULL).put("media", r.titleId ?: JSONObject.NULL)
            })
            .toString()
    }

    /** Throws [IllegalArgumentException] or a JSON error on invalid input, leaving the database unchanged. */
    suspend fun restore(json: String): String {
        require(json.length <= MAX_BYTES) { "Backup file is too large" }
        val root = JSONObject(json)
        require(root.optString("format") == FORMAT) { "Not a SnapMind backup" }
        require(root.optInt("version") in 1..VERSION) { "Backup was made by a newer version" }
        return repo.db.withTransaction {
            val local = repo.shots.all().associateBy { it.displayName to it.sizeBytes }
            val shotIds = HashMap<Long, Long>()
            root.objects("screenshots").forEach { o ->
                val here = local[o.getString("name") to o.getLong("size")] ?: return@forEach
                shotIds[o.getLong("id")] = here.id
                repo.shots.update(
                    here.copy(
                        favorite = here.favorite || o.optBoolean("favorite"),
                        category = if (o.optBoolean("categoryManual") && !here.categoryManual) o.getString("category") else here.category,
                        categoryManual = here.categoryManual || o.optBoolean("categoryManual"),
                    ),
                )
            }
            root.objects("textCorrections").forEach { o ->
                val s = shotIds[o.getLong("shot")] ?: return@forEach
                // A fix already made on this device wins.
                if (repo.shots.correction(s) == null) {
                    repo.shots.putCorrectedText(TextCorrection(s, o.getString("text"), o.getLong("at")))
                    repo.reindex(s)
                }
            }
            root.objects("tags").forEach { o -> shotIds[o.getLong("shot")]?.let { repo.addTag(it, o.getString("name")) } }

            val collectionIds = HashMap<Long, Long>()
            root.objects("collections").forEach { o ->
                val name = o.getString("name")
                val id = repo.organize.collections().firstOrNull { it.name == name }?.id
                    ?: repo.organize.insertCollection(ShotCollection(name = name, color = o.getLong("color"), emoji = o.getString("emoji"), createdAt = System.currentTimeMillis()))
                collectionIds[o.getLong("id")] = id
            }
            root.objects("members").forEach { o ->
                val c = collectionIds[o.getLong("collection")]
                val s = shotIds[o.getLong("shot")]
                if (c != null && s != null) repo.organize.addMember(CollectionMember(c, s))
            }

            val noteIds = HashMap<Long, Long>()
            var notesAdded = 0
            root.objects("notes").forEach { o ->
                val title = o.getString("title")
                val created = o.getLong("created")
                val same = repo.notes.all().firstOrNull { it.createdAt == created && it.title == title }
                val id = same?.id ?: repo.notes.insert(
                    Note(kind = o.getString("kind"), title = title, generated = o.getString("generated"), userText = o.textOrNull("userText"),
                        dedupeKey = o.textOrNull("key"), createdAt = created, updatedAt = o.getLong("updated"),
                        pinned = o.optBoolean("pinned"), archived = o.optBoolean("archived"), trashedAt = o.longOrNull("trashed"),
                        color = o.optInt("color"), source = o.optString("source", "IMPORTED").ifBlank { "IMPORTED" }),
                ).also { newId ->
                    notesAdded++
                    o.optJSONArray("labels")?.let { a -> (0 until a.length()).forEach { repo.notes.addLabel(NoteLabel(newId, a.getString(it))) } }
                    o.objects("items").forEach { i -> repo.notes.insertItem(NoteItem(noteId = newId, text = i.getString("text"), checked = i.getBoolean("checked"), position = i.getInt("position"))) }
                }
                noteIds[o.getLong("id")] = id
            }
            root.objects("noteSources").forEach { o ->
                val n = noteIds[o.getLong("note")]
                val s = shotIds[o.getLong("shot")]
                if (n != null && s != null) repo.notes.attach(NoteScreenshot(n, s))
            }

            val titleIds = HashMap<Long, Long>()
            var titlesAdded = 0
            root.objects("titles").forEach { o ->
                val kind = MediaKind.from(o.getString("kind")).name
                val key = TitleNormalizer.key(o.getString("title"))
                val here = repo.watch.all().firstOrNull { it.matchKey == key && it.kind == kind }
                val rating = o.longOrNull("rating")?.toInt()?.coerceIn(1, 10)
                val id = if (here == null) {
                    titlesAdded++
                    repo.watch.insertTitle(
                        MediaTitle(title = o.getString("title"), matchKey = key, kind = kind, status = WatchStatus.from(o.getString("status")).name, rating = rating,
                            notes = o.optString("notes"), completedAt = o.longOrNull("completed"), createdAt = o.getLong("created"), removed = o.optBoolean("removed"),
                            year = o.longOrNull("year")?.toInt(), genre = o.optString("genre"), sourceLink = o.optString("sourceLink"),
                            startedAt = o.longOrNull("started"), source = o.optString("source", "IMPORTED"), userEdited = o.optBoolean("edited")),
                    )
                } else {
                    val untouched = WatchStatus.from(here.status) == WatchStatus.PLANNED
                    repo.watch.updateTitle(
                        here.copy(status = if (untouched) WatchStatus.from(o.getString("status")).name else here.status, rating = here.rating ?: rating,
                            notes = here.notes.ifBlank { o.optString("notes") }, completedAt = here.completedAt ?: o.longOrNull("completed")),
                    )
                    here.id
                }
                titleIds[o.getLong("id")] = id
            }
            root.objects("titleSources").forEach { o ->
                val t = titleIds[o.getLong("title")]
                val s = shotIds[o.getLong("shot")]
                if (t != null && s != null) repo.watch.attach(TitleScreenshot(t, s))
            }
            val listIds = HashMap<Long, Long>()
            root.objects("lists").forEach { o -> listIds[o.getLong("id")] = repo.ensureList(o.getString("name"), MediaKind.from(o.getString("kind"))) }
            root.objects("entries").forEach { o ->
                val l = listIds[o.getLong("list")]
                val t = titleIds[o.getLong("title")]
                if (l != null && t != null) repo.watch.addEntry(WatchlistEntry(l, t))
            }
            val vocabIds = HashMap<Long, Long>()
            root.objects("vocab").forEach { o ->
                val key = o.getString("word").trim().lowercase()
                val here = repo.vocab.byKey(key)
                val id = if (here == null) repo.vocab.insert(
                    Vocab(word = o.getString("word"), matchKey = key, meaning = o.getString("meaning"), explanation = o.optString("explanation"),
                        example = o.optString("example"), context = o.optString("context"), synonyms = o.optString("synonyms"), antonyms = o.optString("antonyms"),
                        pronunciation = o.optString("pronunciation"), partOfSpeech = o.optString("pos"), status = o.optString("status", "NOT_LEARNED"),
                        notes = o.optString("notes"), source = o.optString("source", "IMPORTED"), userEdited = o.optBoolean("edited"),
                        removed = o.optBoolean("removed"), createdAt = o.getLong("created"), updatedAt = o.getLong("updated")),
                ) else here.id
                vocabIds[o.getLong("id")] = id
            }
            root.objects("vocabSources").forEach { o ->
                val v = vocabIds[o.getLong("vocab")]; val s = shotIds[o.getLong("shot")]
                if (v != null && s != null) repo.vocab.attach(VocabScreenshot(v, s))
            }
            root.objects("savedLinks").forEach { o ->
                repo.links.insertSaved(SavedLink(url = o.getString("url"), dedupeKey = o.getString("key"), title = o.optString("title"), description = o.optString("description"),
                    domain = o.optString("domain"), category = o.optString("category"), source = o.optString("source", "IMPORTED"), createdAt = o.getLong("created"),
                    screenshotId = o.longOrNull("shot")?.let { shotIds[it] }, noteId = o.longOrNull("note")?.let { noteIds[it] }))
            }
            root.objects("corrections").forEach { o -> repo.misc.putCorrection(CorrectionRow(o.getString("key"), o.getString("category"), o.getLong("at"))) }
            root.objects("links").forEach { o ->
                val s = shotIds[o.getLong("shot")] ?: return@forEach
                repo.links.insert(Link(screenshotId = s, type = o.getString("type"), value = o.getString("value"), domain = o.textOrNull("domain"),
                    dedupeKey = o.getString("key"), userEdited = o.getBoolean("edited"), dismissed = o.getBoolean("dismissed")))
            }
            root.objects("reminders").forEach { o ->
                val title = o.getString("title")
                val due = o.getLong("due")
                if (repo.misc.allReminders().none { it.title == title && it.dueAt == due })
                    repo.misc.insert(Reminder(title = title, dueAt = due, done = o.getBoolean("done"),
                    screenshotId = o.longOrNull("shot")?.let { shotIds[it] }, noteId = o.longOrNull("note")?.let { noteIds[it] }, titleId = o.longOrNull("media")?.let { titleIds[it] }))
            }
            "Restored: $titlesAdded new title(s), $notesAdded new note(s), ${shotIds.size} screenshot(s) matched"
        }
    }
}
