# Technical decisions · Phase 0 (T-004)

Status: **T-004 proposal waiting on the owner.** Researched 2026-12-24 against the current stable releases.

Six decisions, two options each. The recommended option is marked **A**. Reply with one letter per decision, for example `D1 A, D2 A, D3 A, D4 A, D5 A, D6 A` ("all recommended" is enough).

Each decision names what it affects, so the pick can be checked against the PRD. After the picks, this page records the chosen option, T-004 is ticked and T-006 locks the exact versions in `gradle/libs.versions.toml`.

## Summary

| ID | Decision | Option A (recommended) | Option B | Affects |
| --- | --- | --- | --- | --- |
| D1 | Video decoder | Media3 + NextLib FFmpeg | libmpv | FR-021 to FR-025, video formats |
| D2 | PDF render and text extraction | Platform `PdfRenderer` + PdfBox-Android text fallback | MuPDF | FR-010, FR-014, PDF format |
| D3 | Dependency injection | Hilt | Koin | Every module, NFR-07 |
| D4 | applicationId | `io.github.kouhinata.kouhi` | `app.kouhi` | Install identity, signing, sharing |
| D5 | Serif fonts | Bundle Noto Serif (body, italic) + Noto Serif Display | Platform serif | FR-011, NFR-04, `TOKENS.md` |
| D6 | Minimum Android version | Keep Android 8 (API 26) | Raise to Android 10 (API 29) | NFR-05 |

---

## D1 · Video decoder

**Affects:** FR-020 to FR-025 (one player, gestures, subtitles, speed/tracks, PiP/background, hardware/software switch) and `FORMATS.md` video rows: MP4, MKV, WEBM, MOV, AVI, TS; HLS, DASH; SRT, ASS/SSA, VTT.

### Option A · Media3 1.11 + NextLib FFmpeg extension (recommended)

- **Media3 1.11.2** (Apache-2.0, released 2026-12-21) is Android's official player library. It already provides playback, HLS/DASH, track and subtitle selection, subtitle delay (FR-022), speed (FR-023), a MediaSession for background play and lock-screen controls (FR-024), PiP support, and Compose player views.
- **NextLib `io.github.anilbeesetti:nextlib-media3ext:1.11.1-0.19.0`** (GPL-3.0, stable; built against Media3 1.11.1) plugs FFmpeg into Media3:
  - FFmpeg software decoders for H.264, HEVC, VP8, VP9 and AV1 (dav1d), plus audio codecs.
  - `NextRenderersFactory` adds FFmpeg fallback, and `DecoderManager` switches hardware / software / FFmpeg while keeping the session, playlist, position and play state (FR-025).
  - libass for ASS/SSA (including embedded fonts), and PGS/VobSub/DVB image subtitles.
  - `FfmpegMediaSourceFactory` adds progressive containers such as AVI, FLV, ASF, Ogg and MPEG-TS.

**Trade-offs**

- Native size: arm64 libraries about 12.5 MB uncompressed (a third-party table measures about 4.7 MB compressed in an APK). The published AAR carries all four ABIs (24.8 MB file, 54.4 MB of native libraries uncompressed); T-006 can limit shipped ABIs to arm64-v8a (plus armeabi-v7a only if 32-bit Android 8/9 devices matter).
- Not every codec that exists in an AVI or legacy file is supported; a failed file reports the reason in plain words (already allowed by `FORMATS.md`).
- NextLib does not auto-recover from a decoder crash; Kouhi owns the fallback order (hardware → software → FFmpeg) with a bounded retry list. That is FR-025's job anyway.
- Media3's own official FFmpeg extension is audio only (its video renderer is experimental and reports every format unsupported), so NextLib is what makes "software decoder" real for video.
- GPL-3.0 copyleft. See "Licenses" below.

### Option B · libmpv

- `dev.jdtech.mpv:libmpv:1.1.0` (Nov 2026) or the maintained fork `io.github.midasvo:libmpv:1.5.1` (Dec 15 2026, same `dev.jdtech.mpv` package API). Both GPL-3.0-or-later.
- Full FFmpeg demuxing and decoding (widest codec and container reach, including unusual AVI files), the strongest ASS/SSA renderer, runtime hardware/software switch through `hwdec`, and subtitle tracks from any container.
- You render into a SurfaceView and control the player through properties.

**Trade-offs**

