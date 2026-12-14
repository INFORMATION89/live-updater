# Continue

Updated 2026-12-14 by Claude Sonnet 5.5.

## State

- `impl/mvp` on GitHub (draft PR #1) is at `a95fef2`; [CI run 49339052956](https://github.com/INFORMATION89/live-updater/actions/runs/49339052956) passed there. Local branch `fix/stabilization` adds two batches of review fixes (`073a7a1` and the commit after it), **not pushed**: pushing starts another CI run, which needs approval.
- Dispositions, limits and open decisions: [KNOWN_ISSUES.md](KNOWN_ISSUES.md). Device checklist: [READINESS.md](READINESS.md) section 7.
- Debug APK, built from the tree of the latest commit: `build/deliverables/live-updater-debug-final.apk` (30,423,603 bytes, not committed), SHA-256 `cc6c41822d86d52a182763eb15d65ea7ea463a0df90d922f40d393fbba1d1c52`. Version 0.1.0, unchanged. Emulator screenshots in `build/deliverables/screenshots/` predate the review fixes.

## Verification (macOS arm64, Temurin/OpenJDK 17.0.21, Android SDK 36)

- `:app:testDebugUnitTest` 28 passed; `:app:lintDebug` 0 errors, 17 warnings (pinned versions, one plural, adaptive icon qualifier), 2 hints; `assembleDebug` and `assembleRelease` passed.
- `:app:connectedDebugAndroidTest` 5 passed on the `liveupdater-api36` emulator (`system-images;android-36.1;google_apis;arm64-v8a`). It needs a fresh install (`adb uninstall com.infooo.liveupdater` first). The older `android-36;default` image refuses Live Updates and fails these tests.
- Both APKs: no INTERNET or accessibility permission. Release has no Lab strings or classes.
- The one authorized CI run passed on `a95fef2`, not on the review fixes. No physical device test.

## Behavior changes to know

- Paused transfers and timers, like paused charging, have no notification; they stay in the app.
- Excluding an app or disabling a provider writes no history entry. Revoking notification access ends active transfers and timers as "outcome unknown", counting observed time only.
- An activity that vanished while the listener was disconnected is recorded as "outcome unknown" with observed time only.
- The charging card on Home shows watts and time; percentage and hardware values are in details.

## Building locally

The checkout is inside Google Drive, so keep build output outside it with a local init script:

```groovy
allprojects { layout.buildDirectory = new File(System.getProperty('user.home'), "Library/Caches/live-updater-build/${project.name}") }
```

```bash
JAVA_HOME=$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home ANDROID_HOME=$HOME/Library/Android/sdk ./gradlew -I /path/to/builddir.gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
```

## Review

Independent read-only review of `19cc19c..6ad18b3` by a second Claude Sonnet 5.5 session (same model as the author, not an Opus review). Its parser, snooze, settings-failure, source-launch, Lab and documentation findings are addressed; deep-sleep timer lateness and the charging dismissal carry-over are recorded as known limits. A Claude Opus 5.5 review of `9d7a767..a95fef2` then required corrections for permission revocation, sampling after a missing plug value (no automated test), long history durations and stale documents; these are applied and await that reviewer's check. R01–R14: no new permission, module or app dependency; two test-only AndroidX libraries, the font and three icons are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md); DataStore gained two keys; Room schema unchanged.

## Next

1. With owner approval, push `fix/stabilization` to `impl/mvp` (one CI run).
2. Update the PR description (needs `gh auth login`).
3. Owner device pass. No merge or release before it.
