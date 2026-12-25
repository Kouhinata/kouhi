# Phase 1: Library and offline import

Read first: `docs/02-design/SCREENS.md` (Library), `docs/03-technical/DATA-AND-SECURITY.md`

| Done | ID | Task | Folders | Proof |
| --- | --- | --- | --- | --- |
| [x] | T-101 | Database and first migration | core/database | Migration test (17 JVM tests, CI run 51645371131 green; 24 + 6 Python schema tests) |
| [x] | T-102 | Import files (FR-001) | core/documents, feature/library | Antigem pass 2026-12-25 on CI debug APK 9bd4065 (run 51669736423): 17-file mixed batch -> 9 imported + 8 plain reasons; 500-file batch -> 497 imported + 3 reasons, no crash; long text, font 1.3/1.5, light/dark, rotation; 41 new unit tests |
| [x] | T-103 | Import folder (FR-002) | feature/library | Antigem pass 2026-12-25 on CI debug APK 9ae0cdf (run 51697486725): read in place + copy, subfolder groups + flat list, Skip/Update duplicates, 6 skipped + 2 failure reasons, cancel keeps partial import without skipped sheet, 5001-file scan, long text, font 1.3/1.5, light/dark, rotation, restart; 41 new unit tests |
| [x] | T-104 | Import pasted text (FR-003) | feature/library | Antigem pass 2026-12-25 on CI debug APK 74db5b7 (run 51737246103): byte-identical saved .txt (sha256 matched for 28, 160 and 1,503-byte texts), title trim + first-line fallback, duplicate Skip/Update, cursor insert + selection replace + empty-clipboard message, discard dialog all close paths and width cap, write failure keeps draft + retry succeeds, font 1.3/1.5, light/dark, rotation, restart; 24 new unit tests |
| [x] | T-105 | List, covers, groups, tags, status | feature/library | Antigem pass 2026-12-25 on CI debug APK 2f19baf (run 51762200218): group strip with counts, filtering and All groups reset; covers + lacquer placeholder; title/author/group/tag ellipsis; reading-state status, tag chips + "+N", progress bar vs format-only and null-percent row; long/empty groups; light/dark, font 1.3/1.5, landscape rotation, restart; 6 new unit tests |
| [x] | T-106 | Search, sort, filter (FR-005) | feature/library | Antigem pass 2026-12-25 on CI debug APK 5ae74cb (run 51772887844): live search with count and clear; accent-insensitive Benitez→Benítez; three no-results variants; sort sheet 4 orders with persisted choice across relaunch; filter sheet kind/status/tag chips with counts, disabled zero CTA and Clear filters; empty library hides controls; long text, light/dark, font 2.0, landscape rotation, restart; 22 new unit tests |
| [x] | T-107 | Select mode (FR-004) | feature/library | Antigem pass 2026-12-25 on CI debug APK 74a95e4 (run 51788419865): select mode chrome hiding, row selection, Select all/Clear/Back/X; Group/Tag/Status sheets creating and assigning new values with chip, duplicate and 60-char validation; filtered select-all; share sheet; Delete dialog Cancel/Back/scrim and confirmed mixed deletes with FK cascade, owned copies/covers removed, originals byte-identical, clean `foreign_key_check`/`integrity_check`, empty state; rotation, restart, font 2.0 dark; 21 new unit tests. Partial FR-004: Open, Details, Download, Pack, Send, Nearby deferred (see STATUS.md mapping) |
| [ ] | T-108 | Item details (FR-006) | feature/detail | Antigem |
| [ ] | T-109 | Basic backup and restore | core/repository | Round-trip test |
| [ ] | T-190 | Audit by a second AI (`docs/05-work/AUDIT.md`), report only | - | Findings closed |

Done when: 500 sample files import without a crash; failures show reasons.
