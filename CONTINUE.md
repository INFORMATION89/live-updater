# Continue

Updated 2026-12-14 by Claude Sonnet 5.5.

## State

- Branch `fix/stabilization` (local, not pushed): `impl/mvp` at `19cc19c` + `main` at `7de2942` + stabilization commit `3254300`. Draft PR #1 still points at `impl/mvp`.
- Dispositions, limits and open decisions: [KNOWN_ISSUES.md](KNOWN_ISSUES.md). Device checklist: [READINESS.md](READINESS.md) section 7.
- Debug APK, built from `3254300`: `build/deliverables/live-updater-debug-3254300.apk` (30,414,283 bytes, not committed), SHA-256 `90c388eb7719e75242232bad4aa375ac1fac41cbc797727043c7393cc7a53838`. Version 0.1.0, unchanged. Emulator screenshots in `build/deliverables/screenshots/`.

## Verification (macOS arm64, Temurin/OpenJDK 17.0.21, Android SDK 36)

- `:app:testDebugUnitTest` 27 passed; `:app:lintDebug` 0 errors, 17 warnings (pinned versions, one plural, adaptive icon qualifier), 2 hints; `assembleDebug` and `assembleRelease` passed.
- `:app:connectedDebugAndroidTest` 4 passed on the `liveupdater-api36` emulator (`system-images;android-36.1;google_apis;arm64-v8a`). It needs a fresh install (`adb uninstall com.infooo.liveupdater` first). The older `android-36;default` image refuses Live Updates and fails these tests.
- Both APKs: no INTERNET or accessibility permission. Release has no Lab strings or classes.
- **No CI run** and no physical device test.

## Behavior changes to know

- Paused transfers and timers, like paused charging, have no notification; they stay in the app.
- Excluding an app, disabling a provider or revoking access writes no history entry.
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

Author self-review only; no independent reviewer has looked at this diff. R01–R14: no new permission, module or app dependency; two test-only AndroidX libraries, the font and three icons are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md); DataStore gained two keys; Room schema unchanged.

## Next

1. Independent review of `19cc19c..fix/stabilization`.
2. With owner approval, fast-forward `impl/mvp` and push (this triggers one CI run), then update the PR description.
3. Owner device pass. No merge or release before it.
