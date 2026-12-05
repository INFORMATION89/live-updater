# Continue

## Implementation and local verification

- Branch `impl/mvp`. Implementation commit `796b0bc282b838d78487d8c5431c10f109b26bb2`. Base commit `2ef8ded0f400ccd53098041fc4b822928762d578`.
- Debug APK `app/build/outputs/apk/debug/app-debug.apk` (28,634,171 bytes). SHA-256 `14b83dadf86c7643472911ce7722a02c6b69f4302924e17cf34c1f58206b3c93`. Package `com.infooo.liveupdater`, version `0.1.0`, min/target/compile API 36. Android Build Tools 35.0.0 `apksigner verify --verbose` passed with one v2 signer.
- Windows 11, Eclipse Temurin 17.0.21.1+2, Gradle 8.13, AGP 8.13.2, Android SDK 36 revision 2. The Gradle distribution checksum was checked before extraction and is pinned in the wrapper. The first `:app:assembleDebug :app:dependencies --configuration debugRuntimeClasspath` succeeded with Compose, DataStore, and Room/KSP. Installed SDK stubs and that compile proved the notification, listener, and battery signatures. Emulator and device behavior remain pending.
- The final local command `.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease --console=plain` passed. Nine JVM tests passed, including all 26 checked-in synthetic fixtures and focused regressions for timer expiry and reset, charging smoothing and lifecycle, conservative outcomes, identity/suppression, and the seven-day wall-clock boundary. No test was skipped. Lint reported zero errors and 16 warnings for pinned versions, target API, and the adaptive launcher qualifier. The unqualified icon experiment failed Android resource linking, so the SDK-qualified asset was kept. The unsigned release variant was built locally to check isolation.
- Checked both APKs with `aapt dump permissions` and inspected the resources and DEX. Both omit INTERNET and accessibility components. The Developer Lab implementation and strings are present in debug and absent from the release variant. The listener is protected by `BIND_NOTIFICATION_LISTENER_SERVICE`. No production source dismissal action exists. The exported Room schema contains only the approved history fields plus the generation ID and retention timestamp.
- [Draft PR #1](https://github.com/INFORMATION89/live-updater/pull/1) triggered [CI run 47481161704](https://github.com/INFORMATION89/live-updater/actions/runs/47481161704). SDK setup failed with `sdkmanager: command not found` (exit 127). Gradle and APK checks did not start on the runner. The owner approved a second run after the workflow was corrected to verify the preinstalled API 36 platform and Build Tools 35.0.0 on Ubuntu 24.04. The second run and its result are tracked in the PR Checks tab. No merge, tag, or release.

## Engineering review

| Rules | Evidence and limits |
| --- | --- |
| R01–R03 | Android notifications, chronometer, listener, battery APIs, and Compose Material components. EN/ES resource strings, shared spacing, dynamic light/dark colors, and attributed official Rounded symbols. TalkBack, font scale, icon legibility, and rapid transitions are pending on device. |
| R04–R06 | Single app module, manual DI, pinned catalog, Room, DataStore, and the existing provider contract. Test-only Gson reads the fixture file. Dependency and icon provenance are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). No secondary integrations. |
| R07–R08 | Local checks preceded the single PR workflow. The fixture tests map to [IMPLEMENTATION.md](IMPLEMENTATION.md) acceptance and [READINESS.md](READINESS.md) holds the device checklist. |
| R09–R10 | API 36 uses the documented `android.requestPromotedOngoing` extras key and `Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS`. Both public promotion checks and the actual promoted flag are distinct. Invalid readings are unavailable, ordinary notifications are the supported fallback, and source removal without explicit success remains unknown. Lint failures for configuration reads were fixed at their call sites. |
| R11–R12 | Main-thread event serialization, one reducer, bounded history queue, per-session coalescing, and canceled receiver/sampling/deadline jobs. Retention uses wall time and durations use monotonic time for the observed segment. Runtime permission, reconnect, restart, performance, and storage behavior still need device checks. |
| R13–R14 | Reviewed the implementation diff and passed `git diff --check`. Signed debug artifact and local checks are listed above. No physical-device result, OEM compatibility, or promotion is claimed. |

Material3 1.4.0 makes the Expressive theme internal. The stable 1.5.0 trial failed `:app:checkDebugAarMetadata` because its resolved Compose 1.12.0 dependencies require compile SDK 37 and AGP 9.1+. The UI uses the pinned public Material 3 components and dynamic theme under the readiness fallback. The pinned Android toolchain is unchanged.

## Device acceptance pending

The configured Android emulator stopped before boot with `x86_64 emulation currently requires hardware acceleration` and reported that the Android Emulator hypervisor driver was missing. ADB installed the signed debug APK on the connected phone and Android accepted the command to open the app. The owner reported that the app is working. Individual checklist results and measurements remain pending. The host tests exercised synthetic fixtures against the core logic. The Developer Lab compiled and its Android behavior remains unverified.

1. Install the debug APK on Android 16+. Verify permission grant, denial, revocation, channel disable, Live Update settings, ordinary fallback, shade, lock-screen privacy, and actual status-bar chip.
2. Exercise Developer Lab controls and verify concurrent activities and cleanup. Test real transfers and timers, native Live Update skip, source tap, exclusion, dismissal, timer pause/reset/resume, and listener reconnect and restart. Pomo Cat metadata in the fixture is hypothetical and actual compatibility is pending.
3. Verify USB and wireless charging if available, including screen on/off, unplug, full and charge limit, unavailable/negative current and ETA, process restart, reboot and force-stop. Charging is monitored while the app is open or its consented listener is connected. Reopen after force-stop to resume. Lost observation time and unsampled battery data are unavailable.
4. Verify history clear and Room retention on device, English and Spanish, large text, TalkBack, and light and dark themes. Measure startup, memory, publication latency, and 30-minute idle and charge budgets per [READINESS.md](READINESS.md).

The debug APK is installed and ready for owner testing. Use the physical checklist before any Alpha publication.
