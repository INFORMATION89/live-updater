# Issue dispositions

Consolidates the 2026-12-05 device review (LU) and source audit (A, D); the original texts are in git history (`KNOWN_ISSUES.md` and `AUDIT.md` before 2026-12-14). Code evidence is commit `3254300`.

Evidence keys: **JVM** = `RegressionTest`/`FixturesTest` (27 tests). **EMU** = `DeviceTest` (4 tests) or a manual run on an Android 36.1 Google APIs arm64 emulator. Neither is device evidence.

## Fixed and verified (JVM or emulator)

| ID | Disposition | Evidence |
|---|---|---|
| A01 | Nothing from other apps is processed before setup is finished. | EMU runtime test |
| A02 | Unreadable ongoing update keeps the session (presentation withdrawn after 30 s); native/secret source hides it without ending; a source that stops being ongoing ends as unknown. | JVM, EMU |
| A04 | Clearing history keeps active dismissals; they survive reconnect and process restart. | EMU |
| A06 | Completion/cancel wording must close its clause, without negation or partial counts, from a source no longer ongoing. EN/ES. | JVM |
| A07 | Malformed and clock-time countdowns rejected. A paused timer has no remaining time and no notification. | JVM |
| A08 | Invalid current shows unavailable at once; a missing plug value is not an unplug; unknown status neither pauses nor resumes. | JVM |
| A10 | Open History expires rows at the boundary; no background wake. Room insert, conflict, expiry, clear. | JVM, EMU |
| A12 | Download/upload icons from the source's own wording; generic sync otherwise. History keeps one "transfer" kind. | JVM, EMU chip |
| LU-11 | Charging card omits percentage unless chosen in Settings. | EMU |
| LU-13 | No ordinary notification is posted. Paused charging is withdrawn and the same session resumes; full removes it. | EMU (test and `dumpsys`) |
| LU-03 | Google Sans Flex (OFL) applied to the whole Material type scale and the in-app chronometer. Notification fonts belong to Android. | EMU screenshots |
| LU-08, D08 | Lab state lives outside the screen; survives Home and return; explicit stop/reset. | EMU |
| — | Found during this pass: a second system action bar sat above the app bar. Removed. | EMU screenshots |

## Fixed, awaiting device verification (or not exercised)

| ID | Disposition | Not yet shown |
|---|---|---|
| A03 | Observation loss keeps the charging session and aggregates; unobserved time is excluded from duration. | Real listener loss. An unplug and replug entirely inside a gap merges into one session. |
| A05 | Identities from before a reboot are discarded. | Reboot. Remove/repost while the process is dead cannot be observed. |
| A09 | Missing updates are reposted on app/listener lifecycle events only, never on a timer. | OS demotion and channel changes. |
| A11 | Failed settings reads retry, then stop processing instead of using defaults; a corrupt file returns to setup. | No test injects a read failure. |
| A14 | Failed snapshot means "unknown", not "all gone"; snooze hides without ending; unreadable extras are missing evidence. | `SourceListener` itself has no automated test; runtime tests inject sources. |
| D07, D09 | Lab cards with sliders, pause/resume, real monotonic clock, timer expiry, per-activity posted/promoted flags, 15-minute timeout. | Lock screen, timeout expiry, process-death cleanup, manual swipe. |
| LU-01 | Small icons are correct in the emulator chip. The shade shows the app's launcher bell, which is Android's app identity. | Pixel rendering. Launcher art is decision 4. |
| LU-05, D03 | History uses the same cards and activity icons as Home. | Duplicate or zero-second Granola entries are not reproduced; no duration filter was added. Grouping is decision 2. |
| LU-09 | Native ProgressStyle unchanged; in-app Material 3 indicators stay separate. | Pixel rendering. |
| LU-12 | Native sources are skipped, paused and unpromotable states are dashboard-only. | Per-app comparison on a real phone. |

## Unresolved

**LU-04, AirSync.** Not reproduced and no cause established. From source: charging is monitored only while the app is open or the listener is connected, and a dismissal delivered through the delete intent (by a person or, if Android allows it, another notification listener) suppresses the session until a new one. Synthetic tests show other activities and observation loss do not end charging. Needs the device steps in READINESS.md.

**A13.** Android decides promotion, chip, lock screen and badge. The emulator promoted all four update types; that says nothing about a Pixel.

**Blocked: Material 3 Expressive (D01, LU-10).** Checked 2026-12-14: stable `material3` 1.5.0 declares `minCompileSdk=37` and `minAndroidGradlePluginVersion=9.1.0`. The project stays on 1.4.0, where the Expressive theme is internal. No custom substitute.

## Owner decisions (nothing below is implemented)

1. **Expressive** — (a) stay on 1.4.0 until after Alpha (recommended); (b) a separate upgrade task: compileSdk 37, AGP 9.x, Gradle and Kotlin to match, Compose 1.12.
2. **History layout** (D03) — (a) keep individual cards, add day headings (recommended); (b) one grouped list per day; (c) keep as is.
3. **Activity colors** (LU-02, D02) — (a) dynamic color only, icons and text distinguish (current); (b) fixed accents harmonized with dynamic color: charging green, transfer blue, timer amber.
4. **Launcher icon** — (a) keep the temporary bell until branding; (b) switch to another official symbol, for example `sync`.
5. **Settings and permissions** (D04, D05) — (a) group into sections and show permissions on Home only when something is missing (recommended); (b) keep as is.
