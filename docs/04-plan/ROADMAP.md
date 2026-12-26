# Roadmap

One phase is fully finished, including the second-AI audit, before the next.

| Phase | Content | What you can try | Status |
| --- | --- | --- | --- |
| 0 | Design and foundation | Approved mockups, empty APK from CI | [x] |
| 1 | Library and offline import | Collection in and tidy | [ ] |
| 2 | Reader | All formats, one layout | [ ] |
| 3 | Player | Local and URL video | [ ] |
| 4 | Online novels, sites, browser, feeds, OPDS | Read from the internet | [ ] |
| 5 | Manga (Mihon) | Manga from extensions | [ ] |
| 6 | Anime, movies, dramas | Watch from extensions | [ ] |
| 7 | Mitsuki | Private space | [ ] |
| 8 | Polish | Full backup, downloads, performance, rare formats | [ ] |

Basic backup and Mitsuki data separation are prepared from Phases 0 and 1.

## Task rules

- Folders in a phase file are the main folders. A task may also touch, only as far as that task needs: its tests, `settings.gradle.kts`, module build files, `gradle/libs.versions.toml`, navigation and wiring in `app/`, `docs/STATUS.md` and the phase file. No need to ask.
- Still ask first: a schema change, a new third-party library, or a change to another feature's behaviour.
- A button or field whose feature does not exist yet is left out (K-08). The task that builds the feature adds it, and its row says so.
- Screens without an approved mockup need one before code.
- Done means "Definition of done" in `AGENTS.md`.
- The Proof column is the minimum. Every acceptance criterion of the task's FRs needs its own proof.
- Tasks run in table order. If a task needs something that is not built yet, say so before starting.
- After each task, a second AI in a new session audits that task only and changes nothing. Bugs and broken FR or K rules are fixed before the next task. New ideas go to `docs/06-ideas/IDEAS.md` and do not block.
