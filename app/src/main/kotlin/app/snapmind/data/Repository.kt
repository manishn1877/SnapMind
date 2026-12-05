package app.snapmind.data

import androidx.room.withTransaction
import app.snapmind.core.Analysis
import app.snapmind.core.Category
import app.snapmind.core.Confidence
import app.snapmind.core.DetectedLink
import app.snapmind.core.DetectedTitle
import app.snapmind.core.ExistingTitle
import app.snapmind.core.LinkExtractor
import app.snapmind.core.MediaKind
import app.snapmind.core.NoteContent
import app.snapmind.core.NoteDraft
import app.snapmind.core.NoteGenerator
import app.snapmind.core.NoteKind
import app.snapmind.core.ScreenshotAnalyzer
import app.snapmind.core.SearchQuery
import app.snapmind.core.TitleMatch
import app.snapmind.core.TitleMatcher
import app.snapmind.core.TitleNormalizer
import app.snapmind.core.WatchStatus

data class SearchResults(
    val screenshots: List<Screenshot> = emptyList(),
    val titles: List<MediaTitle> = emptyList(),
    val notes: List<Note> = emptyList(),
    val links: List<Link> = emptyList(),
    val collections: List<ShotCollection> = emptyList(),
)

/** All multi-table changes go through here, inside transactions. */
class Repository(val db: AppDatabase, private val clock: () -> Long = System::currentTimeMillis) {
    val shots = db.shots()
    val organize = db.organize()
    val notes = db.notes()
    val links = db.links()
    val watch = db.watch()
    val misc = db.misc()

    /** Stores OCR output and derived data. Safe to run again for the same screenshot. */
    suspend fun ingest(shotId: Long, text: String, boxes: String, hash: Long, mode: NoteMode): Unit = db.withTransaction {
        val shot = shots.get(shotId) ?: return@withTransaction
        val analysis = ScreenshotAnalyzer.analyze(text, shot.displayName)
        shots.putOcr(OcrResult(shotId, text, boxes, clock()))
        shots.update(
            shot.copy(
                category = if (shot.categoryManual) shot.category else analysis.category.name,
                ocrState = OcrState.DONE,
                dHash = hash,
            ),
        )
        organize.clearAutoTags(shotId)
        analysis.tags.forEach { addTagInternal(shotId, it, manual = false) }
        val found = analysis.links + listOfNotNull(shot.sourceUrl?.let(LinkExtractor::normalizeWeb))
        found.forEach { saveLink(shotId, it) }
        reindex(shotId)
        when (mode) {
            NoteMode.AUTOMATIC -> applyAnalysis(shotId, analysis)
            NoteMode.SUGGESTION -> propose(shotId, analysis)
            NoteMode.MANUAL -> Unit
        }
    }

    /** The user explicitly asked for a note from this screenshot. Returns a short description of the outcome. */
    suspend fun generateNow(shotId: Long): String = db.withTransaction {
        val shot = shots.get(shotId) ?: return@withTransaction "Screenshot not found"
        val text = shots.ocr(shotId)?.text ?: return@withTransaction "Text has not been read yet. Try again shortly."
        val analysis = ScreenshotAnalyzer.analyze(text, shot.displayName)
        val watched = analysis.watch
        if (watched != null) {
            val unsure = applyAnalysis(shotId, analysis)
            "Added ${watched.titles.size - unsure} title(s)" + if (unsure > 0) ", $unsure waiting for review" else ""
        } else {
            val draft = analysis.note ?: NoteGenerator.generate(text, Category.from(shot.category))
                ?: return@withTransaction "There is not enough text to make a note"
            saveDraft(shotId, draft)
            "Note saved"
        }
    }

    /** Returns the number of titles left for review. */
    private suspend fun applyAnalysis(shotId: Long, analysis: Analysis): Int {
        var unsure = 0
        analysis.watch?.titles?.forEach { t ->
            when (val m = match(t)) {
                is TitleMatch.Same -> if (watch.get(m.id)?.removed == true) { suggestTitle(shotId, t, null); unsure++ } else watch.attach(TitleScreenshot(m.id, shotId))
                is TitleMatch.Uncertain -> { suggestTitle(shotId, t, m.id); unsure++ }
                TitleMatch.New -> if (t.confidence == Confidence.LOW) { suggestTitle(shotId, t, null); unsure++ } else createTitle(t.title, t.kind, shotId)
            }
        }
        analysis.note?.let { saveDraft(shotId, it) }
        return unsure
    }

