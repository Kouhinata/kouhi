# Technical decisions · Phase 0 (T-004)

Status: **decided by the owner 2026-12-24 — option A for D1–D6, choice kept open.** Researched 2026-12-24 against the current stable releases. Updated 2026-12-24 under the owner's licence rule.

Owner rule (2026-12-24): **no GPL, no AGPL — not directly, not transitively.** The options below use permissive licences (Apache-2.0, MIT, OFL), with one flagged exception: D1 option B builds LGPL FFmpeg, which is weak copyleft but not GPL. Any alternative promoted later must pass the same rule. **Gaps in the chosen options are closed by Kouhi's own code** (the backlog below), not by reaching for a GPL or AGPL library.

Six decisions, two options each. The owner picked the recommended option **A** for all six on 2026-12-24 and kept the alternative **B** open as a scoped replacement if real use demands it. In the table, "Chosen" is the option in force today.

Each decision names what it affects, so the pick can be checked against the PRD. T-006 locks the exact versions in `gradle/libs.versions.toml`.

## Summary

| ID | Decision | Chosen | Option B (kept open) | When B takes over | Affects |
| --- | --- | --- | --- | --- | --- |
| D1 | Video decoder | A · Pure Media3 + platform decoders (Apache-2.0) | Media3 + our own LGPL FFmpeg video extension | Phase 3 files hit a codec wall (WMV/VC-1, DTS, AC-3 on phones without a decoder) | FR-021 to FR-025, video formats |
| D2 | PDF render and text extraction | A · Platform `PdfRenderer` + PdfBox-Android text fallback | PdfBox-Android for both render and text | The platform/PdfBox text split proves unreliable | FR-010, FR-014, PDF format |
| D3 | Dependency injection | A · Hilt | Koin | Hilt's Kotlin 2.5 metadata friction costs more than it saves | Every module, NFR-07 |
| D4 | applicationId | A · `io.github.kouhinata.kouhi` | `app.kouhi` | Owner buys a `kouhi` domain before first install or publish | Install identity, signing, sharing |
| D5 | Serif fonts | A · Bundle Noto Serif (body, italic) + Noto Serif Display | Platform serif | About 6 MB raw APK size becomes a problem | FR-011, NFR-04, `TOKENS.md` |
| D6 | Minimum Android version | A · Keep Android 8 (API 26) | Raise to Android 10 (API 29) | Old-device testing outweighs the extra reach | NFR-05 |

---

## D1 · Video decoder

**Affects:** FR-020 to FR-025 (one player, gestures, subtitles, speed/tracks, PiP/background, hardware/software switch) and `FORMATS.md` video rows: MP4, MKV, WEBM, MOV, AVI, TS; HLS, DASH; SRT, ASS/SSA, VTT.

**Licence rule applied:** the two strongest software-decoder libraries, NextLib (GPL-3.0) and libmpv (GPL-3.0-or-later), are out, and so is Jellyfin's prebuilt Media3 FFmpeg decoder (GPL-3.0). Both options below are GPL-free.

### Option A · Pure Media3 1.11.2 + platform decoders (chosen)

- **Media3 1.11.2** (Apache-2.0, released 2026-12-21) is Android's official player library. It provides playback, HLS/DASH (`media3-exoplayer-hls`, `media3-exoplayer-dash`), track and subtitle selection, subtitle delay (FR-022), speed (FR-023), a MediaSession for background play and lock-screen controls (FR-024), PiP support, and Compose player views.
- **Containers:** Media3's own extractors cover every video container in `FORMATS.md`: MP4/MOV (`Mp4Extractor`), MKV/WebM (`MatroskaExtractor`), MPEG-TS (`TsExtractor`), AVI (`AviExtractor`), plus FLV, MPEG-PS and Ogg. Media3's AVI support is basic; if real files in Phase 3 expose gaps, Kouhi improves the extractor in its own Apache-2.0 code.
- **Decoders:** every sample goes through Android's `MediaCodec`, which uses the device's hardware decoder and can fall back to the platform's built-in software decoders (`c2.android.*` on Android 10+, `OMX.google.*` on Android 8–9). Android 10+ ships software decoders for common codecs such as H.264, HEVC, MPEG-2/4, VP8/VP9 and AV1, plus AAC, MP3, Vorbis, Opus, FLAC and PCM. On Android 8–9 the set depends on the OEM build.
- **FR-025 in pure Media3:** a custom `MediaCodecSelector` / `RenderersFactory` tells hardware decoders from software ones and lets the player switch while keeping position and play state; `DefaultRenderersFactory.setEnableDecoderFallback(true)` retries another decoder automatically on failure. When the device has no decoder for a codec, the player names the codec and the reason in plain words (K-09).

