# Continue

Design frozen 2026-12-04. Documentation initialized; application implementation not started. No builds, CI or physical device tests performed.

Next: read AGENTS.md, PLAN.md and IMPLEMENTATION.md; create impl/mvp from current main; implement ordered stages autonomously. Start by checking SDK/JDK/Gradle availability, then bootstrap app.

One-shot prompt: "Read AGENTS.md, PLAN.md, IMPLEMENTATION.md and CONTINUE.md. Implement the complete frozen Live Updater Android MVP autonomously in one branch and one PR. Follow the ordered tasks and usage limits, verify locally, produce the debug APK, update CONTINUE.md with exact outcomes and pending device tests. No scope expansion, merge or release. Sign PR Made by ChatGPT."

Unverified risks: OEM/native promotion eligibility, automatic background charging monitoring, source dismissal (leave unavailable where unsafe), timer metadata availability. Block 4 recommended defaults inferred, see PLAN.md.

Secondary scope update (2026-12-04): see INTEGRATIONS.md. Pomo Cat exact package confirmed by owner; headphone battery is first experimental Live Status target; Transit/Uber/Uber Eats research follows. Core implementation and acceptance criteria remain unchanged. No compatibility device tests yet.

Readiness prep (2026-12-04): READINESS.md and fixtures/notifications.json added. Start with pinned toolchain resolution and minimal native notification/listener/charging technical proof; then continue ordered implementation. No app code, build or CI executed. Toolchain combination not yet build-tested; Pomo Cat metadata, background charging and actual chip promotion remain device gates.

Icon policy added 2026-12-04: Material Symbols Rounded official VectorDrawable imports, shared semantic mapping, monochrome native notification icons, temporary adaptive launcher icon using official symbol. See READINESS.md section 8 and AGENTS.md. No custom icon geometry or icon dependencies; no assets imported yet.

Engineering rules (2026-12-04): RULES.md added; AGENTS.md, IMPLEMENTATION.md and READINESS.md require compliance with R01–R14 before changes and at final review. No architecture/scope changes, app code, automated enforcement or CI runs introduced. Read RULES.md before coding.

## Current coordination — 2026-12-05
The earlier pre-implementation notes above are historical. Implementation exists on impl/mvp (reviewed head 19cc19c00a097881d320dcac74b180909b892208); follow AGENTS.md owner device review gate, KNOWN_ISSUES.md and AUDIT.md before corrections. Draft PR #1 remains the implementation PR per the gate. Owner approved a future opt-in Developer Status feature: momentary mode, five seconds; see PLAN.md and INTEGRATIONS.md. No permission to resume correction coding, phone/ADB control, builds or CI follows from this approval. Integrate current main docs into impl/mvp before resuming approved work. No feature code or tests executed in this documentation update.

## Pending charging presentation correction — 2026-12-07
Owner approved omitting explicit battery percentage by default from the expanded charging Live Update card because it duplicates information already visible on their Pixel charging screen. Added LU-11 to KNOWN_ISSUES.md and updated PLAN.md. Preserve internal battery readings, existing percentage pill preference and full-charge dismissal; optional card percentage and exact layout to be reviewed. This is a documentation-only decision, not authorization to resume code, device control or CI. Include LU-11 in the consolidated design and test review before implementing.

## Product motto and review — 2026-12-07
Owner approved motto: Prioritize information that Android doesn't already display. INFORMATION_REVIEW.md reviews implementation head 19cc19c and planned integrations. LU-12 added to pending correction list; LU-11 retained. Preserve native skip and primary wattage, review redundant fallback, default presentation, suppression lifecycle and direct source tap with owner. Proposed changes do not override previously approved fallback behavior until approved. Main docs only; incorporate before resuming approved work on draft PR #1. No code, build, device control or CI.

## Owner notification preference — 2026-12-07
LU-13 pending: no ordinary app notifications or intentional unpromoted fallback; silently remove charging presentation when charging pauses, without ending underlying session, resume if verified and not suppressed. PLAN.md supersedes previous fallback policy. No code, tests, CI, device control or correction authorization; incorporate docs into impl/mvp before approved work.
