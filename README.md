# Live Updater

An Android 16+ utility that adds native Live Updates to compatible charging sessions, progress notifications and timers. All processing happens on the device.

**Status:** in development, not released. The first build is a debug APK for manual testing, on the draft [MVP pull request](https://github.com/INFORMATION89/live-updater/pull/1). It doesn't merge until the owner has tried it on a phone. What is fixed and what isn't checked is in [known issues](KNOWN_ISSUES.md). The planned first release is 0.1.0 Alpha, and it waits for device verification.

## What it does

- Shows charging sessions as Live Updates.
- Turns compatible progress notifications, such as transfers, into Live Updates.
- Shows timers as Live Updates.

[Compatibility and Live Status research](INTEGRATIONS.md) looks at optional chips for information Android doesn't already show, such as headphone battery, plus Pomo Cat and transport or delivery apps. These are research targets, not promised Alpha features.

## Platforms

Android 16 and later.

## Documentation

| If you want to… | Read |
| --- | --- |
| Understand the product | [Product specification](PLAN.md) · [Privacy](PRIVACY.md) |
| See where it stands | [Development status](CONTINUE.md) · [Known issues](KNOWN_ISSUES.md) |
| Test it | [Implementation and acceptance tests](IMPLEMENTATION.md) · [Readiness and device test checklist](READINESS.md) · [Synthetic test fixtures](fixtures/notifications.json) |
| Change the code | [AGENTS.md](AGENTS.md) · [RULES.md](RULES.md) |

## License

Apache-2.0. See [LICENSE](LICENSE).
