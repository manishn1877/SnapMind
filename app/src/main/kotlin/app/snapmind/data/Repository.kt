package app.snapmind.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import app.snapmind.core.AiFinding
import app.snapmind.core.AiTopic
import app.snapmind.core.Analysis
import app.snapmind.core.CommentAnswers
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
import app.snapmind.core.TextScripts
import app.snapmind.core.TitleNormalizer
import app.snapmind.core.WatchStatus
import app.snapmind.core.VocabCandidate
import app.snapmind.core.VocabDetector
import app.snapmind.core.ConfidenceModel
import app.snapmind.core.AutoNotePolicy
import app.snapmind.core.OcrLine
import app.snapmind.core.ScreenTextCleaner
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
enum class DiscoveryChoice(val label: String) { ANIME("Anime"), MOVIE("Movie"), TV("TV show"), WORD("Vocabulary") }

class Repository(val db: AppDatabase, private val clock: () -> Long = System::currentTimeMillis) {
    val shots = db.shots()
    val organize = db.organize()
    val notes = db.notes()
    val links = db.links()
    val watch = db.watch()
    val misc = db.misc()
    val vocab = db.vocab()

    /** Stores OCR output and derived data. Safe to run again for the same screenshot. */
    suspend fun ingest(shotId: Long, rawText: String, boxes: String, hash: Long, mode: NoteMode, threshold: Double = 0.5, vocabulary: Boolean = true, askFirst: Boolean = false): Unit = db.withTransaction {
        val shot = shots.get(shotId) ?: return@withTransaction
        // The phone's own interface (clock, battery, tab bars) and repeated lines are not content.
        val recognised = cleanedText(rawText, boxes)
        // Everything derived from the screenshot follows the user's fix when there is one.
        val text = shots.correction(shotId)?.text ?: recognised
        val analysis = ScreenshotAnalyzer.analyze(text, shot.displayName)
        val corrections = misc.corrections().associate { it.key to Category.from(it.category) }
        val result = ConfidenceModel.classify(text, shot.displayName, analysis.watch, corrections, "shot:$shotId", threshold)
        val category = if (shot.categoryManual) Category.from(shot.category) else result.category
        shots.putOcr(OcrResult(shotId, recognised, boxes, clock()))
        shots.update(shot.copy(category = category.name, ocrState = OcrState.DONE, dHash = hash, ocrError = null))
        organize.clearAutoTags(shotId)
        analysis.tags.forEach { addTagInternal(shotId, it, manual = false) }
        val found = analysis.links + listOfNotNull(shot.sourceUrl?.let(LinkExtractor::normalizeWeb))
        found.forEach { saveLink(shotId, it) }
        reindex(shotId)
        // Suggestion mode is gone: SnapMind either adds the clear things itself or does nothing.
        if (mode != NoteMode.MANUAL) {
            applyAnalysis(shotId, analysis, category, result.confidence, askFirst)
            if (vocabulary) applyVocab(shotId, text, analysis)
        }
    }

    private fun cleanedText(raw: String, boxes: String): String = try {
        val a = org.json.JSONArray(boxes)
        val lines = (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            OcrLine(o.getString("t"), o.getDouble("l").toFloat(), o.getDouble("y").toFloat(), o.getDouble("r").toFloat(), o.getDouble("b").toFloat())
        }
        if (lines.isEmpty()) raw else ScreenTextCleaner.cleanText(lines)
    } catch (e: org.json.JSONException) { raw }

