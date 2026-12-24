# Dr. Unslopovich's diagnosis: T-003 tokens and other screens

Verdict: The Impression reading room now has one token vocabulary and every screen LO asked for, including each source's own content level inside Discover; the remaining detector hits are sample progress numbers only.
Stack: Single-file HTML/CSS/JS mockup (`docs/02-design/other-screens.html`) with canonical values in `docs/02-design/tokens.css`; Kotlin + Jetpack Compose target.
Reviewed: 2026-12-24. Foundations plus Discover, title details, History, Settings, Add sheet, Select mode and Reading menu at 390×844 in both themes. Checked in the built-in browser through DOM and computed-style measurements and scripted interactions; no screenshots captured because the tab was backgrounded while the phone was in another app.
Score: 20/24 Outpatient  Task path 4 · Truth 3 · Native fit ~3 · States 3 · Access 4 · Specificity 3
Performance: Not profiled.

After treatment, no Critical or Noticeable code findings are open. The only detector hits left are 12 `invented-stat` findings, waived below as mockup sample data.

## What changed, by screen

- **Tokens (`tokens.css`, `TOKENS.md`).** Owner palette as seven primitives; semantic tokens for both themes; Lacquer night stays default and Paper day is the light theme; status, gradient, shadow, type, spacing, layout, touch, radius, icon, motion and focus tokens; reduced-motion override; docs cover contrast checks, 48px rules, states and a three-level change protocol for later tweaks.
- **Foundations.** In-page palette swatches, live semantic chips that follow the theme, type specimens, control specimens with tap-to-read rules, and 48px hit-square reference.
- **Discover.** Nine sources grouped as On this device, Catalogues and Feeds; each row carries name, type, language, version and Working status; Kaze Anime shows the one honest failing state with the reason written out and Retry / Update plugin / Open in browser at 48px.
- **Source content (Discover follow-up).** Tapping any working source replaces the ledger with that source's own screen: a 52px bar with back arrow, source name, type/language/version and source options; a search field with clear button (where the source supports it); section tabs or no tabs as fits; a scrolling content list; and a fixed footer with the Working state, check time and quiet source actions (Update / Settings / Open site, Rescan / Manage folders, Refresh / Open repo or feed). Local files lists its three watched folders (Books, Manga, Video); Golden Grove Books and Tidepool Scanlations share the plugin shape (Popular / Latest / Genres with chip filter, covers, chapter counts, In library marks; all searchable); Kouhi Extensions lists 14 plugins with All / Installed / Updates tabs, Install and Update actions, working state changes and honest empty state; Kouhi Picks lists 6 reading lists; Elm Street OPDS has New / Subjects tabs, monogram tiles and search; The Quiet Chapter lists 5 essays with one New badge; Paper & Thread lists 5 numbered chapters with one New badge. Five new original covers were added for the source catalogues (Harbour Lights, Coral in Winter, The Cartographer's Daughter, A House of Paper, Moth Season). Kaze Anime stays inline as the failing row; its Update plugin action opens the repo on the Updates tab, updating Kaze to v1.1.3 rewrites the reason line and action to the next step while the row stays honestly marked Failing until retried. Back arrow, Escape (clearing a search first) and re-entering Discover all return to the ledger; title rows raise an opening toast naming the source.
- **Title details.** Cover, title, other titles, author, status/genre chips, synopsis, the six FR-006 facts (format, size, location, progress, source, added), chapter list and a gold Continue dock plus download toggle with icon, label and toast confirmation.
- **History.** Six entries in Today / Yesterday / Earlier groups; each row is one resume target naming page/episode and percent; footer explains the ordering.
- **Settings.** Appearance segmented control (Paper / System / Lacquer) synced with the preview header, then General, Library, Reading, Watching, Sources, Downloads and storage (storage bar now drawn at 2% to match 2.4 GB of 128 GB), Backup and About (version, error log).
- **Add sheet.** Dimmed, inert Library behind a bottom sheet with seven ways in at 67px rows; picking an option fills the live note; close, scrim, Escape and Reopen button all work with focus return.
- **Select mode.** Opens with two titles checked; ten actions (Open, Group, Tag, Status, Details, Download, Send, Nearby, Pack, Delete) and live hint; zero selection disables every action and says why; Select all and Clear work; singular/plural wording fixed for one item; X or Escape returns to the normal Library view with nav, search, tabs, feature and rows.
- **Reading menu.** Paper reading page behind a sheet with eight 48px+ tiles; each tile records its note live; close, scrim, menu-button toggle and Escape all work with `aria-expanded` and focus return.

## Verified

- Scripted assertions: 68 passed before the Discover follow-up; after it, 40/40 regression checks across the eight tabs, arrow-key navigation, hash sync, theme sync both ways, title details, History, Settings, Add, Select, Reading, 48px targets, horizontal overflow and SVG `<use>` resolution, plus clean source-flow checks for the Discover ledger, Tidepool (tabs, genre filter, search by title/author/tag, empty state, clear, Escape, back, focus return), all eight working source views (Local files, Golden Grove Books, Kouhi Extensions, Kouhi Picks, Elm Street OPDS, The Quiet Chapter, Paper & Thread), repo install/update states and the Kaze failing/update flow. A few earlier assertions were corrected for test-side assumptions (layout size vs scaled bounding box, hidden clear button, toast is a phone sibling, "manga" matches four plugins because Tidepool is typed Manga, tile "Off" badge text, 56 symbols, in-page `go` is closure-scoped so tab switching is tested by real tab clicks); no product failures remain.
- Touch targets: every in-phone and presentation control is at least 48px in layout size, including new source-view buttons, tabs, chips, rows and footer actions; no horizontal overflow in any panel at the 406px browser viewport (preview scale 0.972 inside the 390px phone frame).
- Contrast: key pairs from `TOKENS.md` re-checked; the one live issue found was `.chrow.current .chnum` at 4.35:1, changed to `--gold-hi`. Source view uses only existing tokens; light/dark computed backgrounds and text colors verified on it.
- Detector: initial 47 findings (35 `template-punctuation`, 12 `invented-stat`) reduced to 12 `invented-stat` by replacing middle-dot meta with plain punctuation, removing tracked uppercase group labels, and cleaning titles/meta. Re-run after the source views: unchanged 12 `invented-stat`, zero new findings.

## Waived

- `invented-stat` ×12: sample progress percentages for the six mock titles (62/18/58/14/36/25%) repeated across the Foundations progress specimen, Title details bar, Select library and Add background. They are placeholder data for a T-003 mockup, not claims; 62% matches p. 194 of 312, and storage bar 2% matches 2.4 GB of 128 GB. Recorded in `.unslop-anything/chart.md` under Accepted.

## Not checked

- Foreground screenshots: the built-in browser tab was backgrounded while the phone was in another app, so captures came back blank; layout, theme colours and every interaction were verified through the DOM and computed styles instead.
- Performance not profiled.
- Real Compose rendering, TalkBack focus order, 200% font scaling and rotation are for the Compose build in later tasks.
- Static Settings rows, chapter rows, History rows and source rows confirm their meaning by toast; they are mockups, not persisted settings.
