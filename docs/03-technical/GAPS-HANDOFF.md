# Kouhi · gap closure brief (hand-off for a builder agent)

Kouhi is one Android app for reading and watching: novels, books, comics, manga, anime, movies and dramas. Kotlin + Jetpack Compose, plugin based, with a private space called Mitsuki. Phase 0 design and technical decisions are done; T-005's data schema is in `core/database`.

Your job: write Kouhi's **own** source code to close the gaps in the chosen technical options. Think it through, then build — do not reach for a GPL/AGPL library to make a gap disappear.

## Hard rules — non-negotiable

- **No GPL, no AGPL** dependencies, directly or transitively. Do not copy code or assets from any GPL/AGPL project or from any other app (K-03). Everything you write is Kouhi's own permissive code (Apache-2.0 unless noted). The only flagged exception is D1 option B (our own LGPL-2.1-or-later FFmpeg build) and only if the owner explicitly flips from A to B.
- **Do not invent features** (K-02). Every item cites an FR or owner request; new ideas go to `docs/06-ideas/IDEAS.md` or are asked.
- **Phase order.** T-006 (minimal project, logo, navigation, APK installed on Antigem) is the current open task. D3/D5/D6 items below belong to it. D2 items are Phase 2, D1 items are Phase 3. Start with T-006 unless the owner says otherwise.
- Read `README.md` (K-01 to K-14) and `AGENTS.md` before touching anything. In short: one reading layout for every format (K-05); one watching layout for every source (K-06); original text is never altered (K-04); errors name the exact cause in plain words (K-09); no dead code (K-10); one task's folders at a time (K-11); test on the Antigem virtual screen (K-12); no placeholder screens or empty buttons (K-08).
- Tests go with the code. Run `bash tools/check-rules.sh` before every commit. Commit locally in small steps; build only on GitHub CI (`.github/workflows/android.yml`), never on the phone.

## Read first (in the repo)

- `README.md`, `AGENTS.md`
- `docs/01-product/PRD.md` — FR-001 to FR-053, NFR-01 to NFR-08
- `docs/03-technical/ARCHITECTURE.md`, `FORMATS.md`, `FOLDERS.md`, `DATA-AND-SECURITY.md`
- `docs/03-technical/DECISIONS.md` — full reasoning, licence table, version snapshot (researched 2026-12-24)
- `docs/02-design/SCREENS.md`, `MITSUKI.md`, `TOKENS.md`
- `core/database/README.md`, `schema/`, `tests/test_schema.py` — T-005 schema and migration proof

## Chosen options (owner picked A for all six on 2026-12-24; B kept open, not used)

| ID | Chosen A | Licence | Scoped B (only if A hits its trigger) |
| --- | --- | --- | --- |
| D1 | Pure Media3 1.11.2 + Android platform decoders | Apache-2.0 | Media3 + our own LGPL FFmpeg video extension (LGPL, not GPL) |
| D2 | Platform `PdfRenderer` + PdfBox-Android `2.0.27.0` for text below API 35 | Apache-2.0 | PdfBox-Android for rendering too |
| D3 | Hilt 2.61 + `androidx.hilt:hilt-lifecycle-viewmodel-compose:1.4.0` | Apache-2.0 | Koin 4.2.2 |
| D4 | applicationId `io.github.kouhinata.kouhi` | — | `app.kouhi` |
| D5 | Bundle Noto Serif (Roman + Italic) + Noto Serif Display variable | SIL OFL-1.1 | Platform serif |
| D6 | minSdk 26 (Android 8) | — | minSdk 29 |

