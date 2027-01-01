# OCR and intelligence

OCR uses the ML Kit Text Recognition models bundled in the app, on device: Latin, Devanagari, Chinese,
Japanese and Korean. Pick the default in Settings, or read one screenshot again in another language from
the reading screen. One model runs at a time; there is no automatic language detection. Kannada, Tamil,
Telugu, handwriting and mathematical notation are not supported. Long images are read in overlapping slices.

Reading order, paragraphs, headings, lists, code and simple table rows are inferred from line positions and
will sometimes be wrong. Corrections are stored separately from the recognised text, are used by search, and
survive reading the screenshot again.

Everything after OCR is rules. There is **no AI model**, no model download, no semantic search and no cloud call.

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
