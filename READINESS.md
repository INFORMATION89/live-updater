# Development readiness — 2026-12-04

Approved preparation for the frozen MVP, written before implementation; physical device verification is still pending. Use this as the technical reference for IMPLEMENTATION.md. Numeric performance targets and concrete library versions below are engineering defaults, subject to measured verification, not observed results.

## 1. Platform contracts and edge cases

Android 16 API 36 native Notification.Builder (no compatibility wrapper needed): create channel with IMPORTANCE_DEFAULT (or suitable user-controlled importance, not MIN); declare POST_NOTIFICATIONS (runtime grant), POST_PROMOTED_NOTIFICATIONS (normal manifest permission). Use setOngoing(true), setRequestPromotedOngoing(true), smallIcon, contentTitle, standard/BigTextStyle/ProgressStyle as appropriate; no custom RemoteViews, group summary, colorized notification. Use setShortCriticalText for compact value; for timer prefer setWhen(future epoch milliseconds), setShowWhen(true), setUsesChronometer(true), setChronometerCountDown(true), without static text competing with timer. Do not fake progress. ProgressStyle accepts bounded progress/segments; use ordinary indeterminate notification if required. Check Notification.hasPromotableCharacteristics(), NotificationManager.canPostPromotedNotifications(), actual FLAG_PROMOTED_ONGOING via own active notifications separately; eligibility does not prove status-bar visibility. User can disable promotion per app; offer settings via Settings.ACTION_MANAGE_APP_PROMOTED_NOTIFICATIONS with package extra where supported, otherwise normal notification settings. Do not repeatedly nag. No sound/vibration on refresh; setOnlyAlertOnce(true), stable tag/id. Respect user channels and source visibility; use private notification visibility and sanitized public version. Immutable explicit PendingIntent for own actions, distinct identities; catch canceled source PendingIntent/ActivityNotFoundException. Never launch an activity in background without user action.

Listener: declare service with BIND_NOTIFICATION_LISTENER_SERVICE as service permission and matching service intent action; access via Android notification listener settings, not runtime permission. Check access and connection separately; only call getActiveNotifications after onListenerConnected. Snapshot and serialize callbacks; getActiveNotifications on reconnect and reconcile, not on every update. onListenerDisconnected is loss of evidence, not successful completion; cancel derived notifications, resume from fresh evidence. Skip own package, group summaries, messaging/calls/alarms/security notifications, excluded apps, other profiles if not supported, source FLAG_PROMOTED_ONGOING; also avoid competing with a source requesting native promotion. Do not dismiss any source in MVP unless independent live evidence exists; no such source currently demonstrated. Leave setting disabled with explanation rather than offering broken replacement. onNotificationRemoved reason is evidence of removal, not proof of successful task. Handle user dismiss, app cancel, snooze, channel removal, permission loss. Use getKey plus profile and activity generation; package/notification ID alone insufficient. Null/malformed extras, oversized strings, nonpositive max, negative progress, max overflow, indeterminate flag, duplicate callbacks and stale updates are normal. Reject invalid values instead of clamping misleading input; structured progress must still describe a bounded activity. Completion only with authoritative terminal evidence (valid bounded progress at max is completion of reported progress, not necessarily successful file verification; if ambiguous record ended/unknown). Restrict English/Spanish fallback to explicit operation and valid percent, not generic numbers or titles. Cap examined text length at 512 characters per field, no raw logging.

Timers: require explicit countdown evidence and credible future deadline; read when, EXTRA_SHOW_CHRONOMETER, EXTRA_CHRONOMETER_COUNT_DOWN; when alone is not a deadline. Convert wall-clock deadline to elapsedRealtime basis at observation, rebase if source changes; recompute after time change or reconnect using source, not persisted elapsed clock across boot. Native countdown should render without per-second notify. When zero reached, remove derived countdown or wait for next authoritative phase, never invent completion. Distinguish paused/stopped/expired; do not infer new deadlines from a static text value. Pomo Cat title variants and visible header are observed, extras still hypotheses (INTEGRATIONS.md).

