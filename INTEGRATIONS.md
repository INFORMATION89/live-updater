# Compatibility and Live Status research

Updated 2026-12-04. Secondary, non-blocking objective; the frozen charging/progress/timers MVP remains unchanged. No candidate below is device-verified by Live Updater.

## Product rules
- Live Activities: bounded charging, download/upload, timer, trip or delivery sessions. Live Status: opt-in device/accessory information inspired by iOS Dynamic Island.
- Show only incremental information; never duplicate existing status-bar indicators or native Live Updates. Skip already promoted source notifications, preserve originals by default, and allow per-app/provider controls. Android does not expose a universal reliable inventory of all OEM status-bar content; use detectable signals, conservative defaults and user controls.
- Native notification engine only. User prefers experimenting beyond Google's recommended usage scenarios, but mandatory OS eligibility, user controls and OEM restrictions still apply. Do not force promotion, use overlays or bypass restrictions. Short chip labels; expanded notification may show additional readings. Optional status features off by default; if not promotable, use explicitly enabled normal notification or dashboard only rather than notification clutter.
- Prefer standard APIs, local/event-driven processing, no new server/network dependencies. Shizuku deferred until after MVP. Never fabricate data.

## Priority candidates
| Candidate | Useful information | Status |
|---|---|---|
| [Pomo Cat](https://play.google.com/store/apps/details?gl=us&hl=en&id=com.enfpdev.pomocat) | Focus/break remaining time | Owner confirmed package; untested |
| Connected headphones/earbuds | Battery percentage, independent L/R/case where exposed | Research; untested |
| Transit GO | Route/arrival or remaining time, next instruction | Existing Smartspacer evidence; untested here |
| Uber | Trip phase, ETA or real progress if exposed | Existing Smartspacer evidence; untested here |
| Uber Eats | Order phase/ETA/progress if exposed | Existing Smartspacer evidence; untested here |
| Chrome, Firefox, Obtainium, F-Droid, LocalSend, cloud storage apps | Bounded download/upload/install/transfer progress | Generic candidates; untested |
| Controllers, keyboards, mice, wearables | Accessory battery | Later research |
| Hotspot, casting, network transfers | Client count, destination, aggregate speed when available and new | Later research; public API availability uncertain |

Exclude dedicated Android native screen recording and Google Clock adapters: owner reports native Live Updates already cover these. Apply native-skip rule to any app/device version that adds equivalent functionality.

## Pomo Cat
Exact package: `com.enfpdev.pomocat`. Identify only this package, not similarly named apps. Inspect a real running focus and break notification, pause/resume/reset/finish, app background and notification removal. Check structured countdown metadata, notification timestamp/chronometer, ongoing flags and EN/ES text only as fallback. Prefer generic timer support; add dedicated adapter only if warranted. Tap opens original app. Never infer session length, phase, completion or break schedule without evidence. No need to reverse engineer private app data. Listing supplied by owner; behavior not yet verified.

## Headphone battery (first Live Status experiment)
Research connected-device APIs, BLE GATT Battery Service (0x180F, Battery Level 0x2A19) where supported, and accessory-provided metadata through permitted public interfaces. BLUETOOTH_CONNECT/Nearby devices consent as needed, no permission until feature used. Standard GATT does not guarantee classic Bluetooth/headset battery or separate bud/case readings. Never use hidden APIs in core; document device-specific or privileged paths separately for later Shizuku investigation. No intrusive scans, avoid unnecessary active connections, stale readings or battery drain. Stop on disconnect/revocation. Candidate modes: while connected, briefly after connect, while playing audio, or below a user-defined threshold (not yet selected). Test normal/unknown/low battery, reconnect, multiple devices, left/right/case capability, existing OEM indicators, screen off, and permission removal. Single reported percentage if that's all the accessory provides; otherwise omit unsupported details. No accessory identity history by default.

## Smartspacer findings
Source: [infooo-Smartspacer-Plugins main](https://github.com/INFORMATION89/infooo-Smartspacer-Plugins/tree/main), inspected 2026-12-04.
- [TransitNotificationContract](https://github.com/INFORMATION89/infooo-Smartspacer-Plugins/blob/main/plugins/transitgo/app/src/main/java/dev/marco/smartspacer/transitgo/TransitNotificationContract.kt) identifies Transit package `com.thetransitapp.droid`, channel `go_mode`, and private RemoteViews fields for route and arrival/remaining time. [TransitGoLogic](https://github.com/INFORMATION89/infooo-Smartspacer-Plugins/blob/main/plugins/transitgo/app/src/main/java/dev/marco/smartspacer/transitgo/TransitGoLogic.kt) handles trip lifecycle/filtering. Private resource names can change; prefer public metadata; device-verify any fallback.
- [UberFoodNotificationClassifier](https://github.com/INFORMATION89/infooo-Smartspacer-Plugins/blob/main/plugins/ubereats/app/src/main/java/dev/marco/smartspacer/ubereats/UberFoodNotificationClassifier.kt) separates food and ride candidates and scores structured notification evidence. Re-evaluate whether the notification already has native promotion before publishing a duplicate.
- [Uber NotificationRepository](https://github.com/INFORMATION89/infooo-Smartspacer-Plugins/blob/main/uber/src/main/java/com/kieronquinn/app/smartspacer/plugin/uber/repositories/NotificationRepository.kt) shows notification-to-target processing; Smartspacer SDK rendering and dismissal are not portable to this engine. Do not invent real trip percentage when unavailable.
- Repository root is GPL-3.0; Live Updater Apache-2.0. Reuse behavioral findings and independently implement from observed data; do not copy code without verifying rights and license compatibility. No Smartspacer runtime dependency.

## Compatibility record
Track package/version, Android/OEM, source metadata type, native promotion observed, scenario, sanitized fixture, outcome and limitation. Classify Generic (no adapter), Adapter (specific parser), Restricted (unsupported without cooperation/privilege), Native (skip), or Untested. Never include raw notification contents, exact routes, addresses or other sensitive data in repo fixtures.

## References
- [Android Live Update creation and eligibility](https://developer.android.com/develop/ui/views/notifications/live-update)
- [Notification.Builder API](https://developer.android.com/reference/android/app/Notification.Builder)
- [BluetoothDevice public API](https://developer.android.com/reference/android/bluetooth/BluetoothDevice)
- [Bluetooth GATT overview](https://developer.android.com/develop/connectivity/bluetooth/ble/ble-overview)

## Scope
Tonight: prioritize MVP/debug APK; Pomo Cat compatibility research only if inexpensive and real evidence available. No experimental Bluetooth implementation, additional CI, or adapter-specific release gate. Post-MVP: evaluate headphone battery, then Transit/Uber/Uber Eats based on observed data and user approval. Future release numbering and display mode defaults remain undecided.

## Research findings — 2026-12-04
Public documentation only; not device tested.

### Pomo Cat
[Official FAQ](https://pomocat.enfpdev.com/faq/) addresses background timers and focus/break transitions; [Play listing](https://play.google.com/store/apps/details?id=com.enfpdev.pomocat) mentions notification/timer stability improvements. Neither confirms exact payload. Inspect Notification.when, EXTRA_SHOW_CHRONOMETER, EXTRA_CHRONOMETER_COUNT_DOWN, channel, category, ongoing flag and visible text. [Android notification reference](https://developer.android.com/reference/android/app/Notification). Prefer native countdown with credible deadline; no per-second app polling. Test focus, break, pause, resume, reset and completion. Screenshot establishes visible content, not metadata; use locally inspected adb shell dumpsys notification or a developer-only sanitized allowlisted diagnostic for this package. Never upload full dumps or read private app storage.

### Bluetooth
- [AOSP BluetoothDevice](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/5b0a0284d21c4cfa9e2a99afeca348c601a95f6c/framework/java/android/bluetooth/BluetoothDevice.java) marks getBatteryLevel and ACTION_BATTERY_LEVEL_CHANGED as hidden/SystemApi. Do not call hidden methods in standard provider. Literal broadcast reception might work on some builds, but undocumented; defer as compatibility experiment, no reflection or hidden API exemptions.
- [Public BluetoothHeadset API](https://developer.android.com/reference/android/bluetooth/BluetoothHeadset) exposes vendor-specific headset events; test actual battery-bearing events, not universal or necessarily available immediately. [BluetoothGatt](https://developer.android.com/reference/android/bluetooth/BluetoothGatt) supports characteristic reads for supported standard BLE battery services. Avoid unnecessary links and polling.
- [tinybattery](https://github.com/r2ality/tinybattery) documents profile discovery and best-effort broadcast caching; [ylih](https://f-droid.org/packages/it.eldavo.ylih/) connection-driven tracking; [CAPod](https://github.com/d4rken-org/capod) AirPods/Beats component readings; [earshot](https://github.com/HellzYeahh/earshot) multi-brand support. Research references only, not dependencies or verified coverage. Review licenses before code reuse. Shizuku permissions and compatibility require separate verification.
- First experiment: connected audio accessory, single valid battery percentage, opt-in, dismiss on disconnect/revocation, omit stale or invalid values. Add separate bud/case readings only when verified. No assumed averages. Test normal headset before manufacturer-specific integrations.

### Native promotion
[Official guide](https://developer.android.com/develop/ui/views/notifications/live-update) permits Standard and BigTextStyle in addition to ProgressStyle; no fake progress for status chips. Request POST_PROMOTED_NOTIFICATIONS, ongoing flag, promotion request, title, eligible channel; no custom layout, group summary or colorized flag. Distinguish hasPromotableCharacteristics, canPostPromotedNotifications and actual FLAG_PROMOTED_ONGOING. Chip width 96dp per guide; use compact values. OS controls visibility/concurrency. Optional connected-device session is an experiment outside recommended usage; dashboard or explicitly enabled regular notification fallback. No bypass.

Order: Pomo Cat metadata; headphone battery proof of concept after MVP; Transit/Uber/Uber Eats fixtures and native-skip checks. No application code, CI or physical tests in this research pass.

## Owner device observations — 2026-12-04
Two owner-provided screenshots of expanded notifications show Pomo Cat (com.enfpdev.pomocat) with a header countdown, title "Remaining Break Time" (04:44) or "Remaining Focus Time" (24:57), and body "pomodoro". This is strong visual evidence consistent with a native notification countdown chronometer, but not proof of structured extras, ongoing flags or promotion eligibility. The timer value is in the header, not the body; prefer checking Notification.when and chronometer extras, not parsing the body for a time. Recognize focus/break titles case-insensitively, independent of trailing emoji. Test pause/resume/reset and transition before claiming compatibility. Do not assume session duration from these snapshots. Add synthetic fixtures for both phases once metadata is inspected; keep original notifications. Status: visible behavior observed; Live Updater compatibility untested.

Both screenshots also show a connected AirPods Pro accessory with 90% battery in Android Quick Settings. This establishes that the owner's device has a system-level aggregate accessory battery reading, but not that a third-party app can retrieve it via public APIs or that separate L/R/case values are available. Prioritize this device as a real test target for the optional headphone provider. Showing the battery in the normal status bar would add information absent there, even though Quick Settings already displays it. No raw screenshots or unrelated device details stored in repository. No change to frozen MVP.

## Developer Status — approved follow-up (2026-12-05)
Owner approved momentary mode, five seconds. The feature is opt-in and off by default; when enabled it shows a brief native chip only on a reliably observed state transition. No persistent status for continuously enabled debugging in this approved mode. Examples: USB ADB connected/disconnected, wireless ADB connected/disconnected, debugging enabled/disabled (only when that is all the source proves), Shizuku service available/unavailable. Use compact localized labels and official Material Symbols Rounded assets (candidate usb, wifi, terminal, shield; verify catalog). Visual details remain subject to owner design approval.

### Evidence and lifecycle
- Research trusted Android system debugging notifications via the existing consented NotificationListenerService, and supported Shizuku service lifecycle APIs separately if authorized later. Verify package/channel/type and exact semantics on target devices; a USB cable, enabled debugging setting, wireless debugging ready notification or paired host does not establish an active ADB session. Do not infer a connection from those alone. Unknown or ambiguous evidence yields no connection chip. A lost listener/permission or removed notification without corroboration does not prove a disconnect. No hidden API, extra privileged permission, active ADB command execution, pairing or network connection initiated by this feature.
- Preserve original Android debugging/security notifications and their actions; never dismiss, suppress, replace or change them. Skip equivalent native Live Updates and existing status-bar information where detectable. This is informational, not a security indicator or connection control.
- Use the existing native publisher with separate stable presentation identity per developer source/transport and bounded expiry. Request a five-second notification lifetime from posting (research native timeout and monotonic fallback during implementation); Android owns actual promotion, visibility and timing, so do not guarantee five seconds visibly on screen. No per-second refresh, wake lock, alarm, overlay, fake progress or priority escalation. If promotion fails, do not create persistent fallback clutter; dashboard-only status if available.
- Baseline current state on first enable/reconnect/restart without replaying old transitions. Debounce/deduplicate repeated identical callbacks. A genuine new observed transition replaces the same source's chip and starts its own five-second expiry; a stale expiry must not remove the newer chip. Disabling provider, loss of evidence or consent cancels derived chips immediately; no manufactured disconnect. No history entry for these transient events by default; no host identity, IP, port, pairing code, serial, raw notification text or debugging credentials retained or logged. No interference with existing charging/download/timer IDs or lifetime.

### Acceptance criteria for later implementation
- Synthetic tests: initially enabled and connected baseline (no chip), verified USB/wireless connect and disconnect, enabled-but-not-connected, ambiguous event (no connection claim), repeated same state (no expiry reset), new transition during lifetime, stale expiry, disable/revoke, reconnect/restart without replay, native duplicate skip, simultaneous charging and developer event, no history or source cancellation.
- With fake monotonic clock, a derived notification is scheduled to expire five seconds after posting; rapid changes and cancellation are deterministic. Verify actual native notification expiry and observed chip behavior independently on an owner-approved device pass; OS variation recorded. Test supported fallback without creating persistent notifications.
- Validate official icon reuse, localized EN/ES labels, no extra permissions or ADB control, no extra idle polling, original system notifications unchanged. Record supported source types and unavailable signals rather than promising universal coverage.

Status: approved product behavior; API/source compatibility, visual design and implementation not verified. Follow the existing correction/design/test approval gate before coding; not an MVP/Alpha blocker. Charging threshold alternatives and persistent Developer Status mode remain undecided follow-ups.

## Information-first priority review (2026-12-07)
Owner motto: **Prioritize information that Android doesn't already display.** See INFORMATION_REVIEW.md for every integration disposition. Pomo Cat and headphones remain high-value research targets where their data is missing from the intended chip surface; Transit/Uber/Uber Eats conditional on current native coverage; generic transfers preferred over unnecessary dedicated adapters. Exclude native duplicates. Developer Status remains opt-in momentary five seconds, not a persistent connection indicator. No new implementation scope or compatibility claims.

## Superseding notification rule (2026-12-07)
No standalone ordinary app notifications, including optional Live Status fallback. If promotion is known unavailable, use dashboard-only state; do not deliberately post an unpromoted notification. Native Live Updates remain Android notifications and may be rendered/demoted by Android. This supersedes earlier optional regular fallback examples, preserves original notifications and the five-second Developer Status scope.

## Developer status (deferred)

Feasibility notes from the 2026-12-14 review. Not implemented; it needs the owner's go-ahead after Alpha.

- `Settings.Global.ADB_ENABLED` is public and can be watched with a `ContentObserver`, only while our process is alive.
- `adb_wifi_enabled` is not in the public android-36 SDK, so R09 forbids using it.
- Shizuku state needs the Shizuku library.
- Android already posts its own notification for USB and wireless debugging, so ours would add little.
