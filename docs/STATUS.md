# Status

Phase: 2 — in progress (T-201, T-202, T-203 done; T-204 next).
Task: none in progress.
Last green commit: 85ae57e (CI run 52192588095: rules, lock, build, device 35 green).
APK: CI debug 24,314,420 bytes, sha256 bb95f5aa53d72389d0c2e5c975dad36810211014573e83378633b3ee172b6166 (installed APK hash verified on the Antigem virtual screen).
Next: T-204 (CBZ, CBT and image folders as image blocks).
Open problems: FR-004 deferred actions (Download, Pack, Send, Nearby) await later phases; reader controls beyond back, paper toggle and the progress strip wait for T-210..T-219; bottom navigation labels truncate at system font scale 2.0 (pre-existing, outside the T-201..T-203 folders).

Task     : T-203 EPUB
Commit   : aa5ca3d (CI green on 85ae57e)
Scenario : pass
Images   : Antigem virtual screen 610x1356. Fresh install; "T203 Whitespace Lists" opened at "EPUB, 100%": "The quick brown fox jumps."; "Intro" and "Body" separated; "trimmed" / "next line"; "A　　B" preserving U+00A0/U+3000; "日本語" collapsed across newline and across "日" + inline "本"; "日 本" keeping its space; nested list "a" level 0 and "b" level 1; "One" / "Two", "Three" / "Four" separated lines; nested "Deep" indented; table cells "A" / "B" and "C" / "D" on separate lines; caption "Cap One" / "Cap Two"; "First brave second" with italic "brave"; "See the link and 漢(かん) now." with link and ruby reading; pre block preserving "  line one\n\tline  two  ". Light theme at font scale 2.0 kept all of the above readable and unclipped. Dark theme and paper toggle/restore verified; back returned to the library.
Findings : No blocking defect in T-203. The original-text test now expects collapsed browser whitespace ("Two spaces, ... code()."); :core:documents:testDebugUnitTest and local EpubDocumentProviderTest 17/17 pass, including nested lists, loose list text, block separation in list items and table cells, collapsed span/link/ruby/anchor offsets, and table/caption whitespace. Test file removed; app data cleared; font_scale restored to 1.0 and night mode to yes.
Not testable: rotation on the fixed 610x1356 virtual display (rotation 0; orientation is T-219); loading indicator during open (loads finish before a screenshot can catch it); oversize/empty/low-storage device imports (covered by unit tests).

Task     : T-202 TXT block cap
Commit   : 54eb6d0 (CI green on 85ae57e)
Scenario : pass
Images   : Antigem virtual screen 610x1356. "T202 Big Long Lines.txt" (1,094,057 bytes, 8,245 numbered lines plus a ~13,000-character sentence line, Japanese and 😀 emoji) imported and opened at "TXT, 0%" without freeze. Scrolled through the whole file to "TXT, 100%"; end shows "Sentence 232 ... Sentence 259 keeps its words and emoji 😀 in order. LONG LINE END T-202." followed by "TAIL BIG TXT T-202". Emoji stayed intact across wrapping; no glyph split or missing tail; tapping the paper restored the header and progress strip.
Findings : No blocking defect. TxtDocumentProviderTest 20/20 pass, including blocks capped at 4,000 chars, preferred line-end then sentence-end/space/tab splits, surrogate-pair and CRLF safety, exact block concatenation with no added whitespace, and unchanged TXT whitespace. Test file removed; app data cleared.
Not testable: loading indicator during the 1 MB open (finished before a screenshot could catch it); rotation on the fixed 610x1356 virtual display.

Task     : T-201 encodings + progress cache
Commit   : 9da119b, 85ae57e (CI green on 85ae57e)
Scenario : pass
Images   : Antigem virtual screen 610x1356. Fresh library imported the T-201 fixtures. "Almost UTF8.txt" displayed "Almost UTF-8: 日本語 😀 �tail café" (valid UTF-8 kept, one bad byte as U+FFFD). Shift_JIS displayed the original Japanese text; GB18030 the original simplified Chinese; Big5 the original traditional Chinese; EUC-KR the original Korean; windows-1252 "café — “quoted” 5€ déjà vu, naïve façade." exactly. "Unknown.txt" (single 0x81 byte) showed "Could not open this title", "T201 Unknown", "This TXT file uses unrecognized text, and Kouhi cannot read that encoding." and Try again repeated the same panel instead of garbling text.
Findings : No blocking defect. TxtDocumentProviderTest 20/20 pass covering almost-valid UTF-8, all five legacy encodings against original text, short ambiguous Chinese strings, binary PNG/control rejection, and unsupported input failing with UnsupportedEncoding. DocumentTest 13/13 pass: percent values are unchanged, cumulative weights are read once per Document, and withTextLayer creates a fresh cache. tools/check-rules.sh passes. Test files removed from /sdcard/Download/KouhiT201 and /data/local/tmp; app data cleared.
Not testable: progress-cache access counts on-device (covered by the counting-list unit test); rotation on the fixed 610x1356 virtual display.
