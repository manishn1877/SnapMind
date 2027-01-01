package app.snapmind.core

import org.junit.Assert.*
import org.junit.Test

class CommentAnswersTest {
    private val instagram = "Comments\nrahul_k 2w\nwhich movie is this?\nReply\ncine.addict 2w\nIt's Coherence (2013)\n24 likes\nReply"

    @Test fun instagramReplyNamesTheMovie() {
        val a = CommentAnswers.find(instagram)!!
        assertEquals("Coherence (2013)", a.title)
        assertEquals(MediaKind.MOVIE, a.kind)
        assertEquals(Confidence.HIGH, a.confidence)
        assertEquals(2, Summary.sentences(a.note).size)
    }

    @Test fun youtubeBareReplyNamesTheAnime() {
        val a = CommentAnswers.find("@sam · 3 days ago\nAnime name please?\n12\n2 replies\n@otaku99 · 2 days ago\nVinland Saga")!!
        assertEquals("Vinland Saga", a.title)
        assertEquals(MediaKind.ANIME, a.kind)
    }

    @Test fun chatterAndOtherQuestionsAreNotAnswers() {
        assertNull(CommentAnswers.find("which movie is this?\nsame question\nsomeone tell me\nReply\nplease bro"))
        assertNull(CommentAnswers.find("What a great movie\nLoved it"))
        assertNull(CommentAnswers.find("which movie is this?\nReply\n5 likes"))
    }

    @Test fun loneLowercaseReplyWaitsForReview() {
        assertEquals(Confidence.LOW, CommentAnswers.find("movie name?\nthe silent voyage")?.confidence ?: Confidence.LOW)
        assertEquals(Confidence.LOW, CommentAnswers.find("sauce?\nPaper Lanterns")!!.confidence)
    }

    @Test fun captionLabel() {
        val a = CommentAnswers.find("Reels\nAnime: Frieren\nfollow for more")!!
        assertEquals(MediaKind.ANIME, a.kind)
        assertTrue(a.title.startsWith("Frieren"))
    }

    @Test fun analysisFilesTheAnswerAsATitleNotANote() {
        val a = ScreenshotAnalyzer.analyze(instagram)
        assertEquals(Category.MOVIES, a.category)
        assertNull(a.note)
        assertNotNull(a.watch!!.note)
        assertEquals(1, a.watch!!.titles.size)
    }

    @Test fun wordMeaningFromReply() {
        val w = CommentAnswers.word("what does ephemeral mean?\nuser_1 1d\nit means lasting a very short time")!!
        assertEquals("ephemeral", w.word)
        assertEquals("lasting a very short time", w.meaning)
    }

    @Test fun briefKeepsTwoSentences() {
        assertEquals("One thing happened. Then another.", Summary.brief(listOf("One thing", "happened. Then another. And a third.")))
    }

    @Test fun aiReplyIsParsedAndChecked() {
        val f = AiReading.parse("TOPIC: MOVIE\nTITLE: Coherence\nNOTE: One. Two. Three.", instagram)!!
        assertTrue(f.grounded)
        assertEquals("One. Two.", f.note)
        assertFalse(AiReading.parse("TOPIC: MOVIE\nTITLE: Inception\nNOTE: Guess.", instagram)!!.grounded)
        assertEquals(AiTopic.NONE, AiReading.parse("TOPIC: NONE", instagram)!!.topic)
        assertNull(AiReading.parse("Sure! Here is what I found.", instagram))
    }
}
