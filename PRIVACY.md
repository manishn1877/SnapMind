# Privacy

* `INTERNET` is declared for two things, both your choice.
* **Updates:** checking GitHub Releases for a new SnapMind and downloading it. It happens only when you tap "Check for updates", or daily if you switch that on (off by default).
  Only a plain HTTPS request to GitHub is made; no screenshots, text, notes or identifiers are sent.
  Cleartext traffic is disabled. See docs/UPDATES.md.
* **AI reading (off by default):** if you enter your own API key and agree, the text recognised in your
  screenshots, including old ones, is sent to the service you chose (Google Gemini by default) over HTTPS.
  Images and file names are not sent. Screenshots recognised as chats, payments or documents are skipped,
  but that check is a guess and can miss some. The service's own data terms apply. The key is encrypted
  with the Android Keystore and is not part of backups. Turning it off stops sending.
* No accounts, analytics or crash reporting. SnapMind ships with no API key.
* Cloud backup and device transfer of app data are disabled.
* New-screenshot notices contain no screenshot text. Reminder titles are hidden on the lock screen.
* Sharing, opening a link or exporting hands data to the app or location you choose. Shared images
  are temporary copies; they keep whatever metadata the file contains.
* Settings: export your data, restore it, delete recognised text.
* "Delete recognised text" does not delete notes, watchlists or links that were made from it.
* Uninstalling removes the database and imported copies; images in your gallery remain.
