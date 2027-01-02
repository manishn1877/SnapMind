# OCR and intelligence

OCR uses the ML Kit Text Recognition models bundled in the app, on device: Latin, Devanagari, Chinese,
Japanese and Korean. Pick the default in Settings, or read one screenshot again in another language from
the reading screen. One model runs at a time; there is no automatic language detection. Kannada, Tamil,
Telugu, handwriting and mathematical notation are not supported. Long images are read in overlapping slices.

Reading order, paragraphs, headings, lists, code and simple table rows are inferred from line positions and
will sometimes be wrong. Corrections are stored separately from the recognised text, are used by search, and
survive reading the screenshot again.

Apart from the optional AI reader described below, everything after OCR is rules. SnapMind ships no AI model, downloads none and has no semantic search.

## Titles
A list is recognised from (a) two or more names in a small built-in reference list, or (b) a heading
such as "Top 5 movies to watch" followed by lines. Confidence: known name = high, bulleted line under
a heading = medium, other lines = low (always a suggestion). Matching ignores case, accents, year and
season, knows a few alternative names, tolerates spacing errors, asks when spelling is merely close,
and never merges differing sequel numbers.

## Limits
* Unknown titles without a heading or list markers are missed.
* Ordinary words that are also titles can be proposed in the wrong context.
* Seasons of one show merge into one entry.
* Categories come from keywords and will sometimes be wrong; change them by hand.
* "Dates", "products" and "locations" are best-effort text matches.
* Sensitive-text covering can miss things. Always check before sharing. Blur and pixelation can be
  partly reversible; use Redact for secrets.

## Free online sorting

Off until the user agrees. `core/Lookup.kt` picks short name-like lines; `app/.../lookup` checks them against
Wikipedia page descriptions, AniList and TVmaze, and a lone word against dictionaryapi.dev. Only an exact name counts.
It is not an AI model. ML Kit's recognition models cannot be trained by the app.

## Comment answers and the optional AI reader

`core/CommentAnswers.kt` runs on the phone. It looks for a question ("which movie is this?", "anime name?",
"sauce?") followed by a reply, or a caption such as "Movie name: …". It only returns words that are on screen.
Unsure replies wait in Discoveries. It handles English questions; other wording is not recognised.

The AI reader (`app/.../ai`) is off by default. It sends recognised text to an OpenAI-compatible
`chat/completions` address with the user's key, and reads back a topic, a name and at most two sentences
(`core/AiReading.kt`). The text is treated as data: the reply can only create an entry or a note. A name that
does not appear in the screenshot waits for confirmation.
