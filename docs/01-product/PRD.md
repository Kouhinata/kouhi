# Kouhi PRD

## 1. Document summary

| Item | Value |
| --- | --- |
| Product | Kouhi |
| Document version | 1.0 |
| Date | 2026-12-24 |
| Owner | Oundayou |
| Status | Approved by owner 2026-12-24; FR-007, FR-008, FR-054 to FR-056 and FR-060 to FR-086 added by owner request 2026-12-26 |
| Platform | Android |

## 2. Background and problem

- Reading and watching are spread over many apps, each with its own look and controls.
- Online sources and offline files are separate.
- AI-built work needs rules, order and proof so it does not break them or waste effort.

## 3. Goals

| ID | Goal | Measured by |
| --- | --- | --- |
| G1 | One app for reading and watching | FR-010, FR-020; M1 |
| G2 | Same reading experience for every format and source | FR-010 to FR-015, FR-060 to FR-086; M2 |
| G3 | Same watching experience for every source | FR-020 to FR-025; M3 |
| G4 | Sources added through plugins and own sites | FR-030 to FR-039; M4 |
| G5 | Adult content separated and hidden | FR-040 to FR-043; M5 |
| G6 | Easy to add new features | NFR-07; M6 |

## 4. Non-goals

- iOS, desktop and web.
- Opening DRM-protected files.
- Hosting content on our own servers.
- Bundling content sources; the user adds them.
- Imitating another app's look.

## 5. Target users

Primary user: the owner [Assumption: may be shared with others later].

- Reads light novels, web novels and comics; large local collection.
- Watches anime, donghua, movies, dramas.
- Uses a phone, often one-handed.
- Pain points: switching apps, inconsistent UI, too little information.

## 6. User stories

**Library**
- US-01: As a user, I want to import a file or a folder, so my collection is in at once.
- US-02: I want groups, tags and status, so the collection stays tidy.

**Reading**
- US-03: I want every format to open in the same layout, so I learn it once.
- US-04: I want to resume where I stopped.

**Watching**
- US-05: I want to set brightness, volume and position with gestures.
- US-06: I want external subtitles and to shift them when out of sync.

**Sources**
- US-07: I want to install plugins from a repo.
- US-08: I want to add my own site or open it in a browser.

**Mitsuki**
- US-09: I want a hidden space that leaves no trace in the main app.

## 7. Scope and priority

| Priority | Content |
| --- | --- |
| Must | Library, file/folder import, all Moon+ Reader Pro reading features (FR-060 to FR-077), read aloud (FR-080 to FR-086), reading layout, watching layout, LNReader and Mihon plugins, Mitsuki, backup/restore |
| Should | Anime/movie plugins, own sites, browser, pasted text, feeds, OPDS catalogs, offline downloads |
| Could | Trackers, own plugin repo |
| Won't (for now) | iOS, desktop, web |

Phases: `docs/04-plan/ROADMAP.md`. [Assumption: this priority split is a proposal]

## 8. Functional requirements

### Library

| ID | Description | Priority | Acceptance criteria |
| --- | --- | --- | --- |
| FR-001 | Import one or many files | Must | Given files are picked, When imported, Then they appear with title and cover if any; when a picked file has the same content as one already in the library, Kouhi notifies the user and offers Skip or Update; failures are listed with reasons, showing the first few and how many more when the list is long |
| FR-002 | Folder import: formats, minimum size, read in place, subfolders as groups | Must | Given a folder with subfolders, When imported as groups, Then each first-level subfolder is a group |
| FR-003 | Import pasted text | Should | Given text and title, When imported, Then it is readable and identical |
| FR-004 | Multi-select: open, group, tag, status, details, share titles, send files, pack, delete | Must | Given 2+ items, When deleting, Then a confirmation states the count and whether original files go too |
| FR-005 | Search, sort, filter | Must | Given 50+ items, When typing a title, Then results filter as you type |
| FR-006 | Item details: title, author, format, size, location, progress, source, date | Must | Given an item, When details open, Then all available information shows |
| FR-007 | Rename and delete groups, tags and statuses | Must | Given a group with items, When deleted after confirming, Then its items stay in the library without that group. Given a name already in use, When renaming to it, Then an error shows |
| FR-008 | Video files are read from their original place, never copied into the app | Must | Given a video is added, When storage is checked, Then no copy exists. Given the file was moved or deleted, When opened, Then the reason shows. Removing it from the library never deletes the file |

