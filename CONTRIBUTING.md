# Contributing

* Put logic that does not need Android in `core/`, with tests.
* `./gradlew :core:test :app:assembleDebug :app:lintDebug` before a pull request.
* Do not disable tests to get a build through.
* No paid services, required network calls, analytics or secrets in the repository.
* Do not copy code without checking its licence; GPL code cannot be added under Apache-2.0.
* Update FEATURES.md and TASKS.md honestly: a screen existing is not a working feature.

Contributions are accepted under Apache-2.0.