    /** Applies the current cleaner to text read by earlier versions, and rewrites automatic notes nobody has edited. */
    suspend fun recleanText(): Unit = db.withTransaction {
        val rewritable = setOf(NoteKind.GENERAL.name, NoteKind.EDUCATION.name, NoteKind.LINK.name)
        val attached = notes.attachments()
        for (shot in shots.all()) {
            val read = shots.ocr(shot.id) ?: continue
            val cleaned = cleanedText(read.text, read.boxes)
            if (cleaned != read.text) { shots.putOcr(read.copy(text = cleaned)); reindex(shot.id) }
            val draft = ScreenshotAnalyzer.analyze(textOf(shot.id).orEmpty(), shot.displayName).note ?: continue
            for (a in attached.filter { it.screenshotId == shot.id }) {
                val note = notes.get(a.noteId) ?: continue
                if (note.source != DataSource.OCR.name || note.userText != null || note.trashedAt != null || note.kind !in rewritable) continue
                if (note.generated != draft.body && attached.count { it.noteId == note.id } == 1) notes.update(note.copy(generated = draft.body, updatedAt = clock()))
            }
        }
    }

    /** The user's corrected text if there is one, otherwise what was recognised. */
    suspend fun textOf(shotId: Long): String? = shots.correction(shotId)?.text ?: shots.ocr(shotId)?.text

    /** Saves the user's fix. The image and the recognised text are not changed; a blank fix removes the correction. */
    suspend fun correctText(shotId: Long, text: String): Unit = db.withTransaction {
        if (shots.get(shotId) == null) return@withTransaction
        val fixed = text.trim()
        if (fixed.isEmpty() || fixed == shots.ocr(shotId)?.text?.trim()) shots.deleteCorrectedText(shotId)
        else {
            shots.putCorrectedText(TextCorrection(shotId, fixed, clock()))
            LinkExtractor.extract(fixed).forEach { saveLink(shotId, it) }
        }
        reindex(shotId)
    }

    /** The user explicitly asked for a note from this screenshot. Returns a short description of the outcome. */
    suspend fun generateNow(shotId: Long): String = db.withTransaction {
        val shot = shots.get(shotId) ?: return@withTransaction "Screenshot not found"
        val text = textOf(shotId) ?: return@withTransaction "Text has not been read yet. Try again shortly."
        val analysis = ScreenshotAnalyzer.analyze(text, shot.displayName)
        val watched = analysis.watch
        if (watched != null) {
            val added = applyAnalysis(shotId, analysis, Category.OTHER, 0.0)
            if (added > 0) "Added $added title(s)" else "Those titles are already saved or were not clear enough"
        } else if (VocabDetector.detect(text).isNotEmpty()) {
            val n = applyVocab(shotId, text, analysis)
            if (n > 0) "Added $n vocabulary word(s)" else "Vocabulary words were already saved"
        } else {
            val draft = analysis.note ?: NoteGenerator.generate(text, Category.from(shot.category))
                ?: return@withTransaction "There is not enough text to make a note"
            saveDraft(shotId, draft)
            "Note saved"
        }
    }

    /** Adds what is clearly in the screenshot. Returns how many titles were created. Unclear things are skipped, not queued. */
    private suspend fun applyAnalysis(shotId: Long, analysis: Analysis, category: Category, confidence: Double, askFirst: Boolean = false): Int {
        var added = 0
        val note = analysis.watch?.note
        val corrections = misc.corrections().associate { it.key to it.category }
        analysis.watch?.titles?.forEach { raw ->
            // A kind the user chose before (e.g. "this is TV, not a movie") wins over detection.
            val t = corrections["title:" + TitleNormalizer.key(raw.title)]?.let { raw.copy(kind = MediaKind.from(it)) } ?: raw
            when (val m = match(t)) {
                is TitleMatch.Same -> { if (watch.get(m.id)?.removed != true) { watch.attach(TitleScreenshot(m.id, shotId)); describe(m.id, note) } }
                // Could be a spelling variant of a saved title or a different one: let the user decide.
                is TitleMatch.Uncertain -> propose(shotId, t, "SIMILAR", m.id, note)
                TitleMatch.New -> when {
                    askFirst || t.confidence == Confidence.LOW -> propose(shotId, t, if (t.confidence == Confidence.LOW) "UNSURE" else "ASK", body = note)
                    else -> { describe(createTitle(t.title, t.kind, shotId), note); added++ }
                }
            }
        }
        // Notes are only for screenshots that are clearly about one thing; never for chats, payments, times or social media.
        if (analysis.watch == null) analysis.note?.takeIf { AutoNotePolicy.allows(category, confidence) }?.let { saveDraft(shotId, it) }
        return added
    }

