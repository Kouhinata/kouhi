# Phase 2: Reader

Read first: `docs/02-design/SCREENS.md` (Reading), `docs/03-technical/FORMATS.md`, `docs/03-technical/ARCHITECTURE.md`. Prove the layout with TXT first, then add formats one by one.

| Done | ID | Task | Folders | Proof |
| --- | --- | --- | --- | --- |
| [x] | T-201 | Document model | core/documents, core/model | Test |
| [x] | T-202 | Reading layout + TXT (FR-010). Adds Open to library rows, Select mode and details | feature/reader, core/reader, feature/library, feature/detail | Antigem |
| [x] | T-203 | EPUB | core/documents, feature/reader | Original-text test + Antigem |
| [x] | T-204 | CBZ, CBT and image folders as image blocks. CBR and CB7 come with T-209 | core/documents | Side-by-side screenshots |
| [x] | T-205 | PDF | core/documents | Side-by-side screenshots |
| [x] | T-206 | MD, HTML, MHTML | core/documents | Original-text test |
| [ ] | T-207 | MOBI, AZW, AZW3, PRC, FB2 | core/documents | Original-text test |
| [ ] | T-208 | DOCX, ODT, RTF | core/documents | Original-text test |
| [ ] | T-209 | ZIP, RAR, 7Z archives, including CBR and CB7. The RAR library licence needs owner approval first | core/documents | Test |
| [ ] | T-210 | Display, modes and gestures (FR-011 to FR-013) | feature/reader, core/reader, core/database | Antigem |
| [ ] | T-211 | Contents, search, bookmarks, highlights, resume (FR-014). Saves progress and shows it in the library and details | feature/reader, core/reader, core/database, core/repository, feature/library, feature/detail | Test + Antigem |
| [ ] | T-212 | Name replacement and role reversal (FR-015, FR-071) | core/reader, feature/reader | Original-text test + Antigem |
| [ ] | T-213 | Read aloud with installed speech engines (FR-015, FR-080, FR-082 to FR-085) | core/reader, feature/reader | Test + Antigem |
| [ ] | T-214 | History and continue, reading (FR-050) | feature/history, core/repository | Test + Antigem |
| [ ] | T-215 | Text styling and themes (FR-060, FR-061) | core/design, core/database, feature/reader | Test + Antigem |
| [ ] | T-216 | Page turning, gesture and key mapping, reader bar (FR-062, FR-063, FR-069, FR-070, FR-072) | core/reader, feature/reader, feature/settings | Test + Antigem |
| [ ] | T-217 | Five auto-scroll modes (FR-015, FR-064) | core/reader, feature/reader | Test + Antigem |
| [ ] | T-218 | Brightness, blue light filter, ruler (FR-015, FR-065, FR-066) | feature/reader | Test + Antigem |
| [ ] | T-219 | Page animations, orientation, two pages (FR-067, FR-068) | feature/reader | Test + Antigem |
| [ ] | T-220 | Selection tools and footnotes (FR-073) | core/reader, core/network, feature/reader | Test + Antigem |
| [ ] | T-221 | PDF tools and themes (FR-074) | core/documents, core/database, feature/reader | Test + Antigem |
| [ ] | T-222 | Reading statistics (FR-075) | core/database, core/repository, feature/reader | Test + Antigem |
| [ ] | T-223 | EPUB3 audio and video (FR-076) | core/documents, core/player, feature/reader | Test + Antigem |
| [ ] | T-224 | Built-in offline voices and licence info (FR-081, FR-086). Languages wanted: English, Japanese, Chinese, Korean, Indonesian. First show the owner 2 voice stacks with no GPL or LGPL and which of these languages each covers. A language with no such voice uses the phone's own engine (FR-080) | core/reader, core/network, feature/reader | Test + Antigem |
| [ ] | T-290 | Audit by a second AI (`docs/05-work/AUDIT.md`), report only | - | Findings closed |

Done when: Every format of this phase opens in the same layout with identical text.