- Native size: arm64 libraries about 26 MB uncompressed (≈ 2× NextLib); the AAR is 51.5 MB with all four ABIs (109.4 MB of native libraries uncompressed).
- Media3's Android plumbing is gone: background playback (MediaSession, audio focus, noisy audio), PiP helpers, media buttons, playlist and track APIs, HLS/DASH/subtitle parsing, Compose integration — all of it becomes Kouhi's own code. FR-024 and FR-022 are exactly those parts.
- More lifecycle and thread ownership to get right (mpv event thread, surface attach/detach, configuration changes).

### Recommendation · A

Media3 supplies the Android playback surface Kouhi's PRD asks for, and NextLib supplies the software video decoders and libass that the official Media3 extension lacks. The footprint is about half of libmpv's and FR-025 is a documented NextLib feature. Accepted trade-offs: GPL-3.0, rare codecs fail with an explanation, and the app keeps its own bounded fallback list.

If Kouhi ever needs to be distributed without GPL obligations, the fallback inside A is plain Media3 without NextLib (Apache-2.0), which loses FFmpeg video decode and AVI support.

---

## D2 · PDF render and text extraction

**Affects:** FR-010 (PDF in the one reading layout), FR-011/FR-012 (page images in the same layout), FR-014 (contents, search, highlights, resume), the PDF rows in `FORMATS.md`, and K-05 (PDF pages are image blocks, not a second reader).

### Option A · Platform `PdfRenderer` + PdfBox-Android for text (recommended)

- **Rendering:** Android's built-in `android.graphics.pdf.PdfRenderer` (API 21+) renders pages to bitmaps. No extra library, no license, no native size.
- **Text extraction:**
  - **API 35+ (Android 15+):** the platform's rewritten `PdfRenderer` adds `Page.getTextContents()`, `Page.searchText()` and `LoadParams.setPassword()` — no third-party parser needed.
  - **API 26–34:** extract with **PdfBox-Android `com.tom-roush:pdfbox-android:2.0.27.0`** (Apache-2.0, pure Java; last release January 2023) into the same text layer the reader uses for search, contents and selection.
- Password-protected PDFs: `LoadParams.setPassword()` on API 35+; PdfBox's `PDDocument.load(..., password)` below that.

**Trade-offs**

- Two text-extraction paths (platform on 35+, PdfBox below 35) need one shared output shape and tests on both.
- PdfBox-Android has not been updated since January 2023 (based on PDFBox 2.0.27), is CPU and memory heavy on very large PDFs, and reading order on multi-column pages is imperfect.
- Scanned PDFs have no text layer in any parser; they stay image-only pages, and search says there is no text.
- PdfBox adds about 3.2 MB to the APK. Text extraction runs off the main thread with a size guard; on a huge PDF the reader shows pages immediately and fills the text layer progressively.

### Option B · MuPDF

- Artifex MuPDF renders with the highest fidelity and extracts structured text (positions, links, contents) well.
- License is **AGPL-3.0** or a paid commercial license. AGPL-3.0 requires the complete application source to be released under AGPL-compatible terms (and has a network-use clause).
- Android builds come from third parties with varying maintenance and packaging; the native library adds size, and the app must ship MuPDF's notices.

**Trade-offs**

- Best PDF quality with one code path for every Android version.
- AGPL is a stronger copyleft than GPL-3.0: it governs the whole app, not just the library, and a commercial license costs money. That is a heavy obligation for one of the many formats Kouhi reads.

### Recommendation · A

PDF page rendering is handled by Android itself, and PdfBox fills the text gap on older devices under a permissive license. On Android 15+ the platform does both. Accepted trade-offs: PdfBox's age and limits on old devices; when extraction fails or is too heavy, pages still render and the reader explains that this PDF has no searchable text.

`androidx.pdf:pdf-viewer-fragment:1.0.0-beta01` was checked and not chosen: it is view-based (does not feed the one reading layout), still beta, and requires API 31 with SDK Extension 13.

---

## D3 · Dependency injection

**Affects:** every module (`app`, `core/*`, `feature/*`), build time on GitHub CI, and NFR-07 (features added as modules). No PRD feature is named after a DI library; the pick is about reliability and speed.

### Option A · Hilt 2.61 (recommended)

