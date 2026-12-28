# Status

Phase: 2 — in progress (T-201, T-202, T-203, T-204 done; T-205 next).
Task: none in progress.
Last green commit: 56af665 (CI run 52250752400: rules, lock, build, device 35 green).
APK: CI debug 24,348,476 bytes, sha256 1cc45062241c3ce27304d504c364940bfbd3ea0f9095981533a0d1c0dd490e77 (installed APK hash verified on the Antigem virtual screen).
Next: T-205 (PDF).
Open problems: FR-004 deferred actions (Download, Pack, Send, Nearby) await later phases; reader controls beyond back, paper toggle and the progress strip wait for T-210..T-219; bottom navigation labels truncate at system font scale 2.0 (pre-existing, outside the T-201..T-204 folders); library row metadata labels truncate at system font scale 2.0 (for example Comic and FOLDER) in shared core/design KouhiLibraryRow, outside the T-204 folders.

Task     : T-204 CBZ, CBT and image folders
Commit   : 56af665 (CI green on 56af665, run 52250752400)
Scenario : pass
Images   : Antigem virtual screen 610x1356. Fresh install. SideBySide.cbz (Comic/CBZ), SideBySide.cbt (Comic/CBT) and the read-in-place Same Pages image folder (Comic/FOLDER) each rendered SAME PAGE 1, SAME PAGE 2, SAME PAGE 10 in order in the same reading layout, with page names page1/page2/page10 and 0% to 100% progress. Same Pages imported read in place left files/imports untouched and details showed Format FOLDER, Size 72.1 KB, Location Download/KouhiT204/ImageFolders/Same Pages; unchecking Read in place packed Cafe Comic into Kouhi's own storage as CBZ and details showed Format CBZ, Location Inside Kouhi. SeriesDrop read in place produced seven titles with group chip Series A 2, chapter 2 and chapter 1 labelled Series A, and Solo Comic ungrouped. Re-importing Same Pages opened the duplicate sheet with Skip and Update; Skip kept the library and Update completed. Deleting copied Cafe Comic removed the title and its saved copy only. Illustrated.epub showed the Illustrated Chapter heading, the embedded Red lantern image and the text after it. Broken Comic.cbz showed 1.png, the fallback "Could not show 2.png: Android cannot draw this picture." and 3.png; Broken Archive.cbz left the library unchanged and showed the "1 file could not be imported" notice. Tall Comic.cbz drew its 600x6000 middle page as seamless slices (BAND 6 at y=3000 through BAND 7 at y=3500 across the 2048 and 4096 seams); Large CBZ.cbz opened and scrolled all 80 pages from page1.jpg to page80.jpg at 0% to 100%. Temporarily renaming the read-in-place folder showed "Could not open this title" with "This file could not be found" and Try again recovered after the folder was restored. Light and dark themes were checked on the library, reader, Add sheet and Import folder sheet. At font scale 2.0 the Import folder footer clipped "Choose folder" to "Choose"; after the fix it stacks full width with both labels whole and Choose folder opens the picker, while font scale 1.0 stays side by side.
Findings : No blocking defect. Fixed the Import folder footer clipping at font scale 2.0 in FolderSheets.kt by stacking Cancel and Choose folder full width from 1.5x (commit 56af665), then re-tested on the CI APK at 2.0 and 1.0. Shared KouhiLibraryRow metadata truncation at 2.0 remains outside the task folders (noted in open problems). tools/check-rules.sh passes. Test fixture folder /sdcard/Download/KouhiT204 removed; app data cleared; font_scale restored to 1.0 and night mode to yes.
Not testable: rotation on the fixed 610x1356 virtual display (orientation is T-219); loading indicator during open (open finished before screenshots); CBR and CB7 (deferred to T-209).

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
