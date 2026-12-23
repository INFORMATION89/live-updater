# Continue

Updated 2026-12-14 by Claude Sonnet 5.5; state and final review by Claude Opus 5.5.

## State

- `impl/mvp` (draft PR #1) holds the final MVP batch up to `1a72b8c`. `fix/stabilization` adds unpushed commits with the Pixel acceptance fixes, the plain launcher circle and the 2026-12-21 audit fixes (see the audit section below); no further CI run is authorized.
- Pixel acceptance fixes (Claude Sonnet 5.5, findings by Claude Opus 5.5): a transfer named only in the notification sub-text is detected; each Live Update carries its activity icon as the large icon; one or two missing current samples no longer switch the chip from watts to percentage (likely cause from code reading, not proven on a device). Emulator shade screenshots: `build/deliverables/screenshots-shade/`.
- Dispositions, limits and open decisions: [KNOWN_ISSUES.md](KNOWN_ISSUES.md). Device checklist: [READINESS.md](READINESS.md) section 7.
- Debug APK for the owner's device pass: `build/deliverables/live-updater-debug-small-icon.apk` (not committed), SHA-256 `a0b37e4109d811a6000e2792c48c4f1b9abccbccd339affc6deb36306fc64cfc`, built by Claude Opus 5.5 from a clean export. It has the plain-circle launcher icon and the smaller large icon the owner asked for. Version 0.1.0, unchanged. Android's shade caches the launcher icon per package, so after an icon change the old one stays until System UI restarts.

## Verification (macOS arm64, Temurin/OpenJDK 17.0.21, Android SDK 36)

- `:app:testDebugUnitTest` 37 passed; `:app:lintDebug` 0 errors, 18 warnings (pinned versions, one plural, adaptive icon qualifier), 2 hints; `assembleDebug` and `assembleRelease` passed.
- `:app:connectedDebugAndroidTest` 9 passed on the `liveupdater-api36` emulator (`system-images;android-36.1;google_apis;arm64-v8a`). It needs a fresh install (`adb uninstall com.infooo.liveupdater` first). The older `android-36;default` image refuses Live Updates and fails these tests.
- Both APKs: no INTERNET or accessibility permission. Release has no Lab strings or classes.
- The permission and Lab-string inspection above predates the fixes; they add no permission or Lab code. Before them, Claude Opus 5.5 re-ran unit (32) and emulator (9) tests, lint and both builds from a clean archive of `d863cc2`. After the fixes and the icon change it re-ran unit (37) and emulator (9) tests, lint and both builds from a clean export. Any further CI run needs approval. The owner's device pass is in progress.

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

Independent read-only review of `19cc19c..6ad18b3` by a second Claude Sonnet 5.5 session (same model as the author, not an Opus review). Its parser, snooze, settings-failure, source-launch, Lab and documentation findings are addressed; deep-sleep timer lateness and the charging dismissal carry-over are recorded as known limits. A Claude Opus 5.5 review of `9d7a767..a95fef2` then required corrections for permission revocation, sampling after a missing plug value (no automated test), long history durations and stale documents; these are applied, and that reviewer re-ran the checks on `1ac6a06`: 28/28 unit and 5/5 emulator tests from a clean archive, [CI run 49341462328](https://github.com/INFORMATION89/live-updater/actions/runs/49341462328) passed, no blocking defects. Its report and design alternatives are in `build/deliverables/review/` (not committed); KNOWN_ISSUES has the resulting limits and decision 6. R01–R14: no new permission, module or app dependency; two test-only AndroidX libraries, the font and three icons are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md); DataStore gained two keys; Room schema unchanged.

## Next

1. Update the PR description (needs `gh auth login`).
2. Owner device pass, including the three fixes on the Pixel. No merge or release before it.

## Final MVP batch (2026-12-14)

The owner-approved design decisions are implemented in `137b2b4` and `d863cc2`, reviewed by Claude Opus 5.5 (code and rendered screenshots) and pushed once for the final CI run. Approved behaviour: excluding an app or turning off a provider writes no history entry. Screenshots are in `build/deliverables/screenshots-final/` (not committed); app labels appear as package names there because the sources were injected rather than posted by those apps.

## Audit pass (2026-12-21)

By SubQ Savant 1.4 Free. Branch `fix/stabilization`, committed on top of `df66f8b`; not pushed.

- Fixed: opting out discarded a session but kept its persisted identity, so re-enabling a provider or app could restore the old generation and its dismissed state (`Runtime.forget`). The detected-app cap could drop an excluded app, leaving no row through which to undo the exclusion (`mergeDetected`, JVM-tested). A battery update without a plug value rescheduled a sampling tick forever when no charging session was tracked.
- Removed the unused `promotionAvailable` and `actualPromoted`; moved the adaptive launcher icon to `mipmap-anydpi` (minSdk 36); used primitive Compose state for the Lab counters; the setup screen now shows a failed settings save.
- This build is newer than the owner's device-pass APK (`live-updater-debug-small-icon.apk`), so that pass does not cover it. Debug APK for this audit: `build/deliverables/live-updater-debug-audit-2026-12-21.apk`, SHA-256 `ade6c8e1bf75c2dcf071772c76b8bec158d56a4cb010a4228bd17e312bf3f0a6`.
- Verification (macOS arm64, Homebrew OpenJDK 17.0.21.1, Android SDK 36, build directory outside the Drive checkout): `:app:testDebugUnitTest` 38 passed (29 Regression, 9 Fixtures); `:app:lintDebug` 0 errors, 17 warnings (pinned versions, targetSdk 36, one plural, the packaged OFL text); `assembleDebug` and `assembleRelease` passed. Both APKs have no INTERNET permission; the release has no `lab_intro` resource.
- Not run: `connectedDebugAndroidTest` (needs an emulator/device and approval), full CI (needs approval) and the owner's Pixel pass.

## Do Not Disturb access (2026-12-23)

Owner-approved addition. The manifest now declares `ACCESS_NOTIFICATION_POLICY` and Settings lists an optional "Do Not Disturb access" row that opens Android's policy-access settings. It is not a Home attention card and not part of setup. The app does not read or change the DND policy and does not force a bypass; Android and the user still decide whether a Live Update interrupts. Debug APK: `build/deliverables/live-updater-debug-audit-2026-12-23.apk`, SHA-256 `0843f909b2a127421828bee14046aa9f7bd1edabb71f468cfc520d8bbd6f496c`, installed over the audit build on the Pixel 7. Local checks re-run: 38 unit tests, lint 0 errors/17 warnings, debug and release builds. Device verification of the DND row is pending.
