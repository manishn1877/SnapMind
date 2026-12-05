# OCR and intelligence

OCR: ML Kit Text Recognition, bundled Latin model, on device. Japanese, Chinese, Korean and
Devanagari text are not recognised. Long images are read in overlapping slices. The recognised text
is shown in the viewer so it can be checked.

Everything after OCR is rules (level 1). There is **no AI model** in 0.1.0, no model download, no
semantic search and no cloud call.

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