**Trade-offs**

- No native libraries at all: smallest APK, no FFmpeg build, no licence duties beyond Apache-2.0 notices.
- Software mode is only as good as the platform decoder. HEVC, HDR and high-bitrate 4K rely on hardware; codecs outside Android's compatibility list (e.g. WMV/VC-1, RealVideo, DTS) will show a clear "no decoder on this device" reason rather than play in software.
- ASS/SSA styling is Media3's parser, not full libass typesetting.

### Option B · Media3 + our own LGPL FFmpeg video extension (built in CI)

- FFmpeg is **LGPL-2.1-or-later** when compiled without `--enable-gpl`, `--enable-nonfree` or GPL parts (no x264/x265); dav1d (BSD) can supply AV1. LGPL is not GPL, but it is weak copyleft: ship FFmpeg notices and source, keep the `.so` separate so it can be replaced.
- Not available off the shelf: Google ships the Media3 FFmpeg extension only as source (built with the NDK), and its video renderer `ExperimentalFfmpegVideoRenderer` is an empty stub that reports every format unsupported (verified on the Media3 1.11 branch, issue #2791). Jellyfin's ready artifact is GPL-3.0. So Kouhi would write the JNI/video renderer itself (community projects have done it) and cross-compile FFmpeg for our ABIs in GitHub CI.
- **What it buys:** true software decoding for everything FFmpeg decodes — WMV/VC-1, RealVideo, DV, older MPEG-4 variants, DTS/TrueHD audio — on every device.

**Trade-offs**

- Real C/NDK engineering, an FFmpeg source download and cross-compile in CI, and a new library size of several MB per ABI.
- LGPL duties: notices, FFmpeg source and build scripts, replaceable `.so`; every FFmpeg bump is maintenance.
- More crash surface (JNI in the playback path). Still no libass typesetting unless libass (ISC) is added separately.

### Decision · A (chosen 2026-12-24; B kept open)

Pure Media3 is the best GPL-free fit for Kouhi's player: it is the Android-native playback surface the PRD describes, it covers all six listed containers, and Android's platform decoders cover the mainstream codecs while FR-025's contract ("plays or the reason shows") stays honest. Where the platform is lacking, we improve our own Apache-2.0 code: AVI extractor gaps, hardware↔software switching, decoder fallback and detailed errors. If Phase 3 format tests hit a painful codec wall (say, a pile of WMV files), Option B is the scoped upgrade — still without GPL.

### What D1 A lacks · build ourselves or leave

| Gap with D1 A | What happens | Verdict |
| --- | --- | --- |
| Video codecs Android has no decoder for (WMV/VC-1, RealVideo, MS MPEG-4 v2/v3, some DivX/Xvid files on some phones) | Platform cannot decode; no extractor work fixes it | **Leave.** Playback stops with a plain "no decoder for this codec on this device" message (K-09). Trigger for D1 B: real Phase 3 files that need it |
| Audio codecs phones often lack (AC-3, E-AC-3, DTS/DTS-HD, TrueHD, ALAC, WMA) | Decoder exists only on some OEM builds; TrueHD almost nowhere; common in AVI and 5.1 HLS | **Leave** in D1 A. Cheapest upgrade is the official Media3 FFmpeg **audio** extension only (LGPL, no JNI renderer to write) |
| AVI container gaps | `AviExtractor` is basic: some OpenDML/2 GB+ files, MP42 fourCC, VBR MP3, dropped tracks, bad indexes | **Build ourselves:** harden/wrap the extractor in Apache-2.0 code, guided by Phase 3 fixtures, patches offered upstream |
| ASS/SSA typesetting | `SsaParser` does basic styles, colours, italics, margins and positioning; no karaoke, drawings, animations or embedded fonts | **Leave.** FR-022 (delay, size, position) works. libass (ISC, GPL-free) stays an optional later add-on if fansub files demand full typesetting |
| Bitmap subtitles (PGS, VobSub, DVB) | Not parsed by Media3 text pipeline; not in `FORMATS.md` | **Leave** |
| HDR, 10-bit, high-bitrate 4K, AV1 | Hardware-dependent; no tone mapping on SDR screens; software AV1 is slow on old phones | **Leave:** hardware first, platform software fallback, honest reason (FR-025) |
| Hardware↔software decoder choice (FR-025) | Media3 provides hooks only | **Build ourselves:** `MediaCodecSelector`/`RenderersFactory` that labels hardware vs software, switches keeping position, falls back automatically, names the codec on failure |
| Misnamed or broken files | Extractor may pick the wrong path or throw | **Build ourselves:** sniff the container by magic bytes, explain the failure (K-09) |

No video decoder is written from scratch. Everything "built ourselves" is player wiring and a container extractor; the decoder set is whatever Android's `MediaCodec` offers.

---

## D2 · PDF render and text extraction

**Affects:** FR-010 (PDF in the one reading layout), FR-011/FR-012 (page images in the same layout), FR-014 (contents, search, highlights, resume), the PDF rows in `FORMATS.md`, and K-05 (PDF pages are image blocks, not a second reader).

**Licence rule applied:** MuPDF (AGPL-3.0 unless a commercial licence is bought) is out. Both options below are Apache-2.0.

### Option A · Platform `PdfRenderer` + PdfBox-Android for text (chosen)

- **Rendering:** Android's built-in `android.graphics.pdf.PdfRenderer` (API 21+) renders pages to bitmaps. No extra library, no licence, no native size; the platform renderer is the system PDF engine.
- **Text extraction:**
  - **API 35+ (Android 15+):** the rewritten platform `PdfRenderer` adds `Page.getTextContents()`, `Page.searchText()` and `LoadParams.setPassword()` — no third-party parser needed.
  - **API 26–34:** extract with **PdfBox-Android `com.tom-roush:pdfbox-android:2.0.27.0`** (Apache-2.0, pure Java; last release January 2023) into the same text layer the reader uses for search, contents and selection.
- Password-protected PDFs: `LoadParams.setPassword()` on API 35+; PdfBox's `PDDocument.load(..., password)` below that.

**Trade-offs**

- Two text-extraction paths (platform on 35+, PdfBox below 35) need one shared output shape and tests on both.
- PdfBox-Android has not been updated since January 2023 (based on PDFBox 2.0.27), is CPU and memory heavy on very large PDFs, and reading order on multi-column pages is imperfect.
- Scanned PDFs have no text layer in any parser; they stay image-only pages and search says there is no text.
- PdfBox adds about 3.2 MB to the APK. Text extraction runs off the main thread with a size guard; on a huge PDF the reader shows pages immediately and fills the text layer progressively.

### Option B · PdfBox-Android for both rendering and text (Apache-2.0)

- One pure-Java path for every Android version: PDFBox parses the PDF, extracts text and renders pages through its `PDFRenderer` into the bitmaps the reading layout already accepts.
- Zero licence concerns, no platform-version split for text, identical behaviour on every device.

**Trade-offs**

- Software page rendering is slow and memory-heavy (dense pages can take hundreds of milliseconds to seconds) and its renderer is older than the platform engine; big pages need strict size guards.
- The only parser is still the unmaintained 2023 build; a PDF it cannot parse fails on every Android version instead of falling back to the platform.
- Offers nothing Option A doesn't already do, except removing the platform/PdfBox split.

### Decision · A (chosen 2026-12-24; B kept open)

Page rendering is handled by Android itself, and PdfBox fills the text gap on older devices under a permissive licence. On Android 15+ the platform does both. Accepted trade-offs: PdfBox's age and limits on old devices; when extraction fails or is too heavy, pages still render and the reader explains that this PDF has no searchable text.

`androidx.pdf:pdf-viewer-fragment:1.0.0-beta01` was checked and not chosen: it is view-based (does not feed the one reading layout), still beta, and requires API 31 with SDK Extension 13.

---

## D3 · Dependency injection

**Affects:** every module (`app`, `core/*`, `feature/*`), build time on GitHub CI, and NFR-07 (features added as modules). Both options are Apache-2.0.

### Option A · Hilt 2.61 (chosen)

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

### Decision · A (chosen 2026-12-24; B kept open)

A growing multi-module app benefits from graph errors at build time; the official Jetpack hooks for Navigation 3, Compose ViewModels and WorkManager remove glue code; and the Kotlin 2.5 friction has a known, small workaround. Accepted trade-offs: slower CI builds and staying on Kotlin 2.4.21 until Dagger's metadata support catches up. If fast builds matter more than compile-time guarantees, B is a defensible choice with the compiler plugin added when 1.3 stabilises.

---

## D4 · applicationId

**Affects:** the app's permanent identity on devices and stores. Changing it later creates a different app: installed data, signing continuity and store listing do not follow. The repo has no remote yet; the git author is `Kouhinata` (`368443628+Kouhinata@users.noreply.github.com`), so no domain is currently owned.

### Option A · `io.github.kouhinata.kouhi` (chosen)

- Reverse-DNS of an identity the owner already controls (the git author name `Kouhinata`), the common convention for projects without their own domain.
- Lowercase, valid Java/Kotlin package segments, unique to the owner's namespace.
- The Kotlin/Java package for source stays open if a domain appears later, but the applicationId is the permanent one.

**Trade-offs**

- Longer than the brand name; reads "GitHub" rather than "Kouhi".
- Tied to the owner keeping that name as the GitHub identity.

### Option B · `app.kouhi`

- Shortest, brand-first, looks like the `kouhi.app` domain.
- Implies ownership of `kouhi.app`, which the owner does not currently have; the domain could be registered by someone else. Two-part IDs also risk looking like a placeholder.

**Trade-offs**

- Clean to read and type.
- No owned domain behind it, and the pick is permanent once the app is installed or published.

### Decision · A (chosen 2026-12-24; B kept open)

Pick the ID from something the owner already controls. If a `kouhi` domain is bought before the first public release, this can be revisited before T-007/T-006 ship anything permanent — after that it is fixed.

---

## D5 · Serif fonts

**Affects:** `TOKENS.md` §3 typography (`--font-serif`, `--font-display`, roles from display XL down to caption), FR-011 (font/size settings), NFR-04 (accessibility and layout under system font scaling). `TOKENS.md` left this open for T-004.

### Option A · Bundle Noto Serif + Noto Serif Display (chosen)

- Bundle from Google Fonts (SIL Open Font License 1.1 — a font licence, not GPL):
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

### Decision · A (chosen 2026-12-24; B kept open)

The direction D · Impression is typography-led: display serif titles over a serif reading page. Bundling two OFL families is the only way to keep that identical everywhere. Accepted trade-off: about 6 MB raw APK size, revisitable with subsetting once real screen text is known.

---

## D6 · Minimum Android version

**Affects:** NFR-05 ("Android 8 (API 26) and up [Assumption]" — never confirmed), library floors, and which download-page Android versions are supported.

### Option A · Keep Android 8 (API 26) (chosen)

- Matches the PRD assumption as written. Media3 1.11 requires minSdk 24, PdfRenderer is API 21+, PdfBox works from API 14+, and Compose 1.13's floor is below 26 (T-006 confirms the merged manifest).
- Android 8/8.1 devices are a small but existing group; nothing in the Phase 0 stack excludes them.
- Cost: one extra test lane on API 26 in the format matrix; legacy PDF text extraction uses PdfBox either way until API 35.

### Option B · Raise to Android 10 (API 29)

- Drops Android 8 and 9, reducing old-device testing.
- Does **not** remove the PdfBox path (platform PDF text extraction starts at API 35, not 29) and does not change storage work (Kouhi uses SAF / app storage).
- Cost: the app refuses to install on Android 8/9 phones for no functional gain in this phase.

### Decision · A (chosen 2026-12-24; B kept open)

Keep API 26 as assumed; it is what the libraries already support and the extra testing is one small API lane. If the owner prefers a smaller support surface, API 29 is a clean second choice.

---

## EPUB whitespace · owner decision (2026-12-28)

**Affects:** EPUB text blocks, table cells and captions (T-203 audit fix); TXT stays exact.

Outside `<pre>`, EPUB text collapses whitespace like a browser:

- Runs of spaces, tabs, CR, LF and FF become one space; collapsible whitespace is trimmed at block start and end and around `<br>`.
- U+00A0 (no-break space) and U+3000 (ideographic space) stay unchanged and are not trimmed.
- A source line break between two Japanese or Chinese characters is removed instead of becoming a space.
- `<pre>` stays exact; TXT stays exact.
- Spans, links, ruby spans and anchors use offsets into the collapsed text; table cells and captions follow the same rule.

---

## Gap closure backlog · what Kouhi builds itself

Owner request (2026-12-24): with option A chosen, close its loopholes with Kouhi's own code (Apache-2.0 unless noted) instead of adding a GPL/AGPL dependency. This is the hand-off list; each item lands in the phase or task named in the last column.

| Decision | What is lacking in A | Kouhi builds itself | Lands in |
| --- | --- | --- | --- |
| D1 A | Codecs, containers and subtitles listed in "What D1 A lacks" above | Hardware/software decoder selector and factory with fallback and named failure (FR-025, K-09); hardened AVI extractor; magic-byte container sniffing; optional libass (ISC) later for full ASS typesetting | Phase 3 |
| D2 A | Two text paths (platform on API 35+, PdfBox below); PdfBox is from 2023, memory-heavy, imperfect reading order | One PDF text-extractor interface with platform and PdfBox backends, shared locator shape, size/time guard, progressive text fill, password path, plain "no searchable text" state (FR-014, K-09) | Phase 2 |
| D3 A | Hilt 2.61 processor rejects Kotlin 2.5 metadata (Dagger #5415); slower clean builds; per-module wiring | Shared build convention applying Hilt + KSP; start on Kotlin 2.4.21 and verify the `kotlin-metadata-jvm:2.5.0` pin on CI; move to Kotlin 2.5 when Dagger supports it | T-006 |
| D4 A | Long ID, tied to the GitHub identity; permanent after first install | Keep the `Kouhinata` GitHub account; revisit only if a `kouhi` domain is bought before the first install — no code needed | T-006 / T-007 |
| D5 A | ≈6 MB raw APK size, OFL notice duty, variable font axes | Font subsetting pipeline (Latin first, scripts later), OFL notice shipped in the APK, Compose `FontVariation` loading for weights and italic with a fallback test | T-006 |
| D6 A | Extra API 26 test lane; OEM decoder differences on Android 8–9 | API 26 CI and test lane; decoder capability probe with an honest reason per device (FR-025); shared PDF fallback path on 26–34 | T-006 / Phase 3 |

---

## Licenses

Owner rule (2026-12-24): no GPL, no AGPL.

| Component | License | Duty |
| --- | --- | --- |
| Media3, Room, Compose, Navigation 3, DataStore, WorkManager, Coil, Activity, Lifecycle, Hilt, Koin, PdfBox-Android, AndroidX | Apache-2.0 | Keep notices |
| jsoup | MIT | Keep notice |
| Bouncy Castle (pulled in by PdfBox-Android) | Bouncy Castle Licence (MIT style) | Keep notice |
| QuickJS (MIT) and bindings (Apache-2.0 or MIT) | MIT / Apache-2.0 | Keep notices |
| Noto Serif, Noto Serif Display (D5 A) | SIL OFL-1.1 | Ship the license with the fonts; do not sell the fonts alone |
| FFmpeg, only if D1 = B and built by us | LGPL-2.1-or-later (no `--enable-gpl`, no GPL parts) | Notices, FFmpeg source and build scripts, keep the `.so` replaceable; weak copyleft, not GPL |

Rejected on licence grounds (do not add): NextLib (GPL-3.0), libmpv and its fork (GPL-3.0-or-later), Jellyfin `media3-ffmpeg-decoder` (GPL-3.0), MuPDF (AGPL-3.0 or paid commercial). This table is a technical summary, not legal advice.

---

## Version snapshot · researched 2026-12-24

This is research for T-004, **not a lock**. T-006 creates the Gradle version catalog from this table, checks that the GitHub runner has the needed SDK, confirms each build on CI, and only then treats the versions as locked. Pre-releases were ignored.

| Part | Version | License | Notes |
| --- | --- | --- | --- |
| Kotlin | 2.5.0 (2026-12-02) | Apache-2.0 | Latest stable; 2.5.20-Beta1 exists. With Hilt 2.61 start on 2.4.21 or pin `kotlin-metadata-jvm:2.5.0` (D3) |
| KSP | 2.3.16 | Apache-2.0 | KSP2 only; KSP1 removed in 2.3 |
| Android Gradle Plugin | 9.5.3 | Apache-2.0 | Needs Gradle ≥ 9.6.0, JDK 17+ (CI uses Java 21), max API 37 |
| Gradle | 9.9.4 (2026-12-10) | Apache-2.0 | Wrapper version |
| compileSdk / targetSdk / minSdk | 37.1 / 37 / 26 | - | `compileSdk { version = release(37) { minorApiLevel = 1 } }`; targetSdk 37 is above Play's API 36 floor (Aug 31 2026) |
| Compose BOM | 2026.12.00 | Apache-2.0 | Compose 1.13.1, Material3 1.5.0; needs Kotlin 2.2+ and compileSdk 37.1 |
| Compose compiler | 2.5.0 | Apache-2.0 | `org.jetbrains.kotlin.plugin.compose`, same version as Kotlin |
| Activity Compose | 1.13.1 | Apache-2.0 | |
| Lifecycle | 2.11.1 | Apache-2.0 | |
| Core KTX | 1.20.0 | Apache-2.0 | |
| Media3 | 1.11.2 (2026-12-21) | Apache-2.0 | D1 A: `media3-exoplayer`, `media3-exoplayer-hls`, `media3-exoplayer-dash`, `media3-session`, `media3-ui`, `media3-ui-compose`; extractors include MP4/MOV, MKV/WebM, TS, AVI, FLV, PS |
| FFmpeg (only if D1 B) | LGPL-2.1+ build compiled in CI | LGPL-2.1+ | Not on Maven; pinned source tarball, no `--enable-gpl`; Media3 1.11's video renderer is an empty stub and must be implemented |
| Room | 3.0.3 | Apache-2.0 | `androidx.room3` runtime, compiler and Gradle plugin; 3.1.0-rc01 exists (not used) |
| DataStore | 1.3.0 | Apache-2.0 | |
| Navigation 3 | 1.2.2 | Apache-2.0 | `navigation3-runtime`, `navigation3-ui`; 1.3.0-alpha07 exists (not used). Navigation Compose 2.10.2 is the older alternative |
| WorkManager | 2.12.0 | Apache-2.0 | |
| Coil | 3.7.0 | Apache-2.0 | |
| Kotlinx Coroutines | 1.11.0 | Apache-2.0 | 1.12.0-rc01 exists (not used) |
| Kotlinx Serialization JSON | 1.13.0 | Apache-2.0 | |
| OkHttp | 5.5.1 | Apache-2.0 | Network layer (HTTP, cookies); library choice, not an owner decision |
| jsoup | 1.24.1 | MIT | HTML |
| QuickJS binding | `io.github.dokar3:quickjs-kt-android` 1.1.4 (2026-12-18) | Apache-2.0 | Candidate (QuickJS itself MIT); alternative `wang.harlon:quickjs-kmp-android` 0.2.0 (MIT, ES2025). T-006 verifies the binding on device |
| Hilt | 2.61 + `hilt-lifecycle-viewmodel-compose` 1.4.0 | Apache-2.0 | D3 A; KSP 2.3.16 |
| Koin | 4.2.2 | Apache-2.0 | D3 B; Compiler Plugin 1.2.4 stable (up to Kotlin 2.4.21), 1.3.0-Beta1 for Kotlin 2.5.0 |
| PdfBox-Android | 2.0.27.0 (Jan 2023) | Apache-2.0 | D2 A (text below API 35) and D2 B (render + text); `androidx.pdf:pdf-viewer-fragment` 1.0.0-beta01 not used (view-based, API 31+) |

Sources checked on 2026-12-24: Google Maven and Maven Central metadata (version lists, POM licenses), Kotlin 2.5.0 release notes, Dagger 2.61 release notes and issue #5415, Koin 4.2.2 / compiler plugin 1.2.4 / 1.3.0-Beta1 notes, Media3 release page, supported-formats page and extractor/FFmpeg extension source (Media3 1.11 branch, `ExperimentalFfmpegVideoRenderer` stub, issue #2791), Android PDF framework docs, Google Play target API requirement page, Google Fonts Noto Serif files.
