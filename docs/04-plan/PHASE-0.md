# Phase 0: Design and foundation

Read first: `docs/02-design/`, `docs/03-technical/ARCHITECTURE.md`, `docs/03-technical/FOLDERS.md`

| Done | ID | Task | Folders | Proof |
| --- | --- | --- | --- | --- |
| [x] | T-001 | Answer the PRD open questions | docs | Owner's answers |
| [x] | T-002 | 3 mockup directions: Library, Reading, Watching | docs/02-design | Owner picked D · Impression (2026-12-24) |
| [x] | T-003 | Design tokens and other screen mockups | docs/02-design | Owner approved (2026-12-24) |
| [x] | T-004 | Technical decisions (2 options each) | docs/03-technical | Owner picks D1–D6 = A on 2026-12-24, alternatives kept open; `DECISIONS.md` |
| [x] | T-005 | Data schema incl. Mitsuki separation | core/database | 24/24 tests pass (`python3 core/database/tests/test_schema.py`); `core/database/README.md` |
| [x] | T-006 | Minimal project, logo, navigation | app, core/design | CI green (`d555d61`); APK installed and checked on Antigem |
| [x] | T-007 | Create and back up the signing key | outside repo | Owner confirms (2026-12-24); release signing wired and signed APK verified (run 51527086271) |
| [x] | T-090 | Audit by a second AI (`docs/05-work/AUDIT.md`), report only | - | Findings closed 2026-12-24: F-01 owner accepts keeping early `core/documents` + `core/player` (incl. out-of-folder edits) for now; F-02 `0224f3b`; F-03 `74f1cf3`; re-audit pass. New CI APK `6c4de073…15db` not launched over prior build (CI debug key rotates; app UI code unchanged) |

Done when: Design approved and the CI APK opens.
