# Privacy

* The manifest removes `INTERNET`. The CI smoke test checks the installed APK does not request it
  (that check has not run yet).
* No accounts, analytics, crash reporting or API keys.
* Cloud backup and device transfer of app data are disabled.
* New-screenshot notices contain no screenshot text. Reminder titles are hidden on the lock screen.
* Sharing, opening a link or exporting hands data to the app or location you choose. Shared images
  are temporary copies; they keep whatever metadata the file contains.
* Settings: export your data, restore it, delete recognised text.
* "Delete recognised text" does not delete notes, watchlists or links that were made from it.
* Uninstalling removes the database and imported copies; images in your gallery remain.