    /** Writes the short note about a title, only where there is none, so the user's own words stay. */
    private suspend fun describe(titleId: Long, note: String?) {
        if (note.isNullOrBlank()) return
        val t = watch.get(titleId) ?: return
        if (t.notes.isBlank()) watch.updateTitle(t.copy(notes = note))
    }

    /** Files what the user's AI service picked out. Names that are not in the screenshot wait for the user. */
    suspend fun addAiFinding(shotId: Long, f: AiFinding, askFirst: Boolean): Unit = db.withTransaction {
        if (shots.get(shotId) == null) return@withTransaction
        val kind = when (f.topic) {
            AiTopic.ANIME -> MediaKind.ANIME
            AiTopic.MOVIE -> MediaKind.MOVIE
            AiTopic.TV -> MediaKind.TV
            AiTopic.VOCABULARY -> {
                if (f.grounded && vocab.byKey(f.title.trim().lowercase()) == null) saveVocab(VocabCandidate(f.title, f.note, confidence = Confidence.HIGH), shotId, DataSource.AI)
                return@withTransaction
            }
            AiTopic.OTHER -> { if (f.grounded) saveAiNote(shotId, f); return@withTransaction }
            AiTopic.NONE -> return@withTransaction
        }
        val t = DetectedTitle(f.title, kind, if (f.grounded) Confidence.HIGH else Confidence.LOW)
        when (val m = match(t)) {
            is TitleMatch.Same -> { if (watch.get(m.id)?.removed != true) { watch.attach(TitleScreenshot(m.id, shotId)); describe(m.id, f.note) } }
            is TitleMatch.Uncertain -> propose(shotId, t, "SIMILAR", m.id, f.note)
            TitleMatch.New -> if (askFirst || !f.grounded) propose(shotId, t, if (f.grounded) "ASK" else "UNSURE", body = f.note)
            else describe(createTitle(f.title, kind, shotId, DataSource.AI), f.note)
        }
    }

    /** Replaces an untouched automatic note with the AI's two sentences. The user's own notes are left alone. */
    private suspend fun saveAiNote(shotId: Long, f: AiFinding) {
        val mine = notes.attachments().filter { it.screenshotId == shotId }.mapNotNull { notes.get(it.noteId) }
        val replaceable = setOf(NoteKind.GENERAL.name, NoteKind.EDUCATION.name, NoteKind.LINK.name)
        val old = mine.firstOrNull { it.userText == null && it.trashedAt == null && it.source != DataSource.USER.name && it.kind in replaceable }
        when {
            old != null -> notes.update(old.copy(title = f.title, generated = f.note, source = DataSource.AI.name, updatedAt = clock()))
            mine.isEmpty() -> {
                val id = notes.insert(Note(kind = NoteKind.GENERAL.name, title = f.title, generated = f.note, createdAt = clock(), updatedAt = clock(), source = DataSource.AI.name))
                notes.attach(NoteScreenshot(id, shotId))
            }
        }
    }

    /**
     * Sorts screenshots that already have text into anime, movies, shows and words. Titles the user removed stay removed.
     * Returns how many entries were added.
     */
    suspend fun fillTopics(askFirst: Boolean = false, vocabulary: Boolean = true): Int {
        var added = 0
        for (shot in shots.all()) {
            if (shot.hidden || shot.missing) continue
            val text = textOf(shot.id) ?: continue
            val analysis = ScreenshotAnalyzer.analyze(text, shot.displayName)
            added += db.withTransaction {
                var n = 0
                if (analysis.watch != null) n += applyAnalysis(shot.id, analysis, analysis.category, 1.0, askFirst)
                if (vocabulary) n += applyVocab(shot.id, text, analysis)
                n
            }
        }
        return added
    }