Battery: ACTION_BATTERY_CHANGED is sticky, runtime receiver only; on start query sticky snapshot; dynamic registration while app or bound listener is active. Read level/scale (validate scale), EXTRA_STATUS, EXTRA_PLUGGED, EXTRA_VOLTAGE (mV), EXTRA_TEMPERATURE (tenths °C), BATTERY_PROPERTY_CURRENT_NOW (µA, positive net charging per API), computeChargeTimeRemaining() (ms, -1 unavailable), isCharging where useful. getIntProperty unsupported Integer.MIN_VALUE for modern target; getLongProperty unsupported Long.MIN_VALUE. Reject sentinels, absent extras, invalid ranges and inconsistent data; zero current may be valid paused state; negative current is net discharge, not positive charging power. P(W)=currentµA*voltage_mV/1e9 using Double before multiply; 2,000,000 µA × 4,000 mV = 8 W. Battery power differs from wall/USB power. No guessed ETA, no absolute-value sign conversion. Plugged and charging are distinct; paused charging/limit should show truthful state without positive power, stop when full/unplugged. Dynamic receiver lifetime must match owner; no busy work while unplugged. API 26 implicit broadcast restrictions mean a manifest power broadcast cannot be relied upon to revive a dead process; notification listener can help only while connected and consented. Android 12+ restricts background FGS starts; do not start from arbitrary power broadcasts, claim fake FGS type, use alarms, persistent wake locks or request blanket battery exemption. First prove supported active-process/listener path; if needed consider a user-initiated properly declared specialUse FGS only after verifying actual necessity, OS constraints and user disclosure. No guarantee after force-stop; show monitoring unavailable and provide recovery. No mandatory notification listener consent solely for charging UI. 

Primary sources (checked 2026-12-04):
- https://developer.android.com/develop/ui/views/notifications/live-update
- https://developer.android.com/reference/android/app/Notification.Builder
- https://developer.android.com/reference/android/app/Notification
- https://developer.android.com/reference/android/app/NotificationManager
- https://developer.android.com/reference/android/service/notification/NotificationListenerService
- https://developer.android.com/reference/android/os/BatteryManager
- https://developer.android.com/reference/android/content/Intent
- https://developer.android.com/about/versions/oreo/background
- https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
- https://developer.android.com/develop/background-work/services/fgs/service-types

## 2. Pinned toolchain baseline
Prefer a conservative stable AGP 8 series instead of AGP 9 migration during MVP. Pin in wrapper/catalog; no dynamic versions. Versions are selected from documented releases and compatibility tables; actual combined resolution/build remains a stage-zero gate.
| Component | Baseline |
|---|---|
| min/compile/target SDK | 36 / 36 / 36 |
| Android SDK Build Tools | 35.0.0 (AGP default) |
| JDK / Java/Kotlin JVM target | 17 / 17 |
| Android Gradle plugin | 8.13.2 |
| Gradle wrapper | 8.13 |
| Kotlin and Compose compiler plugin | 2.2.21 (same version) |
| KSP | 2.2.21-2.0.4 |
| Compose BOM | 2025.10.00 |
| Material3 | 1.4.0 (explicit pin if BOM differs) |
| Activity Compose | 1.11.0 |
| Lifecycle | 2.9.4 |
| Room runtime/compiler | 2.8.3 |
| DataStore preferences | 1.1.7 |
| kotlinx.coroutines | 1.10.2 |
| JUnit | 4.13.2 |
Use only stable Material3 Expressive components present in pinned library; narrowly scoped opt-in only if required by stable artifact, do not reproduce unavailable components. Verify Gradle wrapper distribution checksum and JDK vendor/build; use official SDK manager, Google/Maven Central/Gradle Plugin Portal; no secrets or SDK paths committed. Stage zero: gradle --version, SDK platform availability, resolve dependencies, compile minimal debug app with Room/KSP and Compose, inspect merged manifest. If resolution fails, change only incompatible pins, document exact error and replacement rationale in CONTINUE.md. Do not call baseline build-tested until verified. Use Android Studio supporting AGP 8.13 (Narwhal 3 Feature Drop or compatible newer).
Sources: https://developer.android.com/build/releases/agp-8-13-0-release-notes ; https://developer.android.com/build/kotlin-support ; https://developer.android.com/develop/ui/compose/setup-compose-dependencies-and-compiler ; https://developer.android.com/develop/ui/compose/bom/bom-mapping ; https://developer.android.com/jetpack/androidx/releases/compose-material3 ; https://github.com/google/ksp/releases ; https://developer.android.com/jetpack/androidx/releases/room ; https://developer.android.com/jetpack/androidx/releases/datastore ; https://developer.android.com/jetpack/androidx/releases/activity ; https://developer.android.com/jetpack/androidx/releases/lifecycle

