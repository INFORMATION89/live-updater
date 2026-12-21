# Agent instructions

Read PLAN.md, IMPLEMENTATION.md and CONTINUE.md once before work. Implement the frozen MVP autonomously; choose ordinary technical details without asking. Escalate only genuine product/safety conflicts or missing credentials. Do not expand scope or integrate Shizuku/Motion-UI in MVP.

Use one implementation branch (impl/mvp), one PR, no direct pushes to main for implementation, no merges or releases. Sign PR description exactly "Made by ChatGPT". Batch changes into coherent commits. Use supported native APIs and stable compatible dependencies, a pinned Gradle wrapper/version catalog, single app module, manual DI. No hardcoded user-facing strings, colors or configurable settings; named constants for technical thresholds. Avoid unnecessary abstractions, generated UI replicas, dependencies and duplicated documentation.

Usage budget: inspect only relevant files; do not repeatedly read unchanged docs, run narrowly targeted tests while iterating, consolidate final local verification; at most one full CI run initially (additional full runs require approval). Do not weaken tests, hide errors, disable checks or skip CI with commit markers. If tools or usage run out, update CONTINUE.md with exact branch/commit, completed work, failing commands/errors, remaining tasks and next command. No promise of unattended continuation. Stop when MVP acceptance criteria are satisfied as far as locally verifiable; explicitly mark physical tests pending. Do not invent test results. If a platform capability is unavailable, use safe supported fallback, document limitations. No release until owner tests device.

Secondary research: read INTEGRATIONS.md when working on compatibility. Prioritize core MVP. Only inexpensive compatibility research or generic parser fixtures during the overnight build; do not implement experimental status providers or dedicated adapters until core acceptance is met and follow-up scope is authorized. No copying GPL-3.0 Smartspacer code into Apache-2.0 Live Updater without verified compatible rights. Never claim untested compatibility.

Read READINESS.md at stage zero; follow its pinned baseline, proof-first sequence, lifecycle, budgets and checklists. Keep Developer Lab debug-only and exercise synthetic fixtures without production history or real notification dismissal. Update version pins only on concrete compatibility evidence; record changes. Do not treat prepared fixtures as executed tests. Keep all device verification pending until owner reports it.

Icon rule: use official Google Material Symbols Rounded Android VectorDrawable XML exports only for functional icons. Read READINESS.md icon mapping before UI/notification work; import only needed assets, retain source/license attribution, and reuse semantic resource IDs across screens. No generated or hand-authored icon path geometry, alternate icon libraries (including material-icons-core/extended), emoji substitutes, icon fonts or network-loaded icons. If a symbol is unavailable, choose the closest existing official symbol or omit redundant decoration; do not draw one. Native installed-app icons and standard Android adaptive launcher asset generation are permitted exceptions. Do not spend implementation time designing a logo.

## Mandatory engineering rules
Read [RULES.md](RULES.md) before implementation. R01–R14 are hard acceptance gates for every agent. Follow the pre-change and final diff review process there; ordinary in-scope choices remain autonomous, but material deviations require owner approval. No exceptions may be silently self-approved. Do not claim implementation complete with unresolved rule violations. The PR must include compliance and verification evidence; sign Made by ChatGPT.

## Owner device review gate (2026-12-05)

Read [KNOWN_ISSUES.md](KNOWN_ISSUES.md) before any further implementation or device testing. It supersedes prior autonomous implementation permission for corrections: pause code/UI/toolchain changes until owner approves the design and consolidated test matrix. No phone/ADB control, repeated builds/installations or new full CI without explicit owner approval. No merge or release while device acceptance is unresolved. Existing impl/mvp must incorporate this gate before resuming; draft PR #1 remains the single implementation PR.

Read [AUDIT.md](AUDIT.md) alongside KNOWN_ISSUES.md. Its A/D IDs are the correction backlog and test inputs; use the design sequence and record owner decisions before changing code. Static findings are not device test results.

## Information-first product gate (2026-12-07)
Project motto: **Prioritize information that Android doesn't already display.** Read INFORMATION_REVIEW.md before designing any new provider or modifying presentation. Identify intended surface, existing native/source information, incremental signal, supported evidence, cost and fallback. Do not introduce duplicate presentation by default or suppress originals to manufacture value. Keep existing scope and require owner approval for changed fallback/defaults and correction implementation.

Live Updates-only rule (owner decision 2026-12-07, LU-13): no standalone ordinary notifications or deliberate regular-notification fallback for any provider. On paused charging, silently remove our presentation without falsely ending the session. Keep original source/system notifications. Native promoted notifications and OS-owned rendering remain permitted; do not claim the OS guarantees chip visibility. Follow PLAN.md and the existing correction gate.

## Writing

Before writing any prose (README, docs, comments, commit messages, PR descriptions, app text), read [docs/WRITING.md](docs/WRITING.md) and follow it. A README follows [docs/README_TEMPLATE.md](docs/README_TEMPLATE.md). Both files are copies from INFORMATION89/writing-guide; change them there, not here.
