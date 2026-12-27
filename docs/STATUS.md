# Status

Phase: 2 — in progress (T-201, T-202, T-203 done; T-204 next).
Task: none in progress.
Last green commit: 46034f2 (CI run 52183045994: rules, lock, build, device 35 green).
APK: CI debug 24,281,652 bytes, sha256 55e819cc778ed149c216f103b0d8c7d5def614f93f8912cd286e23f4944870fe (T-203 EPUB and ruby rendering, installed APK hash verified).
Next: T-204 (CBZ, CBT and image folders as image blocks).
Open problems: FR-004 deferred actions (Download, Pack, Send, Nearby) await later phases; reader controls beyond back, paper toggle and the progress strip wait for T-210..T-219.

Task     : T-203 EPUB
Commit   : 46034f2
Scenario : pass
Images   : Antigem virtual screen 610x1356. Fresh empty library and Add files sheet; Original Text.epub imported as "The Moonlight Box" / "Lin" / EPUB and opened at "EPUB, 100%": heading "Chapter 1 — Café"; "Two  spaces, italics, bold, under, struck, H2O and x2, code()."; "Entities: “quoted” & <safe>  — 😀 and literal &nbsp;."; CDATA "<raw> &nbsp; text"; quote lines; bullet and nested numbered list; pre "line one" / "  line two"; ruby "Ruby 漢(かん) done." with "かん" shown smaller after unchanged base "漢"; "Chapter 2"; "The end of the original text remains unchanged." Paper tap hid and restored header, back and progress; back returned to library. Features.epub opened as "Features Book" / "Tester": "Rich Page", "Opening line with italics and chapter two link.", table "Name\tValue A & B\t1 C\t2", caption "Numbers", "Before picture.", fallback "A & B", "After picture and table.", "Second Page", "Linked chapter text.". Large Book.epub (60 chapters x 25 paragraphs) imported about 0.7 s and opened about 1-2 s; scrolled to "EPUB, 100%" through progress 0, 15, 28, 43, 53, 68, 82, 96, 100 with no crash. Broken Book.epub showed "Could not open this title", "Broken Book", "This EPUB file is damaged or cannot be read (OEBPS/text/missing.xhtml is missing)." and Try again repeated the same panel. Protected.epub showed "1 file could not be imported", "Protected.epub: This EPUB file is protected by DRM, so it cannot be imported." and Dismiss. Light, dark and font scale 2.0 kept ruby "かん" readable and unclipped. Source hashes unchanged (Original Text.epub sha256 10090b027d46d84ad7517c760c627443aad183c146a0c26edc397089922cb372). Unit tests: :core:documents:testDebugUnitTest 91 pass (EpubDocumentProviderTest 11/11); :feature:reader:testDebugUnitTest 17 pass (ReaderTextTest 11/11); tools/check-rules.sh pass.
Findings : No blocking defect after ruby rendering; base text stays unchanged and the reading is appended as small parenthetical text. Test files removed from /sdcard/Download/KouhiT203 and /data/local/tmp; app data cleared; font_scale restored to 1.0 and night mode yes.
Not testable: rotation on the fixed 610x1356 virtual display (rotation 0; orientation is T-219); loading indicator during open (loads finish in ~1-2 s before a screenshot can catch it); oversize/empty/low-storage device imports (covered by unit tests).
