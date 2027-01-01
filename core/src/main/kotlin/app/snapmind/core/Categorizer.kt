package app.snapmind.core

enum class Category(val label: String) {
    CHATS("Chats"), DOCUMENTS("Documents"), PAYMENTS("Payments"), WEBSITES("Websites"),
    SOCIAL("Social media"), MOVIES("Movies"), TV("TV shows"), ANIME("Anime"), VOCABULARY("Vocabulary"), IDEAS("Ideas"), SHOPPING("Shopping"),
    EDUCATION("Study"), PROGRAMMING("Programming"), TRAVEL("Travel"), FOOD("Food"),
    GAMES("Games"), OTHER("Other");

    companion object {
        fun from(name: String?): Category = entries.firstOrNull { it.name == name } ?: OTHER
    }
}

data class Classification(val category: Category, val score: Int)

/** Weighted keyword rules. Anything without enough evidence stays [Category.OTHER]. */
object Categorizer {
    private fun rules(vararg strong: String, weak: List<String> = emptyList()) =
        strong.map { it to 3 } + weak.map { it to 1 }

    private val table: Map<Category, List<Pair<Regex, Int>>> = mapOf(
        Category.PAYMENTS to rules("upi", "transaction id", "paid to", "payment successful", "payment of", "debited", "credited", "utr", "invoice", weak = listOf("payment", "amount", "bank", "balance", "receipt", "wallet")),
        Category.CHATS to rules("typing…", "typing\\.\\.\\.", "type a message", "last seen", "whatsapp", "end-to-end encrypted", weak = listOf("online", "delivered", "message", "reply", "forwarded")),
        Category.SOCIAL to rules("retweet", "reposts", "followers", "instagram", "subreddit", "upvote", weak = listOf("likes", "follow", "comments", "share", "views", "story", "post")),
        Category.SHOPPING to rules("add to cart", "buy now", "add to bag", "free delivery", "in stock", "out of stock", weak = listOf("price", "off", "offer", "deal", "mrp", "cart", "order", "seller", "delivery")),
        Category.PROGRAMMING to rules("public static void", "def \\w+\\(", "fun \\w+\\(", "console\\.log", "#include", "import java", "nullpointerexception", "traceback", "git commit", weak = listOf("class", "return", "function", "const", "var", "error", "exception", "python", "java", "kotlin", "javascript", "github", "compile")),
        Category.EDUCATION to rules("syllabus", "chapter \\d+", "lecture", "assignment", "exam", "theorem", weak = listOf("definition", "question", "answer", "study", "course", "university", "college", "notes", "learn")),
        Category.TRAVEL to rules("boarding pass", "pnr", "check-in", "departure", "arrival", "flight", "itinerary", weak = listOf("hotel", "booking", "ticket", "airport", "train", "trip", "destination", "seat")),
        Category.FOOD to rules("recipe", "ingredients", "restaurant", "swiggy", "zomato", weak = listOf("menu", "cook", "tbsp", "tsp", "delicious", "calories", "dish", "order food")),
        Category.GAMES to rules("achievement unlocked", "game over", "level up", "playstation", "xbox", "nintendo", weak = listOf("score", "level", "player", "quest", "rank", "match", "game", "steam")),
        Category.ANIME to rules("anime", "manga", "crunchyroll", "myanimelist", "anilist", weak = listOf("episode", "season", "otaku", "shonen")),
        Category.MOVIES to rules("imdb", "netflix", "movie", "movies", "prime video", "hotstar", "rotten tomatoes", "tv series", "web series", weak = listOf("watch", "film", "trailer", "episode", "season", "cinema", "director", "cast")),
        Category.TV to rules("tv show", "tv shows", "web series", "season \\d+ episode", "binge", weak = listOf("episode", "season", "series", "showrunner")),
        Category.VOCABULARY to rules("vocabulary", "word of the day", "synonyms?:", "antonyms?:", "meaning:", "definition:", weak = listOf("noun", "verb", "adjective", "adverb", "pronunciation", "example sentence")),
        Category.IDEAS to rules("my idea", "idea:", "brainstorm", "to-?do", "note to self", weak = listOf("plan", "concept", "maybe")),
        Category.DOCUMENTS to rules("terms and conditions", "dear sir", "to whom it may concern", "signature", weak = listOf("document", "page \\d+", "certificate", "application", "subject", "pdf")),
        Category.WEBSITES to rules(weak = listOf("https?://\\S+", "www\\.\\S+", "privacy policy", "sign in", "cookies", "read more")),
    ).mapValues { (_, list) -> list.map { (p, w) -> Regex("(?<![A-Za-z])(?:$p)(?![A-Za-z])", RegexOption.IGNORE_CASE) to w } }

    internal const val THRESHOLD = 3

    /** All categories with evidence, strongest first. */
    fun rank(text: String, fileName: String = "", watch: WatchDetection? = null): List<Classification> {
        val top = classify(text, fileName, watch)
        if (watch != null && (watch.titles.size >= 2 || watch.note != null) && top.score == 10) return listOf(top)
        val haystack = "$text\n${fileName.replace('_', ' ')}"
        return table.map { (category, patterns) ->
            Classification(category, patterns.sumOf { (re, weight) -> if (re.containsMatchIn(haystack)) weight else 0 })
        }.filter { it.score > 0 }.sortedByDescending { it.score }
    }

    fun classify(text: String, fileName: String = "", watch: WatchDetection? = null): Classification {
        if (watch != null && (watch.titles.size >= 2 || watch.note != null)) {
            if (watch.kind == MediaKind.ANIME) return Classification(Category.ANIME, 10)
            if (watch.kind == MediaKind.GAME) return Classification(Category.GAMES, 10)
            if (watch.kind == MediaKind.TV || watch.kind == MediaKind.WEB_SERIES) return Classification(Category.TV, 10)
            if (watch.kind != MediaKind.BOOK) return Classification(Category.MOVIES, 10)
        }
        val haystack = "$text\n${fileName.replace('_', ' ')}"
        var best = Classification(Category.OTHER, 0)
        for ((category, patterns) in table) {
            val score = patterns.sumOf { (re, weight) -> if (re.containsMatchIn(haystack)) weight else 0 }
            if (score > best.score) best = Classification(category, score)
        }
        return if (best.score >= THRESHOLD) best else Classification(Category.OTHER, best.score)
    }

    /** Up to six descriptive tags drawn from the text. */
    fun tags(text: String, category: Category): List<String> {
        val tags = linkedSetOf<String>()
        if (category != Category.OTHER) tags += category.name.lowercase()
        val lower = text.lowercase()
        listOf("java", "kotlin", "python", "javascript", "upi", "netflix", "crunchyroll", "imdb", "amazon", "flipkart", "github", "youtube", "recipe", "flight", "hotel", "invoice", "otp")
            .filter { Regex("\\b$it\\b").containsMatchIn(lower) }.forEach { tags += it }
        if (LinkExtractor.extract(text).any { it.type == LinkType.WEB }) tags += "link"
        return tags.take(6)
    }
}