    /** Puts a detected title in the Discoveries inbox unless it is already there, saved, or was dismissed before. */
    private suspend fun propose(shotId: Long, t: DetectedTitle, reason: String, possibleTitleId: Long? = null, body: String? = null) {
        if (watch.all().any { it.matchKey == TitleNormalizer.key(t.title) && it.removed }) return
        misc.suggest(Suggestion(screenshotId = shotId, type = "TITLE", label = t.title.trim(), kind = t.kind.name, body = body.orEmpty(), possibleTitleId = possibleTitleId,
            confidence = when (t.confidence) { Confidence.HIGH -> 0.9; Confidence.MEDIUM -> 0.65; Confidence.LOW -> 0.35 }, reason = reason))
    }

    fun discoveries() = misc.suggestions()

    /** The user picked where a discovery belongs. Their choice is remembered for the next time this title appears. */
    suspend fun chooseDiscovery(id: Long, choice: DiscoveryChoice, meaning: String = ""): String = db.withTransaction {
        val d = misc.suggestions().first().firstOrNull { it.id == id } ?: return@withTransaction "Already handled"
        val kind = when (choice) { DiscoveryChoice.ANIME -> MediaKind.ANIME; DiscoveryChoice.MOVIE -> MediaKind.MOVIE; DiscoveryChoice.TV -> MediaKind.TV; DiscoveryChoice.WORD -> null }
        if (kind != null) {
            misc.putCorrection(CorrectionRow("title:${TitleNormalizer.key(d.label)}", kind.name, clock()))
            describe(createTitle(d.label, kind, d.screenshotId, DataSource.USER), d.body)
        } else {
            if (meaning.isBlank()) return@withTransaction "A word needs a meaning"
            val key = d.label.trim().lowercase()
            val id2 = vocab.byKey(key)?.id ?: vocab.insert(Vocab(word = d.label.trim(), matchKey = key, meaning = meaning.trim(), source = DataSource.USER.name, userEdited = true, createdAt = clock(), updatedAt = clock()))
            vocab.attach(VocabScreenshot(id2, d.screenshotId))
        }
        misc.deleteSuggestion(id)
        "Saved"
    }

    suspend fun dismissDiscovery(id: Long) = misc.deleteSuggestion(id)

    /** Adds a title the user selected by hand (for example from the text-selection panel). */
    suspend fun addDiscoveryManually(label: String, shotId: Long, choice: DiscoveryChoice, meaning: String = ""): String {
        val clean = label.replace('\n', ' ').trim()
        if (clean.isEmpty()) return "Nothing selected"
        val rowId = misc.suggest(Suggestion(screenshotId = shotId, type = "TITLE", label = clean, kind = MediaKind.MOVIE.name, confidence = 1.0, reason = "MANUAL"))
        val row = misc.suggestions().first().firstOrNull { it.screenshotId == shotId && it.label == clean }
        return chooseDiscovery(row?.id ?: rowId, choice, meaning)
    }

    private suspend fun match(t: DetectedTitle): TitleMatch =
        TitleMatcher.match(t.title, t.kind, watch.all().map { ExistingTitle(it.id, it.matchKey, MediaKind.from(it.kind)) })

