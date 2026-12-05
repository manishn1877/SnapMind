package app.snapmind.data

import androidx.room.withTransaction
import app.snapmind.core.TitleNormalizer
import app.snapmind.core.MediaKind
import org.json.JSONArray
import org.json.JSONObject

/**
 * Export of user-created data as JSON. Images are not included; on restore, screenshots are matched
 * to files already on the device by name and size. Restore merges and never lowers progress.
 */
class Backup(private val repo: Repository) {
    companion object {
        const val FORMAT = "snapmind-backup"
        const val VERSION = 1
        const val MAX_BYTES = 30 * 1024 * 1024
    }

    private inline fun <T> array(items: List<T>, f: (T) -> JSONObject) = JSONArray().also { a -> items.forEach { a.put(f(it)) } }
    private fun JSONObject.objects(name: String): List<JSONObject> =
        optJSONArray(name)?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()
    private fun JSONObject.textOrNull(name: String): String? = if (isNull(name)) null else optString(name)
    private fun JSONObject.longOrNull(name: String): Long? = if (isNull(name)) null else getLong(name)

    suspend fun export(): String = repo.db.withTransaction {
        val tags = repo.organize.allTags().associate { it.id to it.name }
        JSONObject()
            .put("format", FORMAT).put("version", VERSION)
            .put("screenshots", array(repo.shots.all()) { s ->
                JSONObject().put("id", s.id).put("name", s.displayName).put("size", s.sizeBytes)
                    .put("favorite", s.favorite).put("hidden", s.hidden)
                    .put("category", s.category).put("categoryManual", s.categoryManual)
            })
            .put("tags", array(repo.organize.manualTags()) { JSONObject().put("shot", it.screenshotId).put("name", tags[it.tagId]) })
            .put("collections", array(repo.organize.collections()) { c ->
                JSONObject().put("id", c.id).put("name", c.name).put("color", c.color).put("emoji", c.emoji)
            })
            .put("members", array(repo.organize.members()) { JSONObject().put("collection", it.collectionId).put("shot", it.screenshotId) })
            .put("notes", array(repo.notes.all()) { n ->
                JSONObject().put("kind", n.kind).put("title", n.title).put("generated", n.generated)
                    .put("userText", n.userText ?: JSONObject.NULL).put("key", n.dedupeKey ?: JSONObject.NULL)
                    .put("created", n.createdAt).put("updated", n.updatedAt)
                    .put("id", n.id)
            })
            .also { root ->
                val notes = root.getJSONArray("notes")
                for (i in 0 until notes.length()) {
                    val n = notes.getJSONObject(i)
                    n.put("items", array(repo.notes.items(n.getLong("id"))) { JSONObject().put("text", it.text).put("checked", it.checked).put("position", it.position) })
                }
            }
            .put("noteSources", array(repo.notes.attachments()) { JSONObject().put("note", it.noteId).put("shot", it.screenshotId) })
            .put("titles", array(repo.watch.all()) { t ->
                JSONObject().put("id", t.id).put("title", t.title).put("kind", t.kind).put("status", t.status)
                    .put("rating", t.rating ?: JSONObject.NULL).put("notes", t.notes)
                    .put("completed", t.completedAt ?: JSONObject.NULL).put("created", t.createdAt).put("removed", t.removed)
            })
            .put("titleSources", array(repo.watch.attachments()) { JSONObject().put("title", it.titleId).put("shot", it.screenshotId) })
            .put("lists", array(repo.watch.lists()) { JSONObject().put("id", it.id).put("name", it.name).put("kind", it.kind) })
            .put("entries", array(repo.watch.entries()) { JSONObject().put("list", it.listId).put("title", it.titleId) })
            .put("links", array(repo.links.all()) { l ->
                JSONObject().put("shot", l.screenshotId).put("type", l.type).put("value", l.value)
                    .put("domain", l.domain ?: JSONObject.NULL).put("key", l.dedupeKey).put("edited", l.userEdited).put("dismissed", l.dismissed)
            })
            .put("reminders", array(repo.misc.allReminders()) { r ->
                JSONObject().put("title", r.title).put("due", r.dueAt).put("done", r.done)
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
                        dedupeKey = o.textOrNull("key"), createdAt = created, updatedAt = o.getLong("updated")),
                ).also { newId ->
                    notesAdded++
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
                        MediaTitle(title = o.getString("title"), matchKey = key, kind = kind, status = o.getString("status"), rating = rating,
                            notes = o.optString("notes"), completedAt = o.longOrNull("completed"), createdAt = o.getLong("created"), removed = o.optBoolean("removed")),
                    )
                } else {
                    val untouched = here.status == "UNWATCHED"
                    repo.watch.updateTitle(
                        here.copy(status = if (untouched) o.getString("status") else here.status, rating = here.rating ?: rating,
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
            root.objects("links").forEach { o ->
                val s = shotIds[o.getLong("shot")] ?: return@forEach
                repo.links.insert(Link(screenshotId = s, type = o.getString("type"), value = o.getString("value"), domain = o.textOrNull("domain"),
                    dedupeKey = o.getString("key"), userEdited = o.getBoolean("edited"), dismissed = o.getBoolean("dismissed")))
            }
            root.objects("reminders").forEach { o ->
                val title = o.getString("title")
                val due = o.getLong("due")
                if (repo.misc.allReminders().none { it.title == title && it.dueAt == due }) repo.misc.insert(Reminder(title = title, dueAt = due, done = o.getBoolean("done")))
            }
            "Restored: $titlesAdded new title(s), $notesAdded new note(s), ${shotIds.size} screenshot(s) matched"
        }
    }
}
