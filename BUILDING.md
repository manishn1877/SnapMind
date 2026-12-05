# Building

Needs JDK 17 or newer and the Android SDK (platform 35). All tools are free.

```sh
./gradlew :core:test                         # unit tests
./gradlew :app:assembleDebug                 # app/build/outputs/apk/debug/
./gradlew :app:assembleRelease               # app/build/outputs/apk/release/
./gradlew :app:lintDebug
./gradlew :app:connectedDebugAndroidTest     # needs a device or emulator
./scripts/smoke.sh                           # release APK on an x86_64 emulator
core/test-local.sh                           # core tests with only a Gradle 8.14 install, no network
```

The first successful build writes the Room schema to `app/schemas/`. Commit it.

## GitHub Actions
`.github/workflows/build.yml` runs unit tests, builds debug and release APKs (per ABI plus
universal), runs lint, writes SHA-256 checksums, then runs instrumented tests and a smoke test on an
Android 14 emulator. APKs are the `snapmind-apks` artifact. Pushing a `v*` tag publishes a release.
Private repositories use your monthly Actions minutes.

The workflow has not run yet.

## Signing
Set `SNAPMIND_KEYSTORE`, `SNAPMIND_KEYSTORE_PASSWORD`, `SNAPMIND_KEY_ALIAS` and
`SNAPMIND_KEY_PASSWORD` in the environment. Without them the release APK is signed with the local
debug key: fine for trying, not for distribution, and an update signed with a different key will not
install over it. CI does not pass signing secrets yet.