    private suspend fun propose(shotId: Long, analysis: Analysis) {
        analysis.watch?.titles?.forEach { t ->
            val m = match(t)
            val existing = (m as? TitleMatch.Same)?.let { watch.get(it.id) }
            // A repeat sighting of an accepted title only adds a source; it needs no decision.
            if (existing != null && !existing.removed) watch.attach(TitleScreenshot(existing.id, shotId))
            else suggestTitle(shotId, t, (m as? TitleMatch.Uncertain)?.id)
        }
        analysis.note?.let {
            if (notes.forScreenshot(shotId, it.kind.name) != null) saveDraft(shotId, it)
            else misc.suggest(Suggestion(screenshotId = shotId, type = SuggestionType.NOTE, label = it.title, kind = it.kind.name, body = it.body, items = it.items.joinToString("\n")))
        }
    }

    private suspend fun match(t: DetectedTitle): TitleMatch =
        TitleMatcher.match(t.title, t.kind, watch.all().map { ExistingTitle(it.id, it.matchKey, MediaKind.from(it.kind)) })

    private suspend fun suggestTitle(shotId: Long, t: DetectedTitle, possible: Long?) {
        misc.suggest(Suggestion(screenshotId = shotId, type = SuggestionType.TITLE, label = t.title, kind = t.kind.name, possibleTitleId = possible))
    }

    /** Creates or revives a title and files it in the default list for its kind. Never alters progress. */
    suspend fun createTitle(name: String, kind: MediaKind, shotId: Long? = null): Long = db.withTransaction {
        val key = TitleNormalizer.key(name)
        val existing = watch.all().firstOrNull { it.matchKey == key && it.kind == kind.name }
        val id = if (existing != null) {
            if (existing.removed) watch.updateTitle(existing.copy(removed = false))
            existing.id
        } else {
            watch.insertTitle(MediaTitle(title = name.trim(), matchKey = key, kind = kind.name, createdAt = clock()))
        }
        if (existing == null || existing.removed) watch.addEntry(WatchlistEntry(ensureList(kind.listName, kind), id))
        if (shotId != null) watch.attach(TitleScreenshot(id, shotId))
        id
    }

    suspend fun ensureList(name: String, kind: MediaKind): Long =
        watch.list(name)?.id ?: watch.insertList(Watchlist(name = name, kind = kind.name))

    /** Only ever called from a user action. */
    suspend fun setStatus(titleId: Long, status: WatchStatus): Unit = db.withTransaction {
        val t = watch.get(titleId) ?: return@withTransaction
        val completed = if (status == WatchStatus.WATCHED) t.completedAt ?: clock() else null
        watch.updateTitle(t.copy(status = status.name, completedAt = completed))
    }

    /** Returns false if another entry of the same kind already has this name. */
    suspend fun saveTitle(updated: MediaTitle): Boolean =
        watch.updateTitle(updated.copy(matchKey = TitleNormalizer.key(updated.title))) == 1

    suspend fun removeTitle(titleId: Long): Unit = db.withTransaction {
        val t = watch.get(titleId) ?: return@withTransaction
        watch.removeEntries(titleId)
        watch.updateTitle(t.copy(removed = true))
    }

    suspend fun moveTitle(titleId: Long, listId: Long) = db.withTransaction {
        watch.removeEntries(titleId)
        watch.addEntry(WatchlistEntry(listId, titleId))
    }

    /** [mergeInto] attaches the sighting to an existing title; null adds it as a new one. */
    suspend fun accept(s: Suggestion, mergeInto: Long? = null) = db.withTransaction {
        if (s.type == SuggestionType.TITLE) {
            if (mergeInto != null) watch.attach(TitleScreenshot(mergeInto, s.screenshotId))
            else createTitle(s.label, MediaKind.from(s.kind), s.screenshotId)
        } else {
            saveDraft(s.screenshotId, NoteDraft(NoteKind.from(s.kind), s.label, s.body, s.items.lines().filter { it.isNotBlank() }))
        }
        misc.deleteSuggestion(s.id)
    }

    suspend fun dismiss(s: Suggestion) = misc.update(s.copy(dismissed = true))