Version snapshot (research only, confirm on CI in T-006): Kotlin 2.4.21 for Hilt (2.5.0 has a metadata mismatch, Dagger #5415), KSP 2.3.16, AGP 9.5.3, Gradle 9.9.4, compileSdk 37.1 / targetSdk 37, Compose BOM 2026.12.00, Media3 1.11.2, Room 3.0.3 (`androidx.room3`), DataStore 1.3.0, Navigation 3 1.2.2, WorkManager 2.12.0, Coil 3.7.0, Coroutines 1.11.0, Serialization JSON 1.13.0, OkHttp 5.5.1, jsoup 1.24.1, QuickJS binding `io.github.dokar3:quickjs-kt-android:1.1.4`.

## The gaps to close

### T-006 · project foundation (build now)

**G1 · D3 Hilt** — Hilt 2.61's processor rejects Kotlin 2.5 metadata (maximum supported 2.4.0); clean builds are slower; each module needs wiring.
- Build a shared Gradle convention plugin (in `build-logic`) that applies Hilt + KSP consistently to app/core/feature modules.
- Start on Kotlin 2.4.21 + KSP 2.3.16 + Hilt 2.61; if the metadata pin `org.jetbrains.kotlin:kotlin-metadata-jvm:2.5.0` is tried, prove it on GitHub CI. Move to Kotlin 2.5.x when Dagger supports it.
- Acceptance: `assembleDebug` + `testDebugUnitTest` + `lintDebug` green on CI with Hilt graph generation; a missing binding fails the build.

**G2 · D5 Fonts** — bundling Noto Serif + Noto Serif Display adds ≈6 MB raw, needs the OFL notice, and variable axes must be set in Compose.
- Bundle the variable fonts (body Roman/Italic, display Roman) in `core/design` resources; load weights 400/500/600 and true italic through Compose `FontVariation.Settings`; verify API 26 support.
- Ship the SIL OFL-1.1 license notice inside the APK (assets / About).
- Build a font-subsetting step (Latin first, other scripts later) that shrinks the raw size without changing the design; record the measured before/after APK size.
- Acceptance: `--font-serif` and `--font-display` match `TOKENS.md` on API 26 and current API; fallback for a missing glyph tested; OFL notice present.

**G3 · D6 Minimum Android version** — API 26 means an extra test lane and Android 8–9 OEM decoder variation.
- Keep minSdk 26; confirm the merged manifest after dependencies.
- Add an API 26 test lane to CI (alongside the current lane) once the project builds.
- Do not add API-29-only APIs without a guarded fallback.
- Acceptance: CI builds and unit tests on the API 26 lane; manifest confirms minSdk 26.

**G4 · D4 applicationId** — `io.github.kouhinata.kouhi` is long and tied to the GitHub identity; permanent after first install.
- No code workarounds. Set `applicationId = "io.github.kouhinata.kouhi"` and use it consistently; keep it unchanged once installed/published.
- Only the owner can decide to switch to `app.kouhi` before the first install.

### Phase 2 · reader (plan now, build in Phase 2)

**G5 · D2 PDF text extraction** — two text paths (platform on API 35+, PdfBox below), PdfBox is from January 2023, memory-heavy on huge PDFs, imperfect multi-column reading order; scanned PDFs have no text at all.
- Build one `PdfTextExtractor` interface (in `core/documents` or `core/reader`) with two backends: platform `PdfRenderer.Page.getTextContents()` / `searchText()` / `LoadParams.setPassword()` on API 35+, PdfBox-Android 2.0.27.0 `PDDocument.load(password)` on API 26–34.
- Emit one shared text-layer/locator shape usable by the single reading layout for search, contents, highlights and resume (FR-010, FR-011, FR-014, K-05).
- Run extraction off the main thread with a size/time guard; show PDF pages immediately and fill text progressively.
- Password-protected PDFs work on both paths; scanned or text-less PDFs render as image pages and say plainly that there is no searchable text (K-09).
- Acceptance tests: same output shape on API 26/34/35+; large-file guard; encrypted PDF; scanned PDF. Pages are image blocks in the same reading layout, never a second reader.

### Phase 3 · player (plan now, build in Phase 3)

**G6 · D1 Decoder selection + fallback (FR-025)** — Media3 only provides hooks; hardware/software choice is ours.
- Build `MediaCodecSelector` / `RenderersFactory` in `core/player` that classifies hardware vs platform software decoders (`c2.android.*`, `OMX.google.*` are software), lets the user pick Auto / Hardware / Software, switches while keeping position and play state, and falls back automatically on init or playback failure (`setEnableDecoderFallback(true)` plus our own fallback on first frame errors).
- On failure, name the codec and the plain-word reason on screen (K-09).

**G7 · D1 AVI extractor** — Media3's `AviExtractor` is basic: some OpenDML/2 GB+ files, MP42 fourCC, VBR MP3, dropped tracks and bad indexes break.
- Harden or wrap it in our own Apache-2.0 code inside `core/player` (or a player extractor module), guided by Phase 3 fixtures (normal, large, broken). Offer patches upstream if useful.
- Acceptance: fixtures from the format matrix play or fail with a named reason; no crash.

**G8 · D1 Container sniffing + honest failures** — misnamed or broken files can send Media3 down the wrong extractor.
- Detect the container by magic bytes (MP4/MOV, MKV/WebM, AVI, MPEG-TS, FLV, MPEG-PS) before choosing the extractor; unknown files show file name, detected type and reason (FORMATS limits, K-09).
- Acceptance: renamed files still open with the right extractor; junk files show a useful error.

**G9 · D1 Codec walls we leave open (do not fake)** — WMV/VC-1, RealVideo, MS MPEG-4 v2/v3, some DivX/Xvid; audio AC-3, E-AC-3, DTS/DTS-HD, TrueHD, ALAC, WMA; bitmap subtitles (PGS/VobSub/DVB); HDR tone mapping and software 4K/AV1 on weak phones.
- Playback stops with a plain "no decoder for this codec on this device" (or equivalent) message naming the codec; never a crash or silent black screen.
- Do not write a decoder from scratch. The sanctioned escalation is the official Media3 FFmpeg **audio** extension built LGPL, then D1 B (our own LGPL FFmpeg + JNI video renderer) — only on the owner's explicit go-ahead. Full ASS/SSA typesetting may later add libass (ISC), also only on request.

## Out of scope for this brief

- No GPL/AGPL third-party libraries (NextLib, libmpv/fork, Jellyfin's FFmpeg decoder, MuPDF are rejected on licence grounds).
- No bitmap subtitle engine, HDR tone mapping, OCR for scanned PDFs, or Mitsuki fingerprint (still undecided) without owner approval.
- No new features outside the PRD (K-02). No placeholder screens or sample data shown as real (K-08).
- No changes to the T-005 schema without a new numbered migration and test; never wipe data.
- No editing tests or `tools/check-rules.sh` to force green.

## Done means

Code in the task's folders, tests written with it, `bash tools/check-rules.sh` passes, CI is green on GitHub (never build on the phone), and anything user-facing is checked on the Antigem virtual screen. Report what changed, the proof, and what could not be tested.