### Reading

| ID | Description | Priority | Acceptance criteria |
| --- | --- | --- | --- |
| FR-010 | One reading layout for all formats and sources | Must | Given EPUB, PDF, CBZ and a plugin chapter, When opened, Then frame, buttons and gestures are the same |
| FR-011 | Display settings: font, size, line spacing, margins, theme, brightness | Must | Given text, When size changes, Then the reading position does not jump |
| FR-012 | Settings that do not apply to image pages are hidden | Must | Given a comic, When settings open, Then font options are not shown |
| FR-013 | Paged and scroll modes; left-to-right and right-to-left | Must | Given manga, When right-to-left, Then page order is correct |
| FR-014 | Contents, text search, bookmarks, highlights, resume | Must | Given a closed book, When reopened, Then the position is the same |
| FR-015 | Auto scroll, read aloud, name replacement, reading ruler, blue light filter | Must | Given name replacement is on, When turned off, Then the original text returns |

### Reading: full feature set

Reference for the function list: Moon+ Reader Pro. The design is Kouhi's own (K-03).

| ID | Description | Priority | Acceptance criteria |
| --- | --- | --- | --- |
| FR-060 | Text styling: built-in and imported fonts, size, line/letter/paragraph spacing, margins, indent, trim blank space, justify, hyphenation, bold, italic, shadow, colours, edge fading | Must | Given text, When an option changes, Then it applies at once and the position stays |
| FR-061 | At least 10 themes, custom themes, background images, day/night switch | Must | Given a custom theme, When saved, Then it can be picked for any book |
| FR-062 | Turn pages by touch, swipe, volume, camera, search and back keys, and by tilting | Must | Given volume keys are on, When pressed, Then the page turns |
| FR-063 | Assign any reader action to tap zones, swipes and hardware keys | Must | Given a swipe set to bookmark, When swiped, Then a bookmark is added |
| FR-064 | Five auto-scroll modes: rolling blind, by pixel, by line, by page, and one fixed at mockup stage; speed changes live | Must | Given auto scroll, When speed changes, Then it applies without restarting |
| FR-065 | Brightness by sliding the left edge; blue light filter up to 95% | Must | Given the reader, When sliding on the edge, Then brightness and its value change |
| FR-066 | Reading ruler with 6 styles | Must | Given the ruler is on, When dragged, Then it moves and the text does not |
| FR-067 | Page turn animations with speed, colour and transparency options | Must | Given an animation, When its speed changes, Then the next turn uses it |
| FR-068 | Four screen orientations; two pages side by side in landscape | Must | Given landscape, When two-page is on, Then page order follows the reading direction |
| FR-069 | Multi-finger gestures | Must | Given a two-finger gesture with an action, When performed, Then that action runs |
| FR-070 | Choose and order the buttons on the reader bar | Must | Given a removed button, When the reader reopens, Then it stays removed |
| FR-071 | Name replacement and role reversal, per book | Must | Given two names are swapped, When turned off, Then the original text returns |
| FR-072 | Headset and Bluetooth key control | Must | Given a headset, When its button is pressed, Then the assigned action runs |
| FR-073 | Highlight, note, offline and online dictionary, translate, share, pop-up footnotes | Must | Given selected text, When the menu shows, Then each action works |
| FR-074 | PDF: highlight, annotate, handwriting, form filling, scroll lock, night mode and 6 more page themes; the original file is not overwritten | Must | Given an annotated PDF, When reopened, Then annotations show and the original file is unchanged |
| FR-075 | Reading statistics: time and speed per book | Must | Given a reading session, When statistics open, Then its time is counted |
| FR-076 | EPUB3 audio and video | Must | Given a book with audio, When play is tapped, Then it plays |
| FR-077 | Sync positions, bookmarks, highlights and notes by WebDAV or Dropbox | Must | Given two phones on one account, When one syncs, Then the other shows the same position |

On image pages, options that need text are hidden (FR-012).

### Read aloud