## 3. Debug Developer Lab
Small debug-only Settings entry backed by src/debug (not just hidden release UI); no external exported component, no network, no notification content dumps. Use real reducer and real native notification publisher with separate debug IDs/channel, synthetic providers and fake clock for deterministic runs. Controls: start/update/finish/cancel determinate & indeterminate progress, timer focus/break/pause/reset, charging samples (missing/negative/current/ETA, full/unplug), start simultaneous activities, simulated permission/promotion failure, reset all. Optional future accessory stub not required. Show counters (samples, posts, active IDs, permission, structural eligibility, actual promoted flag) and sanitized state; mark simulation clearly. No production history writes or real source dismissal, stop and clean all simulated notifications on exit/reset, include release build exclusion check. Real notification permissions still needed for publishing; distinguish simulated and actual permissions. Keep basic controls; no custom graphics or extra module.

## 4. Lifecycle model
Separate source lifecycle from presentation: detected -> active <-> paused -> terminal (completed, canceled, ended_unknown). Suppressed is a presentation flag, not source completion. Candidate rejected yields no session/history. Native promotion is a separate presentation state (not requested / requested / eligible / promoted / fallback / blocked); never claim visible chip from flag alone. Manual dismissal suppresses that generation, no republish on update/reconnect; new genuine activity can show again. Source native/exclusion/permission loss cancels derived presentation immediately; permission loss ends observed segment unknown or suspends until revalidated, not completed. On source disappearance/explicit cancellation/finish handle terminal once; release timers, no further publish. Generation changes only from explicit new start, remove/repost, trustworthy reset or phase boundary, not routine progress fluctuation. Stable per-generation ID/tag; persist only minimal reconciliation/suppression metadata (no raw keys or text; digest if needed), bounded to seven days, clean on revoke/clear as appropriate. Reconcile actual own active notifications after restart, cancel orphans, do not resurrect stale sessions. Serialize events, avoid duplicate terminal writes via unique generation key; monotonic clock for durations, wall clock for expiry; injected clock and fake scheduler in tests. Source removal races, native promotion changes, user-dismiss callbacks and permission revocation tested. Store minimal terminal history once per real session; synthetic activities excluded.

## 5. Sampling/performance budgets (initial targets, not measured)
- No periodic app polling, scheduled wakes or app-held wake lock while idle/unplugged; listener event-driven. Timers: zero per-second publisher updates while deadline unchanged.
- Charging while interactive: sample every 5 s; noninteractive: 30 s when execution allowed, no forced wake; immediate on meaningful battery/plug/status events. Stop on full/unplug/revocation; paused charging use slow sampling or event-only. If OS suspends, no catch-up burst. Default EMA alpha 0.25 (reset per session; first valid sample seeds); only positive valid charging readings enter smoothed charging watts. Aggregate time-weighted average over valid observed intervals, peak raw valid sample, do not bridge gaps >2 sampling intervals; omit if no valid values. If reading stale >2 intervals show unavailable/fallback. No individual sample persisted.
- Publish on state transitions immediately; coalesce normal updates per activity to at most once every 2 s (progress) or 5 s interactive/30 s noninteractive (charging); no posts if rendered content unchanged. Watt rounding 0.1 W with 0.5 W change threshold or meaningful state/ETA/percentage change; labels and units localized. Terminal/revoke bypass throttle. Bounded queue latest-value coalescing, preserve terminal transitions.
- Target source-event to publish p95 <500 ms excluding intentional coalescing and OS scheduling; reducer p95 <10 ms for 100 synthetic events; cold start time-to-initial-display <1.5 s median across 5 launches on owner device (release-like build if available), no main-thread disk I/O. Aim <100 MB PSS idle after stabilization; report device/build and measurement caveats, not hard universal claims.
- Screen-off unplugged 30 min: zero app poll ticks/notification refreshes with no source events, no wake locks; charging 30 min: <=60 periodic samples screen-off plus event-driven samples; report actual counts. Optional matched baseline/monitoring battery tests 60 min screen-off unplugged, target <=1 percentage-point incremental drain, repeat if noisy; not a reliable precision measure, report inconclusive when needed. Use adb shell dumpsys batterystats/meminfo and am start -W, Perfetto only if necessary; no full raw dumps in repo. Compare before/after with same device/conditions; record actual counts and errors. Targets are review thresholds, not unsupported guarantees.

