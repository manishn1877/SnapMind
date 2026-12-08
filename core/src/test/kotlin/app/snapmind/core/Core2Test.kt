package app.snapmind.core

import org.junit.Assert.*
import org.junit.Test

class Core2Test {
    @Test fun versionOrdering() {
        assertTrue(UpdateCheck.isNewer("0.1.0", "v2.0.0"))
        assertTrue(UpdateCheck.isNewer("2.0.0", "2.0.1"))
        assertFalse(UpdateCheck.isNewer("2.0.0", "2.0.0"))
        assertFalse(UpdateCheck.isNewer("2.1.0", "2.0.9"))
        assertTrue(UpdateCheck.isNewer("2.10.0", "2.9.0").not())
    }
    @Test fun prereleaseAndGarbage() {
        assertFalse(UpdateCheck.isNewer("2.0.0", "2.1.0-beta.1"))
        assertTrue(UpdateCheck.isNewer("2.0.0", "2.1.0-beta.1", allowPrerelease = true))
        assertTrue(Version.parse("2.0.0")!! > Version.parse("2.0.0-rc.1")!!)
        assertTrue(Version.parse("1.0.0-beta.2")!! > Version.parse("1.0.0-beta.1")!!)
        assertTrue(Version.parse("1.0.0-beta.11")!! > Version.parse("1.0.0-beta.2")!!)
        assertNull(Version.parse("latest")); assertNull(Version.parse(null))
        assertFalse(UpdateCheck.isNewer("2.0.0", "nightly"))
        assertEquals(Version(2, 0, 0), Version.parse("v2"))
    }
    @Test fun apkPicking() {
        val names = listOf("SnapMind-2.0.0-arm64-v8a-release.apk", "SnapMind-2.0.0-x86_64-release.apk", "SnapMind-2.0.0-universal-release.apk", "SHA256SUMS.txt")
        assertEquals(names[0], UpdateCheck.pickApk(names, listOf("arm64-v8a", "armeabi-v7a")))
        assertEquals(names[2], UpdateCheck.pickApk(names, listOf("mips")))
        assertNull(UpdateCheck.pickApk(listOf("notes.txt"), listOf("arm64-v8a")))
        assertNull(UpdateCheck.pickApk(listOf("app-arm64-v8a-debug.apk"), listOf("arm64-v8a")))
    }
    @Test fun checksums() {
        val hex = "a".repeat(64)
        val parsed = Checksums.parse("$hex  app/SnapMind-1.apk\n${"B".repeat(64)} *Other.apk\nnot a line\n")
        assertEquals(hex, parsed["SnapMind-1.apk"]); assertEquals("b".repeat(64), parsed["Other.apk"])
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Checksums.sha256("abc".byteInputStream()))
        assertTrue(Checksums.matches("ABC".padEnd(64, '0'), "abc".padEnd(64, '0')))
        assertFalse(Checksums.matches(hex, null)); assertFalse(Checksums.matches(hex, "b".repeat(64))); assertFalse(Checksums.matches(hex, "abc"))
    }
    @Test fun vocabularyPairs() {
        val v = VocabDetector.detect("Vocabulary\n1. ephemeral - lasting a very short time\n2. ubiquitous - found everywhere\nSynonyms: omnipresent, universal\nExample: Phones are ubiquitous.\n3. candid (adj) = honest and open")
        assertEquals(listOf("ephemeral", "ubiquitous", "candid"), v.map { it.word })
        assertEquals(Confidence.HIGH, v[0].confidence)
        assertEquals(listOf("omnipresent", "universal"), v[1].synonyms)
        assertEquals("Phones are ubiquitous.", v[1].example)
        assertEquals("adj", v[2].partOfSpeech)
    }
    @Test fun vocabularyRejectsOrdinaryText() {
        assertTrue(VocabDetector.detect("Total: 450 rupees\nTime: 10:30 AM").isEmpty())
        assertTrue(VocabDetector.detect("Status: delivered\nName: Ravi").isEmpty())
        assertTrue(VocabDetector.detect("see https://example.com - great site").isEmpty())
        assertTrue(VocabDetector.detect("I went to the market today and it was fun - really").isEmpty())
        assertTrue(VocabDetector.detect("single - lonely thing").isEmpty())
        assertEquals(1, VocabDetector.detect("Word of the day\nserendipity - a happy accident").size)
    }
    @Test fun confidenceAndReview() {
        assertEquals(0.0, ConfidenceModel.score(0, 0), 0.0)
        assertTrue(ConfidenceModel.score(9, 0) > ConfidenceModel.score(9, 8))
        val clear = ConfidenceModel.classify("Payment successful\nUPI transaction id 123\npaid to Ravi")
        assertEquals(Category.PAYMENTS, clear.category); assertNull(clear.review)
        val none = ConfidenceModel.classify("hello there")
        assertEquals(Category.OTHER, none.category)
    }
    @Test fun correctionWins() {
        val r = ConfidenceModel.classify("Payment successful upi", corrections = mapOf("shot:7" to Category.IDEAS), correctionKey = "shot:7")
        assertEquals(Category.IDEAS, r.category); assertTrue(r.fromCorrection); assertEquals(1.0, r.confidence, 0.0)
    }
    @Test fun statusLegacyAndNew() {
        assertEquals(WatchStatus.PLANNED, WatchStatus.from("UNWATCHED"))
        assertEquals(WatchStatus.COMPLETED, WatchStatus.from("WATCHED"))
        assertEquals(WatchStatus.ON_HOLD, WatchStatus.from("ON_HOLD"))
        assertEquals(WatchStatus.PLANNED, WatchStatus.from("garbage"))
        assertEquals(WatchStatus.ON_HOLD, SearchQueryParser.parse("anime on hold", 0).status)
    }
    @Test fun tvAndNewCategories() {
        assertEquals(Category.VOCABULARY, Categorizer.classify("Vocabulary list\nSynonyms: big, large").category)
        assertEquals(Category.TV, Categorizer.classify("", watch = WatchDetection(MediaKind.TV, listOf(DetectedTitle("A", MediaKind.TV, Confidence.HIGH), DetectedTitle("B", MediaKind.TV, Confidence.HIGH)), null)).category)
    }

    @Test fun autoNotesSkipPrivateAndNoisyCategories() {
        for (c in listOf(Category.SHOPPING, Category.OTHER, Category.DOCUMENTS, Category.WEBSITES, Category.FOOD, Category.IDEAS, Category.EDUCATION, Category.TRAVEL, Category.PROGRAMMING))
            assertTrue(c.name, AutoNotePolicy.allows(c, 0.5))
        for (c in listOf(Category.CHATS, Category.PAYMENTS, Category.SOCIAL, Category.GAMES, Category.ANIME, Category.MOVIES, Category.TV))
            assertFalse(c.name, AutoNotePolicy.allows(c, 0.95))
        assertTrue(AutoNotePolicy.allows(Category.OTHER, 0.0))
        assertFalse(AutoNotePolicy.allows(Category.SHOPPING, 0.1))
        assertTrue(AutoNotePolicy.isWatch(Category.ANIME)); assertFalse(AutoNotePolicy.isWatch(Category.SHOPPING))
    }

    @Test fun generatedNotesAreShortGists() {
        val text = (listOf("Best pasta in Rome") + (1..30).map { "Line number $it of a long article body" }).joinToString("\n")
        val note = NoteGenerator.generate(text, Category.OTHER)!!
        assertEquals("Best pasta in Rome", note.title)
        assertTrue(note.body.lines().size <= 8)
        assertFalse(note.body.contains("Line number 9"))
    }

    @Test fun dateLabels() {
        val z = java.time.ZoneId.of("UTC"); val en = java.util.Locale.ENGLISH
        fun ms(y: Int, m: Int, d: Int) = java.time.LocalDate.of(y, m, d).atTime(12, 0).atZone(z).toInstant().toEpochMilli()
        val now = ms(2026, 12, 6)
        assertEquals("Today", DateLabels.of(ms(2026, 12, 6), now, z, en))
        assertEquals("Yesterday", DateLabels.of(ms(2026, 12, 5), now, z, en))
        assertEquals("Wednesday", DateLabels.of(ms(2026, 12, 2), now, z, en))
        assertEquals("October", DateLabels.of(ms(2026, 10, 1), now, z, en))
        assertEquals("March 2025", DateLabels.of(ms(2025, 3, 1), now, z, en))
        assertEquals("Today", DateLabels.of(now + 1000, now, z, en))
    }
}
