# Issue dispositions

Consolidates the 2026-12-05 device review (LU) and source audit (A, D); the original texts are in git history (`KNOWN_ISSUES.md` and `AUDIT.md` before 2026-12-14). Code evidence is the stabilization commits on this branch, latest "Implement the approved MVP design batch".

Evidence keys: **JVM** = `RegressionTest`/`FixturesTest` (32 tests). **EMU** = `DeviceTest` (9 tests) or a manual run on an Android 36.1 Google APIs arm64 emulator. Neither is device evidence.

## Fixed and verified (JVM or emulator)

| ID | Disposition | Evidence |
|---|---|---|
| A01 | Nothing from other apps is tracked, stored or published before setup is finished; a connected listener still reads title and text into memory and drops them. | EMU runtime test |
| A02 | Unreadable ongoing update keeps the session (presentation withdrawn after 30 s); native/secret source hides it without ending; a source that stops being ongoing ends as unknown. The 30 s delay and that ending are tested only as a decision table, not in `Runtime`. | JVM, EMU |
| A04 | Clearing history keeps active dismissals; they survive reconnect and a new `Runtime` over the same settings. A killed process was not tested. | EMU |
| A06 | Completion/cancel wording must close its clause, without negation or partial counts, from a source no longer ongoing; any mention of failure or a pause leaves the outcome unknown. EN/ES, limited to the tested phrasings. | JVM |
| A07 | Malformed and clock-time countdowns rejected. A paused timer has no remaining time and no notification. | JVM |
| A08 | A single invalid current keeps the last smoothed value for up to two sampling intervals, then shows unavailable; a missing plug value is not an unplug (untested, in `BatteryApi`); unknown status neither pauses nor resumes. | JVM |
| A10 | Open History expires rows at the boundary; no background wake. Room insert, conflict, expiry, clear. | JVM, EMU |
| A12 | Download/upload icons from the source's own wording; generic sync otherwise. History stores the direction since database version 2. | JVM, EMU chip |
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
| A11 | Failed settings reads retry, then stop processing, also after startup, instead of using defaults; a corrupt file returns to setup. | No test injects a read failure. |
| A14 | Failed snapshot means "unknown", not "all gone"; snoozed notifications are included in reconciliation and hidden without ending; unreadable extras are missing evidence. | `SourceListener` itself has no automated test; runtime tests inject sources. |
| D07, D09 | Lab cards with sliders, pause/resume, real monotonic clock, timer expiry, per-activity posted/promoted flags, 15-minute timeout. | Lock screen, timeout expiry, process-death cleanup, manual swipe. |
| LU-01 | Small icons are correct in the chip. The shade's round identity icon is always the launcher icon, now a plain circle; each Live Update also sets the activity icon as its large icon, in the system accent colour. | Pixel rendering of the large icon. Launcher art is decision 4. |
| LU-05, D03 | History has day headings; each card shows app, end time, outcome, duration and charging power. Download, upload, focus and break are stored (database version 2, migration tested). | Duplicate or zero-second Granola entries are not reproduced on a device. |
| LU-09 | Native ProgressStyle unchanged; in-app Material 3 indicators stay separate. | Pixel rendering. |
| LU-12 | Native sources are skipped, paused and unpromotable states are dashboard-only. | Per-app comparison on a real phone. |

## Known limits found by review

- Countdowns carry an Android timeout, so the update is removed on time even in deep sleep; the in-app session and history row are closed by the next wake, delete intent or time change.
- With no notification listener, a removal is only known from the delete intent. If the app resumes before it arrives, a just-dismissed update may be posted again once.
- Without notification access, charging is observed only while the app is open. An unplug and replug in between is not seen, so a dismissal can carry into the next plug-in.
- Opening the source app now delegates the background-start permission on tap; not exercised on a device.

## Unresolved

**LU-04, AirSync.** Not reproduced and no cause established. From source: charging is monitored only while the app is open or the listener is connected, and a dismissal delivered through the delete intent (by a person or, if Android allows it, another notification listener) suppresses the session until a new one. Synthetic tests show other activities and observation loss do not end charging. Needs the device steps in READINESS.md.

**A13.** Android decides promotion, chip, lock screen and badge. The emulator promoted all four update types; that says nothing about a Pixel.

**Blocked: Material 3 Expressive (D01, LU-10).** Checked 2026-12-14: stable `material3` 1.5.0 declares `minCompileSdk=37` and `minAndroidGradlePluginVersion=9.1.0`. The project stays on 1.4.0, where the Expressive theme is internal. No custom substitute.

## Owner decisions (approved 2026-12-14, implemented)

1. Stay on Material3 1.4.0 until after Alpha; see "Deferred upgrades" in PLAN.md.
2. History keeps individual cards, with day headings.
3. Activity colours stay dynamic; icons and text distinguish activities.
4. Launcher icon is a plain dynamic-color circle. The owner replaced the bell on 2026-12-14 because it distracted in the shade.
5. Settings are grouped into Activities, Charging, Apps and Permissions. Home shows a permission card only for what is missing. Net power is the charging card headline.
6. Opting out: excluding an app or turning off a provider removes its sessions and Live Updates with no history entry (tested).

## Icon audit

| Activity | Chip and small icon | Home, details, History, Lab |
|---|---|---|
| Charging | battery_charging_full | same |
| Download | download | same |
| Upload | upload | same |
| Other progress | sync | same |
| Timer, focus | timer | same |
| Break | coffee | same |

Settings switches show the kind icon (battery, sync, timer). A paused activity keeps its icon and says "Paused" in the app; it has no notification. Android tints the small icon and draws the launcher icon as the round identity icon in the shade; that one cannot vary by activity, so it is a plain circle. The activity icon is also set as the large icon (`values` and `values-night` system accent).
