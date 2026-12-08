# Play Protect and APK distribution

I cannot see your phone's Play Protect screen, and I cannot read your repository secrets from here, so this is
an analysis of the likely causes, not a diagnosis. SnapMind does not and will not try to bypass Play Protect.

## What "scans again and again" usually is
1. **Normal first-time scanning of an app from outside the Play Store.** Play Protect scans an unknown APK when you
   install it and may offer "scan app" again. Each *new version* is a new file and is scanned again. This is expected.
2. **Install-source warning.** Apps installed from a browser or file manager show "unknown source" prompts.
3. **Reputation.** A brand-new package with few installs is "uncommon" to Google, which can trigger an
   "app not commonly downloaded" screen. This fades only with time and with distribution through Google Play.
4. **Signature inconsistency.** If one build is signed with a throwaway debug key and the next with another key,
   Android refuses to update ("package conflicts") and the app looks untrustworthy. This is the one thing in our
   control, and it is a real risk here: the release workflow falls back to the debug key if the secrets are absent.
5. **Sensitive permissions.** `SYSTEM_ALERT_WINDOW` and `REQUEST_INSTALL_PACKAGES` are watched more closely.
6. **A genuine "harmful app" classification** looks different (a red warning naming the app). Nothing in the code
   does anything that should trigger it.

## What to do
* Add the four secrets (`SNAPMIND_KEYSTORE_B64`, `SNAPMIND_KEYSTORE_PASSWORD`, `SNAPMIND_KEY_ALIAS`, `SNAPMIND_KEY_PASSWORD`)
  once and never change the key. Back the keystore up offline. Never commit it.
* After each build, open the workflow run's **summary**: since 0.3.2 it shows the release certificate SHA-256. It must be
  identical for every release. If it says "debug key", the secrets are missing.
* Verify a download: `sha256sum -c SHA256SUMS.txt --ignore-missing`, and `apksigner verify --print-certs file.apk`.
* If Google shows a real "harmful app" warning: use "More details", and if it persists, submit the APK to Google's
  false-positive form (https://support.google.com/googleplay/android-developer/contact/protectappeals) or, with a
  Play developer account, use Play Console. Do not tell users to turn Play Protect off.
* Longer term: publish through a Google Play **internal or closed testing** track. That gives Play-signed delivery and
  removes the unknown-source and reputation prompts. It needs a Play developer account (one-time fee) and a privacy policy.
* Signing does not guarantee scans will stop. It removes cause 4 and makes updates work.
