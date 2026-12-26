# Phase 8: Polish

Read first: `docs/03-technical/FORMATS.md`

| Done | ID | Task | Folders | Proof |
| --- | --- | --- | --- | --- |
| [ ] | T-801 | Downloads and storage (FR-051) | feature/downloads | Antigem |
| [ ] | T-802 | Full backup (FR-052): extends T-109 with progress, bookmarks, highlights, sources and downloads list | core/repository, feature/settings | Round-trip test |
| [ ] | T-803 | Error report (FR-053) | feature/settings | Antigem |
| [ ] | T-804 | CHM and UMD with our own code | core/documents | Test |
| [ ] | T-807 | Select mode: Send shares the selected files through the Android share sheet; Pack writes them into one ZIP at a place the user picks (rest of FR-004). No separate Nearby button | feature/library, app | Test + Antigem |
| [ ] | T-808 | App lock (FR-054). `androidx.biometric` is approved | app, feature/settings | Antigem |
| [ ] | T-809 | Book shortcut and bookshelf widget (FR-055, FR-056). Mockup first | app, core/repository, feature/library | Test + Antigem |
| [ ] | T-811 | DjVu, part 1: own decoder written from the published format specification, never from DjVuLibre or other GPL code. File structure and black-and-white (JB2) pages | core/documents | Sample pages compared + broken-file test |
| [ ] | T-812 | DjVu, part 2: colour (IW44) pages and the text layer, shown in the one reading layout | core/documents | Sample pages compared + original-text test |
| [ ] | T-805 | Performance and battery | - | Before/after numbers |
| [ ] | T-806 | Signed release build | app | APK installed |
| [ ] | T-890 | Audit by a second AI (`docs/05-work/AUDIT.md`), report only | - | Findings closed |

Done when: All Must requirements pass on a signed release build.