    suspend fun saveDraft(shotId: Long, draft: NoteDraft): Long = db.withTransaction {
        val key = draft.kind.name + ":" + TitleNormalizer.key(draft.title)
        val same = notes.forScreenshot(shotId, draft.kind.name)
        val existing = same ?: notes.byKey(key)
        val id = if (existing == null) {
            notes.insert(Note(kind = draft.kind.name, title = draft.title, generated = draft.body, dedupeKey = key, createdAt = clock(), updatedAt = clock()))
        } else {
            val merged = if (same != null && same.dedupeKey == key && notes.attachments().count { it.noteId == same.id } == 1) draft.body
            else NoteContent.mergeGenerated(existing.generated, draft.body)
            if (merged != existing.generated) notes.update(existing.copy(generated = merged, updatedAt = clock()))
            existing.id
        }
        val have = notes.items(id)
        val known = have.map { it.text.trim().lowercase() }.toHashSet()
        var position = (have.maxOfOrNull { it.position } ?: -1) + 1
        draft.items.filter { known.add(it.trim().lowercase()) }.forEach { notes.insertItem(NoteItem(noteId = id, text = it, position = position++)) }
        notes.attach(NoteScreenshot(id, shotId))
        id
    }

    suspend fun createNote(title: String, body: String): Long =
        notes.insert(Note(kind = NoteKind.GENERAL.name, title = title, generated = "", userText = body, createdAt = clock(), updatedAt = clock()))

    suspend fun editNote(id: Long, title: String, userText: String?) {
        val n = notes.get(id) ?: return
        notes.update(n.copy(title = title, userText = userText, updatedAt = clock()))
    }

    suspend fun saveLink(shotId: Long, link: DetectedLink) {
        links.insert(Link(screenshotId = shotId, type = link.type.name, value = link.value, domain = link.domain, dedupeKey = LinkExtractor.dedupeKey(link)))
    }

    private suspend fun addTagInternal(shotId: Long, name: String, manual: Boolean) {
        val clean = name.trim().lowercase().take(40)
        if (clean.isEmpty()) return
        val id = organize.tagId(clean) ?: organize.insertTag(Tag(name = clean))
        organize.tag(ScreenshotTag(shotId, id, manual))
    }

    suspend fun addTag(shotId: Long, name: String) = db.withTransaction { addTagInternal(shotId, name, true); reindex(shotId) }
    suspend fun removeTag(shotId: Long, tagId: Long) = db.withTransaction { organize.untag(shotId, tagId); reindex(shotId) }

    suspend fun setCategory(shotId: Long, category: Category) = db.withTransaction {
        shots.get(shotId)?.let { shots.update(it.copy(category = category.name, categoryManual = true)) }
        reindex(shotId)
    }

    suspend fun reindex(shotId: Long) {
        val s = shots.get(shotId) ?: return
        shots.deleteDoc(shotId)
        shots.insertDoc(
            SearchDoc(
                rowId = shotId,
                fileName = s.displayName.replace('_', ' ').replace('-', ' '),
                body = shots.ocr(shotId)?.text.orEmpty(),
                tags = organize.tagsOf(shotId).joinToString(" ") { it.name },
                extra = listOfNotNull(Category.from(s.category).label, s.sourceApp, s.sourceUrl).joinToString(" "),
            ),
        )
    }

    /** Removes recognised text and the data indexed from it. Notes and watchlists are kept. */
    suspend fun clearOcrCache() = db.withTransaction {
        shots.clearOcr()
        shots.clearDocs()
        shots.all().forEach { reindex(it.id) }
    }

    suspend fun search(q: SearchQuery): SearchResults {
        if (q.isWatchQuery) {
            val titles = watch.all().filter {
                !it.removed && it.kind == q.mediaKind!!.name && it.status == q.status!!.name &&
                    q.terms.all { term -> it.title.contains(term, ignoreCase = true) }
            }
            return SearchResults(titles = titles)
        }
        val from = q.fromMillis ?: 0L
        val to = q.toMillis ?: Long.MAX_VALUE
        val match = q.ftsExpression()
        val screenshots = when {
            match != null -> shots.search(match, q.category?.name, from, to, q.favoritesOnly)
            q.category != null || q.fromMillis != null || q.favoritesOnly -> shots.filter(q.category?.name, from, to, q.favoritesOnly)
            else -> emptyList()
        }
        if (q.terms.isEmpty()) return SearchResults(screenshots = screenshots)
        fun all(text: String) = q.terms.all { text.contains(it, ignoreCase = true) }
        val first = q.terms.first()
        return SearchResults(
            screenshots = screenshots,
            titles = watch.all().filter { !it.removed && all(it.title) }.take(50),
            notes = notes.search(first).filter { all(it.title + " " + it.generated + " " + it.userText.orEmpty()) },
            links = links.search(first).filter { all(it.value) },
            collections = organize.collections().filter { all(it.name) },
        )
    }
}
