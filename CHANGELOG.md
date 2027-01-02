# Changelog

## 0.3.8 (2 January 2027)
* Titles are confirmed on Wikipedia, AniList or TVmaze before being saved, when online checking is on.
* No automatic general notes. Library has Anime, Movies, Shows, Words and Others; My notes is under More.
* Translucent "glass" design.
* AI reading offers Groq and OpenRouter besides Gemini, with a key test.
* Search Google and Search IMDb buttons on each title.

## 0.3.7 (2 January 2027)
* Fixed: text recognition crashed in release builds since 0.3.5 (code shrinking removed parts of ML Kit).
* Three tabs: Gallery, Library, More. Search and topic lists, including Others, are in Library.
* Reading is automatic; Run and Stop are gone.
* Viewer actions are at the bottom, with Delete (also removes the image from the phone gallery).
* Optional free online sorting through Wikipedia, AniList and dictionaryapi.dev.
* Status-bar and filler lines are removed from recognised text and notes.
* Settings are grouped.

## 0.3.6 (1 January 2027)
* Comment threads: when a screenshot asks "which movie is this?" and a reply names it, the title is filed under Anime, Movies or Shows with a two-sentence note. Works on the phone, offline. A reply SnapMind is unsure of waits in Discoveries.
* Notes has topic tabs: All notes, Anime, Movies, Shows, Words. Screenshots read by earlier versions are sorted once after updating.
* Optional AI reading with your own API key (Google Gemini by default). Off until you agree; sends recognised text only, never images; chats, payments and documents are skipped when recognised as such.
* Automatic notes from posts and articles are cut to two sentences; cards are quieter.
* Reading screen: paragraphs, headings, lists, code and table rows; text size and spacing; read-aloud; save a passage to notes; remembers your place.
* Correct recognised text without changing the image, and read one screenshot again in another language.
* Recognition for Devanagari, Chinese, Japanese and Korean.
* Fixes: column and table reading order; repeated values and code braces no longer dropped; Indic and Japanese search and titles; "completed" and similar words are searchable; backups keep what reminders and saved links point to.
* Database version 3.

## 0.3.5

- Add in-app update notices and improve optional Android update notifications.
- Require signed, tested builds before publishing releases.

## 0.3.4 (9 December 2026)
* Tests: UI tests for the editor tool groups and the Discoveries inbox. CI now attaches emulator screenshots of the screens it tests.
* Docs: what remains is listed honestly in docs/PROGRESS-0.3.2.md.

## 0.3.3 (8 December 2026)
* Image editor: tools are grouped into Markup, Privacy, Adjust and Create. Only the chosen group's tools are shown, with the ink colours under Markup. Rectangle and Circle replace Box and Oval.
* Saving is now three clear choices: save an edited copy (then pick a format), save as an editable project, or discard changes. The original is never overwritten.
* New note editor: a plain title and writing area that saves by itself shortly after you stop typing ("Saving…", "Saved" at the top). Checklist, link, labels and a screenshot are optional chips that open only when you want them. Nothing is created until you type something.
* Dependabot enabled for Gradle and GitHub Actions so vulnerable dependencies get a pull request.

## 0.3.2 (8 December 2026)
* Navigation: Gallery, Discoveries, Notes, Search, More. More holds Collections, Links, Reminders, Similar images, Updates and Settings. Screens fade and slide in (off with Reduce animations); Discoveries shows how many titles are waiting.
* Discoveries inbox: titles SnapMind is unsure about (or all of them, if you turn on "Ask before adding detected titles") wait as cards. Choose Anime, Movie, TV or Vocabulary with one tap, or press and hold a card and drag it onto a category. Your choice is remembered for next time. Nothing is ever marked watched automatically.
* Cleaner text: the status bar (clock, signal, battery, data speed), system buttons, an app's tab bar and repeated lines are removed from recognised text, so they no longer reach notes, search or the text panel.
* Select text: the action panel is anchored above the system bar and the keyboard, and now offers Copy, Note, Word, Discover, Share, Search and Edit.
* Screenshot details: size, dimensions and text status; recognised text is collapsed.
* CI: release signing fingerprint shown in the run summary with a warning when the debug key was used.
* Docs: security audit and Play Protect notes.

## 0.3.1 (8 December 2026)
* Smart Notes fill themselves again: any screenshot with a clear subject gets a short note (a title plus a few key lines). Chats, payments, social posts, games, vocabulary and watch screenshots are still skipped. Notes made automatically are a gist, not all the recognised text.
* Existing screenshots get their missing notes once after updating; Settings has "Fill notes from my screenshots" to do it again.
* New "Select text" button in the screenshot viewer: the recognised lines are highlighted on the image. Tap the ones you want, then copy, share, edit and copy, make a note, or save as a vocabulary word.
* "Tidy up" no longer touches general notes.

## 0.3.0 (6 December 2026)
* Home page removed: the Gallery is the start screen, grouped by Today / Yesterday / month, with rounded animated tiles; Collections, Links, Reminders, Similar images, Updates and Settings are in its menu.
* Review queue and "waiting for approval" lists removed. SnapMind no longer asks you to approve anything.
* Smart Notes are created only for screenshots with one clear subject (shopping, programming, travel, education) at 60% confidence or more. Times, social posts, chats and loose text no longer become notes. Settings has "Tidy up old automatic notes".
* Anime, movie and TV screenshots are filed in a Watch album instead of the main gallery (reversible in Settings).
* Watch lists sort themselves: Watching, Planned, On hold, Completed, Dropped, A-Z inside each; other sort orders remain.
* Animation: list and grid items animate into place, selection and card resizing animate; all of it follows "Reduce animations".
* "Remove from SnapMind" action removed from the gallery selection bar.
* Notes cards redesigned (rounded, pinned cards raised).
* CI: the emulator job now waits for the build/unit-test/lint job; documentation-only changes skip CI.
* Version numbering corrected: the build previously published as v0.2.0 reported 2.0.0 internally.

## 0.2.0 (6 December 2026, was labelled 2.0.0 inside the app)
* Smart Notes card grid with pin, labels, colours, archive, trash with undo, duplicate, multi-select, sort;
  manual notes (quick, checklist, vocabulary, study, link, idea, custom) that need no screenshot.
* Watch page: Anime, Movies, TV Shows, Vocabulary; statuses Planned, Watching, Completed, On hold, Dropped;
  year, genre, source link, merge, re-type. Never auto-completed.
* Vocabulary detection (only word-and-meaning pairs), manual words, flashcards.
* Confidence scoring, review queue, remembered corrections, data-source labels (You / OCR).
* Links manager, gallery date/folder/text filters, accent colour, compact layout, reduced animation.
* In-app updates from GitHub Releases with SHA-256 verification (docs/UPDATES.md). INTERNET is now declared for that only.
* Database v2 with an in-place migration (tested); backup format v2 (still reads v1).
* Release APKs renamed `SnapMind-<version>-<abi>.apk`, release builds only; CI signs with the project key when secrets exist.
* Tests: 56 core unit tests, emulator tests including the 1 -> 2 migration.

## Unreleased
* Expanded README, release notes, issue and pull request templates, NOTICE.

## 0.1.0 (5 December 2026, test build, published as a pre-release)
* Core intelligence library with 56 passing unit tests.
* First Android app: detection, OCR, notes, watchlists, gallery, search, links, collections,
  editor, bubble, reminders, backup.
* CI with unit tests, lint, APKs, emulator tests and a release smoke test.
* Fixed before release: every image decode failed, so no text could be read.
* Fixed: a lint error, and a build race that corrupted the Room schema.
