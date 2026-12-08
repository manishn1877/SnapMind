# SnapMind security audit (0.3.2)

Scope: manifest, permissions, exported components, FileProvider, intents/URIs, database and backup, OCR and
import paths, updater, logging, dependencies, release build, GitHub Actions. Method: reading the source and
configuration. Not done: a dependency CVE scan (no network tooling here), penetration testing, a physical-device run.

## Summary
| Severity | Finding | Status |
|---|---|---|
| Critical | none found | n/a |
| High | none found | n/a |
| Medium | Release builds silently fall back to the debug key when the four SNAPMIND_* secrets are missing. Such APKs cannot update project-signed builds, and a debug-signed app looks untrustworthy to Android and Play Protect. | **Mitigated in 0.3.2**: CI now prints the release certificate fingerprint to the job summary and warns loudly when it is the debug key. Adding the secrets is still a manual step for the owner. |
| Medium | `SYSTEM_ALERT_WINDOW` (floating bubble) and `REQUEST_INSTALL_PACKAGES` (in-app updater) are sensitive permissions that raise scrutiny from Play Protect and reviewers. | Accepted, documented. Both are user-triggered and off by default. Dropping the bubble would remove one; say so if wanted. |
| Low | Backup restore trusts `name`/`size` fields only for matching existing files; size capped at 30 MB and version-checked, but individual field lengths are not capped. | Open (low impact: values are only compared and stored as text). |
| Low | `Log.w/Log.e` include exception objects. They carry screenshot ids and error types, never recognised text or file names. | Accepted; checked all four call sites. |
| Info | OCR text (now with status-bar text removed) is stored only in the app database; no analytics, no cloud. | OK |

## Verified good
* `allowBackup=false`; data-extraction rules exclude all domains from cloud backup and device transfer.
* Only `MainActivity` is exported (launcher and image SEND/SEND_MULTIPLE). Service, receiver and FileProvider are `exported=false`.
* Incoming URIs: scheme must be `content`, MIME must be `image/*`, size is capped at 40 MB while copying, at most 50 per share, the app's own FileProvider authority is rejected, file names are sanitised, and imports are written under `filesDir/imports` with a random UUID name (no path traversal).
* FileProvider paths are limited to `cache/shared`, `cache/updates`, `files/imports`.
* Network: `usesCleartextTraffic=false` and a network-security config denying cleartext. Updater accepts only HTTPS on GitHub hosts (including redirects), verifies SHA-256 against `SHA256SUMS.txt`, ignores debug APKs, installs only through the system installer.
* Storage: partial photo access supported (`READ_MEDIA_VISUAL_USER_SELECTED`), legacy permissions are capped by `maxSdkVersion`; no `MANAGE_EXTERNAL_STORAGE`.
* Release build: R8 minify and resource shrinking on; the smoke test runs the minified build on an emulator.
* Room: additive migration with a MigrationTest; schema exported to `app/schemas`.
* No hard-coded secrets; signing material comes from environment variables fed by GitHub secrets.

## Regression tests
Updater verification, version comparison, backup limits and migration have unit/instrumented tests from earlier
versions. 0.3.2 adds tests for status-bar text exclusion (unit and on-device).