## 6. Final review checklist
- [ ] All approved MVP behaviors mapped to tests or explicit device checks; no secondary scope expansion.
- [ ] API 36 compile; wrapper/catalog reproducible; no dynamic dependencies, license or manifest surprises.
- [ ] Native notification eligibility and fallback truthful; user controls honored; safe intents, privacy, no duplicate source/native/self.
- [ ] Reducer serialized and idempotent; race/removal/restart/phase changes; no stale notifications or duplicate terminal history.
- [ ] Correct battery units, signed current, sentinel/ETA handling; no invented data; no idle polling/illegal FGS/wake locks.
- [ ] EN/ES resources, dynamic theme, dark mode, large text, TalkBack labels, accessible touch targets.
- [ ] No internet, raw notification logs, personal fixture data, backup leakage, exported debug components or privileged permissions.
- [ ] Synthetic fixtures exercised by tests; Developer Lab absent from release; tests/lint/assembleDebug outcomes recorded; no weakened checks.
- [ ] One implementation PR, no merge/release; exact artifact path, build environment and remaining blockers in CONTINUE.md; signed with the actual model identity.

## 7. Owner physical device checklist

One pass with one APK. For each line record PASS, FAIL, BLOCKED or NOT RUN, with Android version, model, APK SHA-256 and what was observed. Check chip, expanded shade, lock screen and in-app card separately. Sanitized evidence only.

Setup and permissions
- [ ] Fresh install: nothing from other apps appears before "Finish setup".
- [ ] Deny, grant and revoke notifications, notification access and Live Updates while something is active: no ordinary notification appears; the app says it is shown only there; no false history entry.

Charging
- [ ] USB and wireless: chip and card show net watts and time remaining, no percentage; the Settings switch adds it.
- [ ] Charge limit or pause: the update disappears silently and returns on resume. Full and unplug remove it, with one history entry.
- [ ] Screen off and on, app closed, restart, force-stop, reboot. Compare the estimate with Android's, with times noted.
- [ ] Dismiss the chip, clear history, reopen: it stays dismissed. With notification access, it returns on the next plug-in.

AirSync (LU-04)
- [ ] While charging: baseline, start AirSync, lock, reconnect, stop. Note whether the chip is displaced or the notification removed, and whether Home shows "Update dismissed" or "Not being observed right now".

Sources
- [ ] Download and upload: update, pause, cancel, complete, two apps at once. Original notifications stay. No duplicate of a native Live Update. Outcomes in History are truthful, including wording in Spanish.
- [ ] Tap a transfer card, then "Open source app": the source opens.
- [ ] Snooze a source notification, change a setting, unsnooze: one session, no history entry.
- [ ] Pomo Cat focus, break, pause, reset, phase change. Google Clock is skipped.
- [ ] Turn notification access off and on during a transfer: one session, no duplicate.

Developer Lab
- [ ] Each activity and all three: go Home, open the shade, lock, return, stop. Swipe one away: it stays away. Leave 15 minutes: it stops. Kill the app: leftovers are gone on reopen.

Appearance and budgets
- [ ] EN/ES, light/dark, large font, TalkBack, icon legibility.
- [ ] 30-minute idle and charging budgets from section 5.

## 8. Icon asset contract (2026-12-04)
Owner requested a predefined icon policy to avoid custom drawing. Engineering defaults: Material Symbols Rounded, weight 400, grade 0, optical size 24, fill 0 for normal UI and fill 1 for selected navigation / notification glyphs where appropriate. This is a proposed consistent visual default, not a change to the frozen functional scope.

