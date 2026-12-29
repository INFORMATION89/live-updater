# Plan

Live Updater shows charging, transfers and timers as Android Live Updates. The full specification is in [PLAN.md](../PLAN.md) at the top of this repo.

## Must stay true

Going against one of these is always the owner's decision. Each one was already in the specification.

- **"Prioritize information that Android doesn't already display."** The owner's motto.
- **Live Updates only.** No regular notifications, not even as a fallback (2026-12-07).
- **Private.** No network permission, and no AI while it runs.
- **Free and open source,** under Apache-2.0.
- **Native Android,** with Compose and Material 3, for Android 16 and newer.
- **The other app stays in charge** of its own timers and transfers.
