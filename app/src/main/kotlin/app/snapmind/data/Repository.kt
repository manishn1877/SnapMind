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
import app.snapmind.core.VocabCandidate
import app.snapmind.core.VocabDetector
import app.snapmind.core.ConfidenceModel
import app.snapmind.core.ReviewReason
import app.snapmind.core.DataSource
import app.snapmind.core.LearnStatus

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
    val vocab = db.vocab()

    /** Stores OCR output and derived data. Safe to run again for the same screenshot. */
    suspend fun ingest(shotId: Long, text: String, boxes: String, hash: Long, mode: NoteMode, threshold: Double = 0.5, vocabulary: Boolean = true): Unit = db.withTransaction {
        val shot = shots.get(shotId) ?: return@withTransaction
        val analysis = ScreenshotAnalyzer.analyze(text, shot.displayName)
        val corrections = misc.corrections().associate { it.key to Category.from(it.category) }
        val result = ConfidenceModel.classify(text, shot.displayName, analysis.watch, corrections, "shot:$shotId", threshold)
        val category = if (shot.categoryManual) Category.from(shot.category) else result.category
        shots.putOcr(OcrResult(shotId, text, boxes, clock()))
        shots.update(shot.copy(category = category.name, ocrState = OcrState.DONE, dHash = hash, ocrError = null))
        val review = result.review
        if (!shot.categoryManual && review != null && review != ReviewReason.POSSIBLE_DUPLICATE) {
            misc.suggest(Suggestion(screenshotId = shotId, type = SuggestionType.CATEGORY, label = category.label, kind = category.name,
                body = result.runnerUp?.label.orEmpty(), confidence = result.confidence, reason = review.name))
        }
        organize.clearAutoTags(shotId)
        analysis.tags.forEach { addTagInternal(shotId, it, manual = false) }
        val found = analysis.links + listOfNotNull(shot.sourceUrl?.let(LinkExtractor::normalizeWeb))
        found.forEach { saveLink(shotId, it) }
        reindex(shotId)
        when (mode) {
            NoteMode.AUTOMATIC -> { applyAnalysis(shotId, analysis); if (vocabulary) applyVocab(shotId, text, analysis, true) }
            NoteMode.SUGGESTION -> { propose(shotId, analysis); if (vocabulary) applyVocab(shotId, text, analysis, false) }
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
        } else if (VocabDetector.detect(text).isNotEmpty()) {
            val n = applyVocab(shotId, text, analysis, true)
            if (n > 0) "Added $n vocabulary word(s)" else "Vocabulary words were already saved"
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
        val corrections = misc.corrections().associate { it.key to it.category }
        analysis.watch?.titles?.forEach { raw ->
            // A kind the user chose before (e.g. "this is TV, not a movie") wins over detection.
            val t = corrections["title:" + TitleNormalizer.key(raw.title)]?.let { raw.copy(kind = MediaKind.from(it)) } ?: raw
            when (val m = match(t)) {
                is TitleMatch.Same -> if (watch.get(m.id)?.removed == true) { suggestTitle(shotId, t, null, ReviewReason.LOW_CONFIDENCE); unsure++ } else watch.attach(TitleScreenshot(m.id, shotId))
                is TitleMatch.Uncertain -> { suggestTitle(shotId, t, m.id, ReviewReason.POSSIBLE_DUPLICATE); unsure++ }
                TitleMatch.New -> if (ConfidenceModel.titleNeedsReview(t.confidence)) { suggestTitle(shotId, t, null, ReviewReason.LOW_CONFIDENCE); unsure++ } else createTitle(t.title, t.kind, shotId)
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

    private suspend fun suggestTitle(shotId: Long, t: DetectedTitle, possible: Long?, reason: ReviewReason? = null) {
        val conf = when (t.confidence) { Confidence.HIGH -> 0.9; Confidence.MEDIUM -> 0.6; Confidence.LOW -> 0.3 }
        misc.suggest(Suggestion(screenshotId = shotId, type = SuggestionType.TITLE, label = t.title, kind = t.kind.name, possibleTitleId = possible,
            confidence = conf, reason = reason?.name.orEmpty()))
    }

    /** Vocabulary found in a screenshot. Returns how many words were added (automatic) or proposed. */
    private suspend fun applyVocab(shotId: Long, text: String, analysis: Analysis, automatic: Boolean): Int {
        if (analysis.watch != null) return 0
        var n = 0
        VocabDetector.detect(text).forEach { c ->
            val existing = vocab.byKey(c.word.trim().lowercase())
            when {
                existing != null && !existing.removed -> vocab.attach(VocabScreenshot(existing.id, shotId))
                existing != null -> Unit // the user deleted it; do not bring it back
                automatic && c.confidence != Confidence.LOW -> { saveVocab(c, shotId, DataSource.OCR); n++ }
                else -> {
                    misc.suggest(Suggestion(screenshotId = shotId, type = SuggestionType.VOCAB, label = c.word, kind = "VOCAB", body = c.meaning,
                        items = listOf(c.partOfSpeech, c.example, c.synonyms.joinToString(", "), c.antonyms.joinToString(", "), c.pronunciation).joinToString("\n"),
                        confidence = if (c.confidence == Confidence.HIGH) 0.9 else if (c.confidence == Confidence.MEDIUM) 0.6 else 0.3,
                        reason = if (automatic) ReviewReason.LOW_CONFIDENCE.name else ""))
                }
            }
        }
        return n
    }

    private suspend fun saveVocab(c: VocabCandidate, shotId: Long, source: DataSource): Long {
        val key = c.word.trim().lowercase()
        val id = vocab.byKey(key)?.id ?: vocab.insert(
            Vocab(word = c.word.trim(), matchKey = key, meaning = c.meaning, example = c.example, synonyms = c.synonyms.joinToString(", "),
                antonyms = c.antonyms.joinToString(", "), pronunciation = c.pronunciation, partOfSpeech = c.partOfSpeech,
                source = source.name, createdAt = clock(), updatedAt = clock()),
        )
        vocab.attach(VocabScreenshot(id, shotId))
        return id
    }

    /** Adds or edits a word by hand. Returns false if another word already has this spelling. */
    suspend fun saveVocab(v: Vocab): Boolean = db.withTransaction {
        val key = v.word.trim().lowercase()
        if (key.isEmpty() || v.meaning.isBlank()) return@withTransaction false
        val edited = v.copy(word = v.word.trim(), matchKey = key, userEdited = true, updatedAt = clock(), removed = false)
        if (v.id == 0L) {
            val old = vocab.byKey(key)
            if (old != null && !old.removed) return@withTransaction false
            if (old != null) { vocab.update(edited.copy(id = old.id, createdAt = old.createdAt)); true } else vocab.insert(edited.copy(createdAt = clock())) > 0
        } else vocab.update(edited) == 1
    }

    suspend fun setLearnStatus(id: Long, status: LearnStatus) {
        val v = vocab.get(id) ?: return
        vocab.update(v.copy(status = status.name, updatedAt = clock()))
    }

    suspend fun removeVocab(id: Long) {
        val v = vocab.get(id) ?: return
        vocab.update(v.copy(removed = true, updatedAt = clock()))
    }

    /** Records that the user chose this kind for a title so later processing keeps it. */
    suspend fun correctTitleKind(titleId: Long, kind: MediaKind) = db.withTransaction {
        val t = watch.get(titleId) ?: return@withTransaction
        misc.putCorrection(CorrectionRow("title:${t.matchKey}", kind.name, clock()))
        val key = t.matchKey
        if (watch.all().none { it.id != t.id && it.matchKey == key && it.kind == kind.name }) {
            watch.updateTitle(t.copy(kind = kind.name, userEdited = true))
            watch.removeEntries(titleId)
            watch.addEntry(WatchlistEntry(ensureList(kind.listName, kind), titleId))
        }
    }

    /** Merges [from] into [into]: screenshots and links move over, the user's progress on [into] is kept, [from] is removed. */
    suspend fun mergeTitles(from: Long, into: Long): Unit = db.withTransaction {
        if (from == into) return@withTransaction
        val a = watch.get(from) ?: return@withTransaction
        val b = watch.get(into) ?: return@withTransaction
        watch.attachments().filter { it.titleId == from }.forEach { watch.attach(TitleScreenshot(into, it.screenshotId)) }
        watch.updateTitle(
            b.copy(
                rating = b.rating ?: a.rating, notes = listOf(b.notes, a.notes).filter { it.isNotBlank() }.distinct().joinToString("\n\n"),
                sourceLink = b.sourceLink.ifBlank { a.sourceLink }, genre = b.genre.ifBlank { a.genre }, year = b.year ?: a.year,
                status = if (WatchStatus.from(b.status) == WatchStatus.PLANNED) a.status else b.status,
                completedAt = b.completedAt ?: a.completedAt, userEdited = true,
            ),
        )
        removeTitle(from)
    }

    /** Creates or revives a title and files it in the default list for its kind. Never alters progress. */
    suspend fun createTitle(
        name: String, kind: MediaKind, shotId: Long? = null,
        source: DataSource = DataSource.OCR, year: Int? = null, genre: String = "", sourceLink: String = "",
    ): Long = db.withTransaction {
        val key = TitleNormalizer.key(name)
        val existing = watch.all().firstOrNull { it.matchKey == key && it.kind == kind.name }
        val id = if (existing != null) {
            if (existing.removed) watch.updateTitle(existing.copy(removed = false))
            existing.id
        } else {
            watch.insertTitle(MediaTitle(title = name.trim(), matchKey = key, kind = kind.name, createdAt = clock(), source = source.name,
                year = year, genre = genre, sourceLink = sourceLink, userEdited = source == DataSource.USER))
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
        val completed = if (status == WatchStatus.COMPLETED) t.completedAt ?: clock() else null
        val started = if (status == WatchStatus.WATCHING || status == WatchStatus.COMPLETED) t.startedAt ?: clock() else t.startedAt
        watch.updateTitle(t.copy(status = status.name, completedAt = completed, startedAt = started, userEdited = true))
    }

    /** Returns false if another entry of the same kind already has this name. */
    suspend fun saveTitle(updated: MediaTitle): Boolean =
        watch.updateTitle(updated.copy(matchKey = TitleNormalizer.key(updated.title), userEdited = true)) == 1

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
        } else if (s.type == SuggestionType.VOCAB) {
            val f = s.items.lines()
            saveVocab(
                VocabCandidate(s.label, s.body, f.getOrElse(0) { "" }, f.getOrElse(1) { "" }, f.getOrElse(2) { "" }.split(',').map { it.trim() }.filter { it.isNotEmpty() },
                    f.getOrElse(3) { "" }.split(',').map { it.trim() }.filter { it.isNotEmpty() }, f.getOrElse(4) { "" }, Confidence.HIGH),
                s.screenshotId, DataSource.OCR,
            )
        } else if (s.type == SuggestionType.CATEGORY) {
            setCategory(s.screenshotId, Category.from(s.kind))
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

    /** A note typed by the user. It never needs a screenshot; one can be attached later. */
    suspend fun createNote(
        title: String, body: String, kind: NoteKind = NoteKind.GENERAL, items: List<String> = emptyList(),
        labels: List<String> = emptyList(), color: Int = 0, screenshotId: Long? = null,
    ): Long = db.withTransaction {
        val id = notes.insert(Note(kind = kind.name, title = title, generated = "", userText = body, createdAt = clock(), updatedAt = clock(), color = color, source = DataSource.USER.name))
        items.filter { it.isNotBlank() }.forEachIndexed { i, t -> notes.insertItem(NoteItem(noteId = id, text = t.trim(), position = i)) }
        labels.map { it.trim() }.filter { it.isNotEmpty() }.forEach { notes.addLabel(NoteLabel(id, it)) }
        if (screenshotId != null) notes.attach(NoteScreenshot(id, screenshotId))
        id
    }

    suspend fun editNote(id: Long, title: String, userText: String?) {
        val n = notes.get(id) ?: return
        notes.update(n.copy(title = title, userText = userText, updatedAt = clock()))
    }

    suspend fun setPinned(ids: List<Long>, pinned: Boolean) = db.withTransaction { ids.forEach { id -> notes.get(id)?.let { notes.update(it.copy(pinned = pinned)) } } }
    suspend fun setArchived(ids: List<Long>, archived: Boolean) = db.withTransaction { ids.forEach { id -> notes.get(id)?.let { notes.update(it.copy(archived = archived, pinned = if (archived) false else it.pinned)) } } }
    suspend fun trash(ids: List<Long>) = db.withTransaction { ids.forEach { id -> notes.get(id)?.let { notes.update(it.copy(trashedAt = clock(), pinned = false)) } } }
    suspend fun restoreFromTrash(ids: List<Long>) = db.withTransaction { ids.forEach { id -> notes.get(id)?.let { notes.update(it.copy(trashedAt = null)) } } }
    suspend fun setColor(ids: List<Long>, color: Int) = db.withTransaction { ids.forEach { id -> notes.get(id)?.let { notes.update(it.copy(color = color)) } } }
    suspend fun deleteForever(id: Long) { notes.get(id)?.let { notes.delete(it) } }
    suspend fun purgeOldTrash(days: Int = 30) = notes.purgeTrash(clock() - days * 86_400_000L)

    suspend fun setLabels(noteId: Long, labels: List<String>) = db.withTransaction {
        notes.clearLabels(noteId)
        labels.map { it.trim().take(30) }.filter { it.isNotEmpty() }.distinct().forEach { notes.addLabel(NoteLabel(noteId, it)) }
    }

    /** A copy with the same content, items, labels and sources; timestamps are new. */
    suspend fun duplicateNote(id: Long): Long? = db.withTransaction {
        val n = notes.get(id) ?: return@withTransaction null
        val copy = notes.insert(n.copy(id = 0, title = n.title + " (copy)", dedupeKey = null, pinned = false, archived = false, trashedAt = null, createdAt = clock(), updatedAt = clock()))
        notes.items(id).forEach { notes.insertItem(it.copy(id = 0, noteId = copy)) }
        notes.labels().filter { it.noteId == id }.forEach { notes.addLabel(it.copy(noteId = copy)) }
        notes.attachments().filter { it.noteId == id }.forEach { notes.attach(it.copy(noteId = copy)) }
        copy
    }

    suspend fun toggleItem(item: NoteItem) { notes.updateItem(item.copy(checked = !item.checked)); notes.get(item.noteId)?.let { notes.update(it.copy(updatedAt = clock())) } }

    /** Saves a link by hand. Returns null when [input] is not a web link; never opens it. */
    suspend fun saveLinkManually(input: String, title: String = "", description: String = "", category: String = "", screenshotId: Long? = null, noteId: Long? = null): Long? {
        val link = LinkExtractor.normalizeWeb(input.trim()) ?: return null
        val key = LinkExtractor.dedupeKey(link)
        links.savedByKey(key)?.let { return it.id }
        return links.insertSaved(SavedLink(url = link.value, dedupeKey = key, title = title.trim(), description = description.trim(), domain = link.domain.orEmpty(),
            category = category.trim(), screenshotId = screenshotId, noteId = noteId, createdAt = clock())).takeIf { it > 0 }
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
        misc.putCorrection(CorrectionRow("shot:$shotId", category.name, clock()))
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