Import official Android XML from https://fonts.google.com/icons (Android download) into app/src/main/res/drawable with descriptive names such as ic_download_24.xml; for official upstream SVG only, use Android Studio Vector Asset import. Preserve exported geometry. Record source symbol name, variant/axes, source URL, import date and upstream revision when obtainable in an asset provenance/third-party notices file. Retain Apache-2.0 license and applicable upstream notices. Bundle only used drawables. No runtime font, external asset service, material-icons-core/extended, icon library dependencies, AI-drawn paths, Canvas icons, or hand-authored replacement paths. Fallback: closest existing official symbol or omit redundant decoration, not a custom drawing.

Suggested semantic mapping (verify exact names in official catalog when importing):
| Role | Material Symbol |
|---|---|
| Home | home |
| History | history |
| Settings | settings |
| Charging | battery_charging_full |
| Download / upload | download / upload |
| Generic progress | sync |
| Timer / focus | timer |
| Break | coffee |
| Completed / canceled / uncertain | check_circle / cancel / help |
| Paused / resume | pause / play_arrow |
| Permissions / warning | shield / warning |
| App management | apps |
| Back / details / close | arrow_back / chevron_right / close |
| Developer Lab | science |
| Future headphone / transit / ride / delivery | headphones / directions_transit / directions_car / delivery_dining |

Compose: standard Icon(painterResource(...), contentDescription=...) with MaterialTheme/LocalContentColor, normally 24 dp, 48 dp minimum interactive target, localized description for standalone actions and null for redundant decorative icons. No icon-only state distinction; add text or semantic state. Navigation filled selection and unfilled inactive variants, native Material3 component behavior. Support RTL auto-mirroring only for directional navigation, not media controls. Use installed app icon via PackageManager as an Image for app identity when available; preserve original colors, fall back to apps. Do not copy third-party branding or draw lookalikes. No broad package visibility permission solely for icons.

Notifications: stable, local, simple monochrome alpha-mask small icon (opaque white silhouette, transparent background), sourced from filled official Material Symbols, suitable at small sizes; Android controls tint and sizing. Use Notification.Builder.setSmallIcon with local drawable resource; use shared semantic mapping where feasible. Never use an adaptive launcher icon, colored bitmap, emoji, or source-app icon as the status-bar glyph. Verify legibility on chip, shade, light/dark and lock screen. Do not modify icon geometry to show changing numeric readings; use native short critical text/progress instead.

Launcher: plain adaptive icon, dynamic-color background with transparent foreground and monochrome layers (owner decision 2026-12-14, replacing the notifications_active bell); temporary Alpha identity, no original logo design in MVP. If launcher asset import requires conversion, use official tooling, no drawn glyph. Keep separate launcher and notification resources.

Review gate: verify icons are official imported resources with attribution, no manual paths or old icon dependencies, semantic mapping reused, theme tint and accessibility correct; test notification masks and launcher themed icon. No icon files imported or runtime verification performed by this documentation change.

References: https://developer.android.com/develop/ui/compose/graphics/images/material ; https://developers.google.com/fonts/docs/material_symbols ; https://github.com/google/material-design-icons ; https://developer.android.com/studio/write/create-app-icons ; https://developer.android.com/design/ui/mobile/guides/home-screen/notifications

## 9. Mandatory engineering review
The final review also checks every rule R01–R14 in [RULES.md](RULES.md). Include a compact compliance checklist with evidence and owner-approved exceptions, if any. Unresolved violations block a completion claim; unrun physical device checks remain explicitly pending. Prefer existing compiler/lint/test checks; do not invent a custom framework to enforce rules. No extra full CI without approval.

## 10. Superseding owner notification policy (2026-12-07)
Apply PLAN.md Live Updates-only decision and LU-13 in place of earlier ordinary-notification fallback examples. No intentionally unpromoted alerts or notifications; dashboard-only when eligibility/permission is known unavailable. Native requested promotion may still be demoted by OS; test supported reconciliation, no polling/repost loop. Charging pause cancels only presentation, keeps observed session, no false terminal write; resume if verified and not suppressed. Verify real source notifications untouched; add focused regression to existing consolidated matrix, no new CI or device control authorization.
- Countdown in deep sleep: the chip and notification disappear at zero with the screen off; on wake the app shows no expired timer and History has one entry.
- Swipe away each kind of update, with and without notification access; it must not return.
- TalkBack on Home, History and Settings; font scale 2.0 and largest display size on the owner's device.