- `com.google.dagger:hilt-android:2.61` with KSP 2.3.16 and `androidx.hilt:hilt-lifecycle-viewmodel-compose:1.4.0` (`hiltViewModel()` is documented for Navigation 3 `NavEntry` scoping). WorkManager and Navigation helpers are official.
- The graph is generated at compile time: a missing binding, duplicate binding or wrong scope fails the build with a named error instead of crashing on a screen.
- Fits FOLDERS.md's many small modules: each module applies the Hilt plugin and declares its bindings next to its implementations.

**Trade-offs**

- Annotation processing runs in every module that declares bindings, so clean builds on CI are slower than Koin.
- Hilt 2.61's processor only reads Kotlin metadata up to 2.4; on Kotlin 2.5.0 it fails with *"Provided Metadata instance has version 2.5.0, while maximum supported version is 2.4.0"* (Dagger issue #5415, open 2026-12-04). A public test build on 2026-12-04 passed with AGP 9.5.3 + Kotlin 2.4.21 + Hilt 2.61 + KSP 2.3.15. T-006 therefore starts on Kotlin 2.4.21 with Hilt, or applies the `kotlin-metadata-jvm:2.5.0` pin if CI proves it; move to Kotlin 2.5.x for Hilt when Dagger supports it.
- KSP1 is removed in KSP 2.3; the project uses KSP2 (already required by Room 3).

### Option B · Koin 4.2.2

- `io.insert-koin:koin-core`, `koin-android`, `koin-compose`, `koin-compose-viewmodel`, `koin-compose-viewmodel-navigation` at 4.2.2 (Apache-2.0). A Dagger bridge and a Ktor bridge exist, and Navigation 3 integration shipped in 4.2.0.
- No annotation processing for the classic DSL, so builds stay fast and light. Definitions are plain Kotlin modules.
- Compile-time graph checking exists as a separate **Koin Compiler Plugin**, not part of the core library.

**Trade-offs**

- The graph is assembled at runtime. Without the compiler plugin, a missing definition is found when the screen opens (or by a verification test), not at build time.
- Compiler plugin versions: 1.2.4 (stable) is verified up to Kotlin 2.4.20/2.4.21; Kotlin 2.5.0 needs 1.3.0-Beta1 (and that beta currently has open diagnostics issues such as KOIN-D001 on shared test modules). Koin 4.2.2's runtime is built with Kotlin 2.3.20 and runs on Kotlin 2.5.0.
- Module wiring is more manual across ~20 modules: each module exports a Koin module and the app aggregates them.

### Recommendation · A

A growing multi-module app benefits from graph errors at build time; the official Jetpack hooks for Navigation 3, Compose ViewModels and WorkManager remove glue code; and the Kotlin 2.5 friction has a known, small workaround. Accepted trade-offs: slower CI builds and staying on Kotlin 2.4.21 until Dagger's metadata support catches up. If fast builds matter more than compile-time guarantees, B is a defensible choice with the compiler plugin added when 1.3 stabilises.

---

## D4 · applicationId

**Affects:** the app's permanent identity on devices and stores. Changing it later creates a different app: installed data, signing continuity and store listing do not follow. The repo has no remote yet; the git author is `Kouhinata` (`368443628+Kouhinata@users.noreply.github.com`), so no domain is currently owned.

### Option A · `io.github.kouhinata.kouhi` (recommended)

- Reverse-DNS of an identity the owner already controls (the GitHub account `Kouhinata`), the common convention for projects without their own domain.
- Lowercase, valid Java/Kotlin package segments, unique to the owner's namespace.
- The Kotlin/Java package for source stays open if a domain appears later, but the applicationId is the permanent one.

**Trade-offs**

- Longer than the brand name; reads "GitHub" rather than "Kouhi".
- Tied to the GitHub handle staying `Kouhinata`.

### Option B · `app.kouhi`

- Shortest, brand-first, looks like the `kouhi.app` domain.
- Implies ownership of `kouhi.app`, which the owner does not currently have; the domain could be registered by someone else. Two-part IDs also risk looking like a placeholder.

**Trade-offs**

- Clean to read and type.
- No owned domain behind it, and the pick is permanent once the app is installed or published.

### Recommendation · A

Pick the ID from something the owner already controls. If a `kouhi` domain is bought before the first public release, this can be revisited before T-007/T-006 ship anything permanent — after that it is fixed.

---