| ID | Description | Priority | Acceptance criteria |
| --- | --- | --- | --- |
| FR-080 | Use every speech engine and voice installed on the phone | Must | Given 2 engines, When the voice list opens, Then both appear with their voices |
| FR-081 | Kouhi's own offline neural voices, many to choose, downloaded on demand | Must | Given airplane mode and a downloaded voice, When read aloud starts, Then it speaks |
| FR-082 | Voice list: language filter, preview, speed, pitch, voice per book | Must | Given a voice, When preview is tapped, Then a sample plays |
| FR-083 | Highlight the spoken sentence and follow it | Must | Given read aloud runs, When a page ends, Then the page turns and it continues |
| FR-084 | Keeps reading with the screen off, with notification, headset and Bluetooth controls | Must | Given the screen is off, When pause is pressed on the headset, Then it pauses |
| FR-085 | Shake the phone to start read aloud (can be turned off) | Must | Given the option is on, When shaken, Then reading starts |
| FR-086 | Show each voice's licence and size before download | Must | Given a voice, When its details open, Then licence and size show |

### Watching

| ID | Description | Priority | Acceptance criteria |
| --- | --- | --- | --- |
| FR-020 | One player for local files, streams and plugins | Must | Given the three sources, When played, Then the layout is the same |
| FR-021 | Gestures: brightness, volume, seek, pinch zoom, double tap | Must | Given a video, When swiping vertically on the left, Then brightness changes and its value shows |
| FR-022 | Embedded and external subtitles, delay, size, position | Must | Given an SRT 2 seconds late, When delay is -2 s, Then it syncs |
| FR-023 | Speed, audio track, aspect ratio, screen lock, orientation lock | Must | Given a locked screen, When touched, Then only the unlock button responds |
| FR-024 | Picture in picture, background play, resume | Should | Given another app is opened, When PiP is on, Then video continues |
| FR-025 | Hardware / software decoder choice | Should | Given hardware decoding fails, When switched to software, Then it plays or the reason shows |

### Sources

| ID | Description | Priority | Acceptance criteria |
| --- | --- | --- | --- |
| FR-030 | Plugin repos: add, install, update, remove | Must | Given a repo URL, When added, Then plugins show with version and language |
| FR-031 | LNReader novel plugins | Must | Given an installed plugin, When a chapter is opened, Then it shows in the reading layout |
| FR-032 | Mihon manga extensions | Must | Given an installed extension, When a chapter is opened, Then pages show in the reading layout |
| FR-033 | Anime extensions (Aniyomi or successor) | Should | Given an episode, When played, Then it shows in the watching layout |
| FR-034 | CloudStream movie/drama plugins | Should | Same as FR-033 |
| FR-035 | Add own site with a trial run before saving | Should | Given an unsupported URL, When tested, Then the failing part is named |
| FR-036 | In-app browser: sign in, save page, import downloads | Should | Given an open page, When saved, Then it enters the library |
| FR-037 | Web novel import from a chapter list page | Should | Given a list URL, When fetched, Then the chapter count shows before saving |
| FR-038 | RSS/Atom/JSON feeds | Should | Given a new feed, When refreshed, Then new entries are marked |
| FR-039 | OPDS catalogs | Should | Given a catalog, When a book is downloaded, Then it enters the library |

### Mitsuki

| ID | Description | Priority | Acceptance criteria |
| --- | --- | --- | --- |
| FR-040 | Long-press the Kouhi logo, then PIN | Must | Given a wrong PIN, When entered, Then nothing about the content is revealed |
| FR-041 | Separate library, history, downloads, sources and settings | Must | Given an item in Mitsuki, When searching in Kouhi, Then it does not appear |
| FR-042 | Hidden from recent apps, screenshots blocked, auto lock | Must | Given another app is opened, When returning after the time limit, Then the PIN is asked |
| FR-043 | Change the PIN; recover a forgotten PIN with a recovery code | Must | Given setup, When the PIN is created, Then a recovery code is shown once. Given a forgotten PIN, When the correct code is entered, Then a new PIN can be set and the data is intact. Works offline, no account |

### General

| ID | Description | Priority | Acceptance criteria |
| --- | --- | --- | --- |
| FR-050 | History and continue | Must | Given something was read or watched, When history opens, Then one tap resumes |
| FR-051 | Offline downloads and storage management | Should | Given a download, When in airplane mode, Then it still opens |
| FR-052 | Backup and restore | Must | Given a backup, When restored on another phone, Then library, progress and settings return |
| FR-053 | Copy error report | Must | Given an error, When copy is tapped, Then it is copied without Mitsuki data or passwords |
| FR-054 | App lock with fingerprint or the phone's screen lock; off by default; says nothing about Mitsuki | Should | Given the lock is on, When Kouhi is reopened, Then it asks before showing anything |
| FR-055 | Home screen shortcut to one title | Should | Given a shortcut, When tapped, Then that title opens at the last position. Given a removed title, Then the reason shows |
| FR-056 | Home screen bookshelf widget; never shows Mitsuki content | Should | Given the widget, When a cover is tapped, Then that title opens |

