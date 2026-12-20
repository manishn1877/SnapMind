# How SnapMind updates work

SnapMind updates itself from this repository's **GitHub Releases**. There is no server of ours in between.

## What the app does
1. **Check** (Settings > App updates > Check for updates, or an optional daily check): one HTTPS request to
   `api.github.com/repos/manishn1877/SnapMind/releases`. Nothing about you, your screenshots or your notes is sent.
2. **Compare**: the newest non-draft release whose tag parses as a version (`v2.1.0`) and is **newer** than the
   installed version. Pre-releases are ignored unless you switch them on. An unparsable tag never offers an update.
3. **Show** the release notes ("What's new") and the file size.
4. **Download** the APK for this phone (its first supported ABI, otherwise the universal build). Debug builds are
   never chosen. Only `https` addresses on GitHub hosts are accepted, including redirects. A half-finished download
   is resumed.
5. **Verify**: the file's SHA-256 must equal the entry for that file in the release's `SHA256SUMS.txt`. A release
   without that file is not downloaded. A mismatch deletes the file and shows an error.
6. **Install** through Android's own installer. You confirm. Android asks once to allow SnapMind to open the
   installer ("install unknown apps"). SnapMind never installs silently and does not bypass Play Protect.

Optional daily check: **off by default**. Enable it in More > Updates. Available updates appear in the gallery and can also send an Android notification. Android notification permission and the App updates channel must be enabled for system notifications. Checks never download or install automatically.
All of this needs the `INTERNET` permission, which is why SnapMind now declares it. That is the only use.

## Same app, same key
An update installs over the old app and keeps your data **only if** it has the same application ID
(`app.snapmind`) and is signed with the same key. The release workflow signs with a project key kept in four
GitHub Actions secrets: `SNAPMIND_KEYSTORE_B64`, `SNAPMIND_KEYSTORE_PASSWORD`, `SNAPMIND_KEY_ALIAS`,
`SNAPMIND_KEY_PASSWORD`. Without them the workflow warns and uses a throwaway debug key, and those builds cannot
update each other. **Back up the key file. If it is lost, nobody can update and everyone must reinstall.**

Builds before 0.2.0 (the 0.1.0 test build) were signed with a throwaway key. Moving from them to a build signed
with the project key needs one uninstall. Export a backup first (Settings > Export my data).

## Publishing a release
1. Bump `versionCode` (must increase) and `versionName` in `app/build.gradle.kts`.
2. Add `docs/releases/vX.Y.Z.md` (the "What's new" text).
3. Set `.github/release-version` to the new version and merge to main. The Build workflow requires the signing secrets and successful device tests, then creates the matching tag and publishes the release with
   `SnapMind-X.Y.Z-<abi>.apk` for `arm64-v8a`, `armeabi-v7a`, `x86_64` and `universal`, plus `SHA256SUMS.txt`.
4. Mark it **pre-release** for tests, and leave it unmarked for a stable release.

## Obtainium
Add `https://github.com/manishn1877/SnapMind` in Obtainium. Releases are tagged `vX.Y.Z`, APK names carry the
architecture, and every release has `SHA256SUMS.txt`. To pick the right file, set the APK filter to
`SnapMind-.*-arm64-v8a\.apk` (or `universal`). Obtainium uses the same signature rule as above.

## Checking by hand
```
sha256sum -c SHA256SUMS.txt --ignore-missing
```

## Limits (honest)
* The updater is covered by unit tests for version comparison, APK choice and checksum parsing/verification. The
  download, resume and install steps have not been run against a real published release on a real phone.
* Android may delay or block background checks (battery saver, force-stop).
* GitHub rate-limits anonymous requests; the app shows a message and you can retry later.