## D5 · Serif fonts

**Affects:** `TOKENS.md` §3 typography (`--font-serif`, `--font-display`, roles from display XL down to caption), FR-011 (font/size settings), NFR-04 (accessibility and layout under system font scaling). `TOKENS.md` left this open for T-004.

### Option A · Bundle Noto Serif + Noto Serif Display (recommended)

- Bundle from Google Fonts (SIL Open Font License 1.1):
  - Noto Serif variable (Roman + Italic) — body and UI serif (`--font-serif`).
  - Noto Serif Display variable (Roman) — titles (`--font-display`).
- Raw font size ≈ 6.0 MB (Noto Serif Roman 1.8 MB, Italic 2.4 MB, Noto Serif Display Roman 1.8 MB); less after APK compression. A later subset (Latin first, then scripts) can shrink it without changing the design.
- Gives every device the same weights (400 body, 500 titles, 600 semibold), true italic for metadata, and the optical display cut the token table asks for. Wrapped lines and line heights stay stable across OEMs.

**Trade-offs**

- Adds ≈ 6 MB raw to the APK.
- The OFL requires shipping the license notice with the fonts; the fonts cannot be sold by themselves (bundling in the app is allowed).
- Variable font axes are set through Compose `FontVariation.Settings` (variable fonts are supported from API 26, our minimum).

### Option B · Platform serif

- `FontFamily.Serif` with no bundled files: 0 MB, zero license handling.
- Depends on the device: stock Android gives Noto Serif, older or vendor ROMs may substitute Droid Serif, Samsung/Xiaomi themes swap serifs, real italic and 500/600 weights are not guaranteed, and the display vs body distinction collapses. Line breaks drift between devices and large-title design loses its intended look.

**Trade-offs**

- Smallest APK and no font maintenance.
- The design tokens cannot promise their own typography; the owner's "one visual language" depends on each phone.

### Recommendation · A

The direction D · Impression is typography-led: display serif titles over a serif reading page. Bundling two OFL families is the only way to keep that identical everywhere. Accepted trade-off: about 6 MB raw APK size, revisitable with subsetting once real screen text is known.

---

## D6 · Minimum Android version

**Affects:** NFR-05 ("Android 8 (API 26) and up [Assumption]" — never confirmed), library floors, and which download-page Android versions are supported.

### Option A · Keep Android 8 (API 26) (recommended)

- Matches the PRD assumption as written. Media3 1.11 requires minSdk 24, PdfRenderer is API 21+, PdfBox works from API 14+, and the Compose 1.13 floor is below 26 (T-006 confirms the merged manifest).
- Android 8/8.1 devices are a small but existing group; nothing in the Phase 0 stack excludes them.
- Cost: one extra test lane on API 26 in the format matrix; legacy PDF text extraction uses PdfBox either way until API 35.

### Option B · Raise to Android 10 (API 29)

- Drops Android 8 and 9, reducing old-device testing.
- Does **not** remove the PdfBox path (platform PDF text extraction starts at API 35, not 29) and does not change storage work (Kouhi uses SAF / app storage).
- Cost: the app refuses to install on Android 8/9 phones for no functional gain in this phase.

### Recommendation · A

Keep API 26 as assumed; it is what the libraries already support and the extra testing is one small API lane. If the owner prefers a smaller support surface, API 29 is a clean second choice.

---

## Licenses

| Component | License | If Kouhi is distributed |
| --- | --- | --- |
| Media3, Room, Compose, Navigation 3, DataStore, WorkManager, Coil, Activity, Lifecycle | Apache-2.0 | Keep notices; no source obligation |
| Hilt (Dagger) | Apache-2.0 | Keep notices |
| Koin | Apache-2.0 | Keep notices |
| PdfBox-Android | Apache-2.0 | Keep notices |
| jsoup | MIT | Keep notice |
| QuickJS and bindings | MIT (QuickJS), Apache-2.0 or MIT (bindings) | Keep notice |
| Noto Serif, Noto Serif Display | SIL OFL-1.1 | Ship the license with the fonts; do not sell the fonts alone |
| NextLib (D1 A) | GPL-3.0 | Complete app source must be made available under GPL-3.0-compatible terms |
| libmpv (D1 B) | GPL-3.0-or-later | Same as above |
| MuPDF (D2 B) | AGPL-3.0 or commercial | Whole app under AGPL-compatible terms, or buy a commercial license |