## 9. Non-functional requirements

- NFR-01 Performance: app ready in under 2 seconds; a 10 MB book opens in under 2 seconds [Assumption].
- NFR-02 Security: APK plugin signatures are checked; the PIN is never stored as text.
- NFR-03 Privacy: no usage data is sent.
- NFR-04 Accessibility: touch targets at least 48dp, enough contrast, system font size respected.
- NFR-05 Compatibility: Android 8 (API 26) and up [Assumption].
- NFR-06 Availability: local file features work without internet.
- NFR-07 Modular: new features are added as modules without changing the reading/watching layouts.
- NFR-08 Localisation: the app language is English; all UI text lives in resources so it can be translated.
- NFR-09 Licences: no GPL, LGPL or AGPL, direct or transitive (`DECISIONS.md`); voices show their licence (FR-086).

## 10. Flows

**Read a file:** Library > add > pick > item appears > tap > read > exit > position saved.

**From a plugin:** Discover > source > search > details > chapter/episode > reading/watching layout.

**Mitsuki:** long-press logo > PIN > Mitsuki space > exit > locked.

| Situation | What shows |
| --- | --- |
| Empty library | Short explanation and an add button |
| Broken / DRM file | File name, reason, back button |
| Dead plugin / changed site | Reason, retry, open in browser, update plugin |
| Site asks for human verification | Open in the in-app browser |
| No internet | Offline content still opens |
| Storage full | Space needed and a way to storage management |

## 11. UI/UX

Kouhi's own design. See `docs/02-design/`. Every screen gets a mockup and approval before code.

## 12. Data and integrations

See `docs/03-technical/DATA-AND-SECURITY.md` and `PLUGINS.md`.

- Entities: Item, Group, Tag, Progress, Bookmark, Highlight, Source, Plugin, Download, Setting.
- Integrations: plugin repos, source sites, feeds, OPDS.
- Analytics events: none.
- Migration: importing a Mihon backup is an idea, not approved.

## 13. Success metrics

Baseline: none yet. Measured at the end of each phase.

| ID | Metric | Target [Assumption] |
| --- | --- | --- |
| M1 | Reading and watching scenarios pass | 100% |
| M2 | Formats on the test list open in the same layout | 100% |
| M3 | Video sources pass the player scenarios | 100% |
| M4 | Sample plugins working per type | at least 5 |
| M5 | Mitsuki data leaks found in testing | 0 |
| M6 | New feature without changing layout modules | met |

## 14. Risks, dependencies, assumptions

| Risk | Mitigation |
| --- | --- |
| Each plugin type needs its own bridge | One type per phase |
| Extension APIs change | Support set versions, show incompatible ones |
| APK extensions run code inside the app | Check signatures, warn on install |
| AI breaks the rules | Automatic CI check, one task per session, Antigem testing, return to green commit |
| Signing key lost | Back it up in two places |
| Android developer verification (global 2027) | Register before sharing with others |
| Many offline voice stacks rely on espeak-ng (GPL) | Use a stack without it (T-224); installed engines stay available (FR-080) |
| Dropbox sync needs an app key | Owner registers it; WebDAV needs none |

Dependencies: GitHub Actions; Antigem virtual screen; libraries in `ARCHITECTURE.md`.

Assumptions: everything marked [Assumption].

## 15. Release plan

Phases 0 to 8, see the roadmap. No deadline.

- Go: all acceptance criteria of the phase pass, CI is green, the owner tried it on the phone.
- No-go: a crash, lost data, or a broken K rule.
- Rollback: return to the previous phase tag.

## 16. Open questions and appendix

1. [Answered 2026-12-24] Personal use for now; may be shared later, timing undecided.
2. [Answered 2026-12-24] No deadline.

Glossary: **Item** = a book/comic/video in the library. **Source** = where content comes from. **Plugin/extension** = bridge to a source. **Mitsuki** = private space.

References: `docs/02-design/references/`.
