# Status

Phase: 2 — in progress (T-201 done; T-202 audit fix awaiting CI and Antigem; T-203 next).
Task: T-202 audit fix (failed reader screen names the title or provider file, PRD section 10). Not verified: CI build and Antigem. Local JVM run of ReaderLoaderTest only (11 passed). The evidence below is for the build before this fix.
Last green commit: 7f5cdc4 (CI run 52089674562: rules, lock, build, device 26/34/35 green).
APK: CI debug 24,248,884 bytes, sha256 1651a739c2b215d2b93e0163127362e9aaa7331eba50b8a6bf36d2e426e9b164 (required proof, installed APK hash verified).
Next: T-203 (EPUB).
Open problems: FR-004 deferred actions (Download, Pack, Send, Nearby) await later phases; reader controls beyond back, paper toggle and the progress strip wait for T-210..T-219; owner must set `RULES_LOCK` per `docs/05-work/RULE-LOCK.md`.

Task     : T-202 Reading layout + TXT (FR-010)
Commit   : 7f5cdc4
Scenario : pass
Images   : Antigem virtual screen 610x1356 in dark and light: empty library; reader at 0%, 30% and 100% with cream paper, ribbon, runhead, indented prose and dock; controls hidden and restored by paper tap; Select mode at 0, 1, 2 and 5 selected with Open enabled only for one and Details only for one; Details sheet Open; error panels for unsupported EPUB, missing file with Try again recovery, binary TXT and empty TXT; large font 2.0 reader, Select and Details; long title ellipsis in header and runhead.
Findings : No new defect found in this pass. Library row, Select Open, Details Open, header back (selection kept), Try again after restoring the file, paper tap toggles controls while dock taps do not; dock uses theme `gradients.panel` and stays legible in light and dark; large font reflows without clipping; long titles ellipsize; test files and app data removed from the device.
Not testable: landscape rotation (AntiGem virtual display has one fixed 610x1356 mode and ignores system rotation; layout uses fillMaxSize/weight only); loading state too brief to capture in a screenshot (covered by unit tests).
