package app.snapmind.core

/**
 * A small offline reference list of well-known titles. It lets a bare list of names be recognised
 * without any "watch" wording. It is deliberately modest: unknown titles are still picked up from
 * lists that have a recognisable heading.
 */
object KnownTitles {
    private fun names(block: String) = block.trimIndent().lines().flatMap { it.split(';') }.map { it.trim() }.filter { it.isNotEmpty() }

    private val anime = names(
        """
        Attack on Titan;Death Note;Demon Slayer;Naruto;Naruto Shippuden;One Piece;Bleach;Jujutsu Kaisen;My Hero Academia
        Fullmetal Alchemist Brotherhood;Hunter x Hunter;Steins;Gate;Code Geass;Cowboy Bebop;Neon Genesis Evangelion
        One Punch Man;Mob Psycho 100;Tokyo Ghoul;Sword Art Online;Dragon Ball Z;Dragon Ball Super;Chainsaw Man
        Spy x Family;Vinland Saga;Frieren Beyond Journey's End;Solo Leveling;Haikyu;Black Clover;Fairy Tail;Dr. Stone
        The Promised Neverland;Re:Zero;Your Name;Spirited Away;A Silent Voice;Violet Evergarden;Made in Abyss
        Parasyte;Erased;Monster;Berserk;Gintama;Blue Lock;Dandadan;Oshi no Ko;Tokyo Revengers;Fire Force
        Mushoku Tensei;Overlord;No Game No Life;Toradora;Clannad;Samurai Champloo;Akira;Princess Mononoke
        """,
    ).filter { it != "Steins" && it != "Gate" } + "Steins;Gate"

    private val movies = names(
        """
        Inception;Interstellar;The Dark Knight;Pulp Fiction;Fight Club;Forrest Gump;The Matrix;Parasite;Whiplash
        The Shawshank Redemption;The Godfather;Oppenheimer;Dune;Dune Part Two;Joker;Gladiator;Titanic;Avatar
        The Prestige;Shutter Island;Django Unchained;Goodfellas;Se7en;The Silence of the Lambs;La La Land
        Everything Everywhere All at Once;Mad Max Fury Road;Blade Runner 2049;Arrival;Memento;The Departed
        3 Idiots;Dangal;Sholay;Lagaan;Andhadhun;Drishyam;Tumbbad;Baahubali The Beginning;RRR;Kantara;Jawan
        Zindagi Na Milegi Dobara;Taare Zameen Par;Gangs of Wasseypur;12th Fail;Swades;Rang De Basanti
        """,
    )

    private val tv = names(
        """
        Breaking Bad;Better Call Saul;Game of Thrones;House of the Dragon;Stranger Things;The Office;Friends
        The Sopranos;The Wire;Chernobyl;Dark;Black Mirror;The Boys;The Last of Us;Succession;Severance
        Sherlock;Peaky Blinders;Money Heist;Squid Game;The Bear;Shogun;Westworld;True Detective;Fargo
        Mirzapur;Sacred Games;The Family Man;Panchayat;Scam 1992;Paatal Lok;Kota Factory;Arcane
        """,
    )

    val aliases: Map<String, String> = mapOf(
        "shingeki no kyojin" to "attack on titan",
        "kimetsu no yaiba" to "demon slayer",
        "demon slayer kimetsu no yaiba" to "demon slayer",
        "boku no hero academia" to "my hero academia",
        "kimi no na wa" to "your name",
        "sousou no frieren" to "frieren beyond journeys end",
        "frieren" to "frieren beyond journeys end",
    )

    /** key -> (display name, kind). Built lazily because key() consults [aliases]. */
    val index: Map<String, Pair<String, MediaKind>> by lazy {
        buildMap {
            anime.forEach { put(TitleNormalizer.key(it), it to MediaKind.ANIME) }
            movies.forEach { put(TitleNormalizer.key(it), it to MediaKind.MOVIE) }
            tv.forEach { put(TitleNormalizer.key(it), it to MediaKind.TV) }
        }
    }
}
