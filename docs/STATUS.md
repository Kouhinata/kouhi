# Status

Phase: 2 — in progress (T-201, T-202 done; T-203 next).
Task: none in progress.
Last green commit: c031f39 (CI run 52098292395: rules, lock, build, device 26/34/35 green).
APK: CI debug 24,248,884 bytes, sha256 42ce13a8a24dc3daa6a2ec34212fa3beffe3a0863be5ed45ffd30d3b31aedb28 (T-202 audit fix, installed APK hash verified).
Next: T-203 (EPUB).
Open problems: FR-004 deferred actions (Download, Pack, Send, Nearby) await later phases; reader controls beyond back, paper toggle and the progress strip wait for T-210..T-219; owner must set `RULES_LOCK` per `docs/05-work/RULE-LOCK.md`. CI on d8c57a0 (owner CI change) failed in `build`: licence check found no POM files in the restored Gradle cache; `.github/` is locked, so the owner must fix the workflow.

Task     : T-202 audit fix (failed reader screen names the title or provider file, PRD section 10)
Commit   : c031f39
Scenario : pass
Images   : Antigem virtual screen 610x1356, dark and light: pasted text imported as "Broken After Import"; after replacing its stored file with binary bytes the failure panel lists "Broken After Import", "This TXT file contains binary data, not readable text." and Try again; Try again on the same broken file keeps the name; after restoring the stored text, Try again opens the reader (title "Broken After Import", TXT, 100%) with both paragraphs.
Findings : No new defect found. App-copy failure uses the library title, never the random stored file name; the provider-name branch is covered by ReaderLoaderTest. Test files and app data removed; night mode restored.
Not testable: content-URI provider failure on device (needs a picked file that later fails; covered by ReaderLoaderTest.failedContentUriNamesTheProviderFileThenTitleNeverTheOpaqueId).