Kouhi is planned as a public repository, which is compatible with GPL/AGPL. This table is a technical summary, not legal advice: if closed-source distribution is ever planned, stay on Apache-2.0 parts (pure Media3 without NextLib, platform PDF + PdfBox, Hilt/Koin, Koin or Hilt both Apache-2.0, Noto fonts).

---

## Version snapshot · researched 2026-12-24

This is research for T-004, **not a lock**. T-006 creates the Gradle version catalog from this table, checks that the GitHub runner has the needed SDK, confirms each build on CI, and only then treats the versions as locked. Pre-releases were ignored.

| Part | Version | Notes |
| --- | --- | --- |
| Kotlin | 2.5.0 (2026-12-02) | Latest stable; 2.5.20-Beta1 exists. With Hilt 2.61 start on 2.4.21 or pin `kotlin-metadata-jvm:2.5.0` (D3) |
| KSP | 2.3.16 | KSP2 only; KSP1 removed in 2.3 |
| Android Gradle Plugin | 9.5.3 | Needs Gradle ≥ 9.6.0, JDK 17+ (CI uses Java 21), max API 37 |
| Gradle | 9.9.4 (2026-12-10) | Wrapper version |
| compileSdk / targetSdk / minSdk | 37.1 / 37 / 26 | `compileSdk { version = release(37) { minorApiLevel = 1 } }`; targetSdk 37 is above Play's API 36 floor (Aug 31 2026) |
| Compose BOM | 2026.12.00 | Compose 1.13.1, Material3 1.5.0; needs Kotlin 2.2+ and compileSdk 37.1 |
| Compose compiler | 2.5.0 | `org.jetbrains.kotlin.plugin.compose`, same version as Kotlin |
| Activity Compose | 1.13.1 | |
| Lifecycle | 2.11.1 | |
| Core KTX | 1.20.0 | |
| Media3 | 1.11.2 (2026-12-21) | NextLib 1.11.1-0.19.0 is built against Media3 1.11.1; T-006 pins the verified pair |
| NextLib | 1.11.1-0.19.0 | D1 A; 1.12.0-rc01-0.20.0 exists (not used) |
| libmpv | 1.1.0 / fork 1.5.1 (2026-12-15) | D1 B fallback |
| Room | 3.0.3 | `androidx.room3` runtime, compiler and Gradle plugin; 3.1.0-rc01 exists (not used) |
| DataStore | 1.3.0 | |
| Navigation 3 | 1.2.2 | `navigation3-runtime`, `navigation3-ui`; 1.3.0-alpha07 exists (not used). Navigation Compose 2.10.2 is the older alternative |
| WorkManager | 2.12.0 | |
| Coil | 3.7.0 | |
| Kotlinx Coroutines | 1.11.0 | 1.12.0-rc01 exists (not used) |
| Kotlinx Serialization JSON | 1.13.0 | |
| OkHttp | 5.5.1 | Network layer (HTTP, cookies); library choice, not an owner decision |
| jsoup | 1.24.1 | HTML |
| QuickJS binding | `io.github.dokar3:quickjs-kt-android` 1.1.4 (Apache-2.0, 2026-12-18) | Candidate; alternative `wang.harlon:quickjs-kmp-android` 0.2.0 (MIT, ES2025). T-006 verifies the binding on device |
| Hilt | 2.61 + `hilt-lifecycle-viewmodel-compose` 1.4.0 | D3 A; KSP 2.3.16 |
| Koin | 4.2.2 | D3 B; Compiler Plugin 1.2.4 stable (up to Kotlin 2.4.21), 1.3.0-Beta1 for Kotlin 2.5.0 |
| PdfBox-Android | 2.0.27.0 (Jan 2023) | D2 A; Apache-2.0; `androidx.pdf:pdf-viewer-fragment` 1.0.0-beta01 not used |

Sources checked on 2026-12-24: Google Maven and Maven Central metadata (version lists, POM licenses, AAR contents), Kotlin 2.5.0 release notes, Dagger 2.61 release notes and issue #5415, Koin 4.2.2 / compiler plugin 1.2.4 / 1.3.0-Beta1 notes, Media3 release page, NextLib and libmpv project pages, Android PDF framework docs, Google Play target API requirement page, Google Fonts Noto Serif files.
