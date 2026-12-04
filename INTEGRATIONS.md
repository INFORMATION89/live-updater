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