    /** Vocabulary found in a screenshot: only clear word-and-meaning pairs are saved. Returns how many were added. */
    private suspend fun applyVocab(shotId: Long, text: String, analysis: Analysis): Int {
        if (analysis.watch != null) return 0
        var n = 0
        (listOfNotNull(CommentAnswers.word(text)) + VocabDetector.detect(text)).distinctBy { it.word.lowercase() }.forEach { c ->
            val existing = vocab.byKey(c.word.trim().lowercase())
            when {
                existing != null && !existing.removed -> vocab.attach(VocabScreenshot(existing.id, shotId))
                existing != null -> Unit // the user deleted it; do not bring it back
                c.confidence != Confidence.LOW -> { saveVocab(c, shotId, DataSource.OCR); n++ }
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

    /** Creates the note on first call and updates it afterwards. Used by the editor's autosave, so it must be idempotent. */
    suspend fun autosaveNote(
        id: Long?, title: String, body: String, kind: NoteKind, items: List<String>, labels: List<String>, screenshotId: Long?,
    ): Long = db.withTransaction {
        val clean = title.trim().ifEmpty { (body.lines().firstOrNull { it.isNotBlank() } ?: items.firstOrNull { it.isNotBlank() } ?: kind.label).take(60) }
        if (id == null || notes.get(id) == null) return@withTransaction createNote(clean, body, kind, items, labels, screenshotId = screenshotId)
        val n = notes.get(id)!!
        notes.update(n.copy(title = clean, userText = body, updatedAt = clock()))
        val old = notes.items(id)
        val wanted = items.filter { it.isNotBlank() }.map { it.trim() }
        // Keep ticks on items whose text did not change.
        old.forEach { notes.deleteItem(it) }
        wanted.forEachIndexed { i, t -> notes.insertItem(NoteItem(noteId = id, text = t, checked = old.any { it.text == t && it.checked }, position = i)) }
        notes.clearLabels(id)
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
                body = textOf(shotId).orEmpty(),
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
            q.terms.any(TextScripts::needsSubstringSearch) -> {
                val t = q.terms.sortedByDescending { it.length }
                shots.searchSubstring(t[0], t.getOrElse(1) { "" }, t.getOrElse(2) { "" }, q.category?.name, from, to, q.favoritesOnly)
            }
            match != null -> shots.search(match, q.category?.name, from, to, q.favoritesOnly)
            q.category != null || q.fromMillis != null || q.favoritesOnly -> shots.filter(q.category?.name, from, to, q.favoritesOnly)
            else -> emptyList()
        }
        if (q.terms.isEmpty()) return SearchResults(screenshots = screenshots)
        fun all(text: String) = q.terms.all { text.contains(it, ignoreCase = true) }
        // The longest term narrows the most before the row limit applies.
        val first = q.terms.maxBy { it.length }
        return SearchResults(
            screenshots = screenshots,
            titles = watch.all().filter { !it.removed && all(it.title) }.take(50),
            notes = notes.search(first).filter { all(it.title + " " + it.generated + " " + it.userText.orEmpty()) },
            links = links.search(first).filter { all(it.value) },
            collections = organize.collections().filter { all(it.name) },
        )
    }

    /**
     * One-time clean-up for notes made by older versions: automatic notes you never touched that are about
     * chats or payments go to the trash (restorable for 30 days). Returns how many moved.
     */
    suspend fun tidyAutoNotes(): Int = db.withTransaction {
        val junk = notes.all().filter { it.source == DataSource.OCR.name && it.userText == null && it.trashedAt == null &&
            it.kind in setOf(NoteKind.CONVERSATION.name, NoteKind.PAYMENT.name) }
        junk.forEach { notes.update(it.copy(trashedAt = clock(), pinned = false)) }
        junk.size
    }

    /**
     * Makes short notes for screenshots that already have recognised text but no note yet, using the same
     * rules as new screenshots. Chats, payments, social posts, games, vocabulary and watch screenshots are skipped.
     * Returns how many notes were made.
     */
    suspend fun fillNotes(): Int {
        val attached = notes.attachments().map { it.screenshotId }.toHashSet()
        var made = 0
        for (shot in shots.all()) {
            if (shot.hidden || shot.missing || shot.id in attached) continue
            val text = textOf(shot.id) ?: continue
            val analysis = ScreenshotAnalyzer.analyze(text, shot.displayName)
            if (analysis.watch != null || VocabDetector.detect(text).isNotEmpty()) continue
            val category = if (shot.categoryManual) Category.from(shot.category) else analysis.category
            val draft = analysis.note?.takeIf { AutoNotePolicy.allows(category, 1.0) } ?: continue
            saveDraft(shot.id, draft)
            made++
        }
        return made
    }
}
