# Status

Phase: 2 — in progress (T-201, T-202, T-203 done; T-204 next).
Task: none in progress.
Last green commit: a8f8e2a (CI run 52198402572: rules, lock, build, device 35 green).
APK: CI debug 24,314,420 bytes, sha256 89eb7fb9dbbc3c1d782abfbe1ec01e68ae22dfaa07a32ded329a6e0bf00991e9 (installed APK hash verified on the Antigem virtual screen).
Next: T-204 (CBZ, CBT and image folders as image blocks).
Open problems: FR-004 deferred actions (Download, Pack, Send, Nearby) await later phases; reader controls beyond back, paper toggle and the progress strip wait for T-210..T-219; bottom navigation labels truncate at system font scale 2.0 (pre-existing, outside the T-201..T-203 folders).

Task     : T-203 EPUB
Commit   : 09563fe (CI green on a8f8e2a)
Scenario : pass
Images   : Antigem virtual screen 610x1356. Fresh install; "Reaudit CJK Punctuation.epub" opened at "EPUB, 100%": "他来了，我们走吧！好。" collapsed across both line breaks; "第 1 页结束。" collapsed across line break; Korean "대한민국은 아시아의 나라입니다." and "한국어 공백은 그대로 남습니다." kept their spaces; Japanese "日本語テスト。" collapsed across line break.
Findings : No blocking defect. EpubDocumentProviderTest passes, including fullWidthCjkPunctuationCollapsesAcrossLineBreaksButKoreanSpacesStay covering U+FF01..U+FF60 punctuation and preserved Korean spaces. Test file removed; app data cleared; font_scale restored to 1.0 and night mode to yes.
Not testable: rotation on the fixed 610x1356 virtual display (rotation 0; orientation is T-219); loading indicator during open (loads finish before a screenshot can catch it); oversize/empty/low-storage device imports (covered by unit tests).

Task     : T-202 TXT block cap
Commit   : a8f8e2a (CI green on a8f8e2a)
Scenario : pass
Images   : Antigem virtual screen 610x1356. Fresh install; "Reaudit Seam Short Lines.txt" (6,000 chars, 120 numbered short lines with no blank lines) opened at "TXT, 0%". At "TXT, 65%" the split seam was on screen: "080 SEAM-BEFORE-80 the quick brown fox jumps over" was followed directly by "081 SEAM-AFTER-81 the quick brown fox jumps over" with no blank gap and no first-line indent; lines 082+ wrapped normally, scrolling to "TXT, 100%". "Reaudit Blank Lines.txt" still showed a genuine blank line by separating "First paragraph line one. First paragraph line two." from "Second paragraph after a real blank line."
Findings : No blocking defect. ReaderBlocksSeamTest 3/3 and ReaderTextTest 12/12 pass locally: split blocks keep exact concatenation, genuine blank lines remain, continuation blocks drop first-line indent, and only one trailing display line break is removed while stored Document text stays unchanged. tools/check-rules.sh passes. Test files removed; app data cleared; font_scale restored to 1.0 and night mode to yes.
Not testable: rotation on the fixed 610x1356 virtual display; loading indicator during open (finished before screenshots).

Task     : T-201 encodings + progress cache
Commit   : f29be1e (CI green on a8f8e2a)
Scenario : pass
Images   : Antigem virtual screen 610x1356. Fresh install imported the EUC-KR fixtures. "Reaudit Korean EUC-KR.txt" opened at "TXT, 100%" with "황제의 명령을 받은 병사들이 북쪽 성문을 향해 빠르게 움직이기 시작했다."; "Reaudit Korean Fresh Lines.txt" showed fresh Korean sentences including "그날 밤 하늘에는 별이 총총히 빛나고 있었다." through "회의가 끝난 뒤" without garbling. "Reaudit Chinese GB18030.txt" displayed "中华人民共和国是世界上历史最悠久的国家之一，有着光辉灿烂的文化和光荣的革命传统。"; "Reaudit Chinese Big5.txt" displayed "中華人民共和國是世界上歷史最悠久的國家之一，有著光輝燦爛的文化和光榮的革命傳統。".
Findings : No blocking defect. TxtDocumentProviderTest passes, including ordinaryKoreanEucKrSentencesAreDetectedReliably with 7 fresh sentences and all existing encoding fixtures; additional local probes confirmed Shift_JIS and windows-1252 fixtures still decode correctly. Short 2-character Chinese collisions remain in the same ambiguous category as before. tools/check-rules.sh passes. Test files removed from /sdcard/Download/KouhiReaudit; app data cleared; font_scale restored to 1.0 and night mode to yes.
Not testable: progress-cache access counts on-device (covered by the counting-list unit test); rotation on the fixed 610x1356 virtual display.
