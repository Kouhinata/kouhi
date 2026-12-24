# Phase 1: Library and offline import

Read first: `docs/02-design/SCREENS.md` (Library), `docs/03-technical/DATA-AND-SECURITY.md`

| Done | ID | Task | Folders | Proof |
| --- | --- | --- | --- | --- |
| [x] | T-101 | Database and first migration | core/database | Migration test (17 JVM tests, CI run 51645371131 green; 24 + 6 Python schema tests) |
| [ ] | T-102 | Import files (FR-001) | core/documents, feature/library | Antigem |
| [ ] | T-103 | Import folder (FR-002) | feature/library | Antigem |
| [ ] | T-104 | Import pasted text (FR-003) | feature/library | Identical-text test |
| [ ] | T-105 | List, covers, groups, tags, status | feature/library | Antigem |
| [ ] | T-106 | Search, sort, filter (FR-005) | feature/library | Test + Antigem |
| [ ] | T-107 | Select mode (FR-004) | feature/library | Antigem |
| [ ] | T-108 | Item details (FR-006) | feature/detail | Antigem |
| [ ] | T-109 | Basic backup and restore | core/repository | Round-trip test |
| [ ] | T-190 | Audit by a second AI (`docs/05-work/AUDIT.md`), report only | - | Findings closed |

Done when: 500 sample files import without a crash; failures show reasons.
