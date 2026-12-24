# Design tokens · Impression

Status: **T-003 proposal for owner approval.** The direction is locked: Direction D · Impression, picked by the owner on 2026-12-24.

One visual language for every screen. Values live in [`tokens.css`](tokens.css); this page says what each token is for and how to change it. Mockups use the same values.

`docs/02-design/UI-PRINCIPLES.md` rules still apply: content first, one hand, one icon per action, 48dp targets, works in light and dark, honest states.

## 1. Palette given by the owner

| Primitive | Hex | Token | Role |
| --- | --- | --- | --- |
| Forest | `#06140F` | `--c-forest` | Base ground in Lacquer night |
| Lacquer | `#103028` | `--c-lacquer` | Raised cards, docks, sheets |
| Cream | `#F2ECD9` | `--c-cream` | Primary text on lacquer; paper in Reading |
| Muted | `#A89F80` | `--c-muted` | Secondary text, captions, metadata |
| Gold | `#C89B4A` | `--c-gold` | Rules, icons, gold leaf, primary button |
| Vermilion | `#FF5A36` | `--c-vermilion` | The seal, active marks, progress, danger |
| Lime | `#D9FF5C` | `--c-lime` | "New" only. One small accent per screen at most |

Never add a new brand hue. Tints and shades below come from these seven.

## 2. Semantic colours

Components use semantic tokens, never raw hex. That is what makes "change the green" or "change the accent" a one-line edit later.

| Token | Lacquer night (default) | Paper day | Used for |
| --- | --- | --- | --- |
| `--bg` | `#06140F` | `#F2ECD9` | App ground |
| `--bg-deep` | `#030C08` | `#E6DDC4` | Inset wells, behind paper |
| `--card` | `#103028` | `#FAF4E4` | Raised panel, list sheet |
| `--card-2` | `#153A2F` | `#FFF9ED` | Raised rim, hover surface |
| `--card-3` | `#0C241D` | `#EDE4CE` | Recessed card |
| `--field` | `#0E2A22` | `#F0E8D6` | Search, inputs, quiet buttons |
| `--field-2` | `#0C261F` | `#EAE0CA` | Pressed field |
| `--text` | `#F2ECD9` | `#0F2A22` | Titles, primary text |
| `--muted` | `#A89F80` | `#5A5948` | Metadata, captions, inactive labels |
| `--faint` | `#9A9078` | `#6B6552` | Only on `--bg`, for non-essential helper lines |
| `--gold` | `#C89B4A` | `#7A5A1E` | Icons and fine rules |
| `--gold-hi` | `#E4BD6E` | `#5E4414` | Emphasised icon text, key numbers, focus |
| `--gold-lo` | `#BF8F3D` | `#6B4E16` | Gold borders, pressed metal |
| `--gold-bright` | `#C89B4A` | `#C89B4A` | Metallic decoration only; never text on paper |
| `--gold-ink` | `#1B1204` | `#1B1204` | Text and icons on the gold button |
| `--verm` | `#FF5A36` | `#B43620` | Active state, progress fill, danger text |
| `--verm-bright` | `#FF5A36` | `#FF5A36` | Seal and drop cap fill only |
| `--lime` | `#D9FF5C` | `#4F6B00` | "New" text only |
| `--focus` | `#E4BD6E` | `#5E4414` | 2px focus ring, offset 2px |

Reading paper (`--paper`, `--paper-2`, `--paper-hi`, `--paper-rule`, `--paper-ink`, `--paper-smallcaps`) stays cream and green-ink on both themes, with its own Night switch in Reading.

Contrast checks on key pairs (WCAG 2.1, text needs 4.5:1):

| Pair | Ratio |
| --- | --- |
| `--text` on `--card`, night | 12.05 |
| `--muted` on `--card`, night | 5.38 |
| `--faint` on `--bg`, night | 5.95 |
| `--gold-hi` on `--card`, night | 8.00 |
| `--verm` on `--card`, night | 4.59 |
| `--lime` on `--card`, night | 12.48 |
| `--gold-ink` on `--gold`, both | 7.26 |
| `--text` on `--bg`, day | 12.93 |
| `--muted` on `--bg`, day | 6.01 |
| `--faint` on `--bg`, day | 4.93 |
| `--gold-hi` on `--bg`, day | 5.37 |
| `--verm` on `--bg`, day | 5.09 |
| `--lime` on `--bg`, day | 5.17 |
| `--ink` on `--paper` | 12.93 |

`--gold-bright` and `--verm-bright` are decoration on paper and do not carry text. `--faint` is not for buttons or required text.

## 3. Typography

Two serif families, no sans. Fallbacks are system serifs; the Android build will decide in T-004 whether to bundle Noto Serif or use the platform serif.

| Token | Stack |
| --- | --- |
| `--font-serif` | Iowan Old Style, Palatino Linotype, Palatino, Book Antiqua, Noto Serif, Droid Serif, Georgia, serif |
| `--font-display` | Bodoni 72, Didot, Bodoni MT, Iowan Old Style, Palatino Linotype, Noto Serif, Georgia, serif |

| Role | Size / line | Weight | Notes |
| --- | --- | --- | --- |
| Display XL (`--fs-display-xl`) | 34 / 1.05 | 500 display | Screen titles (Discover, History, Settings) |
| Display L (`--fs-display-l`) | 31 / 1.08 | 500 display | Reading chapter title |
| Display M (`--fs-display-m`) | 26 / 1.04 | 500 display | Feature title, title-detail name |
| Title (`--fs-title`) | 20 / 1.15 | 500 display | Sheet and dialog title |
| Heading (`--fs-heading`) | 15.5 / 1.25 | 600 serif | List titles, section headings |
| Body (`--fs-body`) | 15 / 1.45 | 400 serif | General UI copy |
| Prose (`--fs-prose`) | 15.9 / 1.56 | 400 serif | Reading page only |
| UI (`--fs-ui`) | 13.5 / 1.25 | 500 serif | Buttons, tabs, fields |
| Label (`--fs-label`) | 13 / 1.2 | 600 serif | Compact buttons, chips |
| UI small (`--fs-ui-s`) | 12.5 / 1.3 | 400 serif | Secondary rows, helper lines |
| Caption (`--fs-caption`) | 11.5 / 1.3 | 400 serif, often italic | Metadata, times, counts |
| Micro (`--fs-micro`) | 10.5 / 1 | 600 display, `.13em` caps | Wordmark under the logo only |

Rules:

- Titles use display; readable interface text uses serif.
- Italic is for metadata, not for actions.
- Small caps (`.07em`) are for running heads and chapter labels.
- System font scaling must not clip: rows use ellipsis on one line; prose wraps. Text never sits in a fixed-height box that cuts it.
- No emoji as icons. No all-caps eyebrows.

## 4. Spacing, layout and touch

Spacing scale (2px half-step, 4px rhythm):

| Token | px | Typical use |
| --- | --- | --- |
| `--sp-1` | 2 | Bar and pill nudges |
| `--sp-2` | 4 | Icon-to-label tight gaps |
| `--sp-3` | 6 | Button icon gaps |
| `--sp-4` | 8 | Inline gaps, small padding |
| `--sp-5` | 10 | Panel padding top |
| `--sp-6` | 12 | Row inner gaps, panel padding |
| `--sp-8` | 16 | Screen side margin, section margin |
| `--sp-10` | 20 | Empty-state padding |
| `--sp-12` | 24 | Sheet padding, section breaks |
| `--sp-16` | 32 | Large separation |
| `--sp-20` | 40 | Screen block spacing |
| `--sp-24` | 48 | Screen bottom breathing room |

Reference phone: **390 × 844**. Status bar 34px, app bar 52px, bottom nav 78px. Side margin (`--gutter`) 16px; lists run to 16px; app-bar icon buttons sit 5px from the edge so the 48px circle aligns optically with the margin.

Touch:

- Every control is at least **48 × 48px** layout size. Smaller visual pills get a `::before` hit-area extension to 48px and are verified with `elementFromPoint`.
- Primary actions sit in the bottom third; bottom nav puts main destinations under the thumb.
- One-handed use: bottom sheets, bottom docks, no top-only primary actions.

## 5. Radii

| Token | Value | Use |
| --- | --- | --- |
| `--r-xs` | 2px | Progress bars, book covers, tiny seals |
| `--r-s` | 4px | Small buttons, pills, chips, drop cap tile, tags |
| `--r-m` | 6px | Cards, fields, icon-tile buttons, list hover |
| `--r-l` | 10px | Docks, frames, paper, feature panel |
| `--r-sheet` | 14px | Top corners of bottom sheets |
| `--r-shell` | 36px | Phone frame only |
| `--r-full` | 999px | Circles: round icon buttons, play button, add button |

No literal radii in new CSS. Circles use `--r-full`; everything else uses the scale.

## 6. Surfaces, lines and elevation

- **Surfaces:** `--grad-panel` for docks, sheets and action bars; `--grad-panel-hi` for raised key panels; `--grad-page` for screen grounds; `--grad-field` for inputs and quiet buttons; `--grad-feature` for the Library feature plate; `--grad-sheet` for bottom sheets.
- **Gold rim:** raised panels carry a 1px `--line` border plus `inset 0 1px 0` highlight. Recessed elements use `--line-soft`.
- **Hairlines:** list separators use `--line-row`; quieter lists use `--line-row-soft`.
- **Gold button:** `--grad-gold`, 48px height, `--r-s`, `--gold-ink`, `--shadow-gold`, brightness 1.05 on hover, 1px press.
- **Seal mark:** `--grad-seal`, `--r-s`, `--stamp-ink`, ring `inset 0 0 0 2px rgba(11,20,15,.2)`. The logo mark is the only other place with its own art.
- **Covers and stills:** original illustrations are content, not tokens; they sit in `--r-xs` / `--r-s` frames with `--shadow-cover` or gold hairline.
- **Shadows:** `--shadow-panel`, `--shadow-sheet`, `--shadow-dock`, `--shadow-cover`, `--shadow-gold`, `--shadow-phone`. No coloured glow shadows.
- **Scrim:** sheets and dialogs sit on `--scrim` (or `--sheet-scrim`). Content behind stays visible but dimmed.

## 7. Icons

One line set drawn on a 24px grid, `stroke="currentColor"`, `fill="none"`, stroke width `1.6`, round caps and joins. Filled shapes are allowed only for play/pause glyphs, active-dot marks and the selected checkbox tick.

Sizes: `--ic-s` 16 (inside pills/buttons), `--ic-m` 20 (tabs, quick actions), `--ic-l` 22 (app bar, transport), `--ic-xl` 26 (gold play seal).

| Meaning | Mark | Meaning | Mark |
| --- | --- | --- | --- |
| Library | open book | Discover | compass |
| Add | plus | History | clock with return arrow |
| Settings | gear | Back | chevron left |
| Menu / More | vertical dots | Search | magnifier |
| Filter | three shrinking rules | Select | square with tick |
| Sort | arrow beside lines | Contents | indented lines |
| Rotate | phone outline | Day / Night | moon and sun |
| Voice | speaker with waves | Auto scroll | up-down arrows |
| Reading menu | vertical dots | Watch menu | vertical dots |
| Play / Pause | triangle / two bars | Prev / Next | bar + triangle |
| Skip ±10s | circular arrow + "10" | Speed | dial |
| A–B repeat | two arrows between bars | Fit / Fill | frame with centre line |
| Lock | padlock | PiP | frame with inner corner |
| Background | phone with play | Resume | circled play |
| Download | down arrow into tray | Share | box with up arrow |
| Delete | trash can | Tag | tag outline |
| Group | stacked folders | Status | flag |
| Info | circled i | Check | tick |
| Close | X | Chevron | chevron right |

If a new action appears, it gets a 24px line icon in this set and one name across the app.

## 8. Component rules

- **App bar:** 52px tall, 48px round icon buttons, centre title italic 15.5 with 11.5 muted subtitle ellipsised on one line. Back on the left, menu on the right.
- **Brand lockup:** owner logo SVG 29px above `KOUHI` in 10.5px display caps, 48px tall touch target. No other text in the masthead.
- **Gold CTA:** 48px tall, never shared with square icon buttons; own class so width auto and label stays on one line.
- **Quiet icon button:** 48px circle or `--r-m` tile, transparent or `--grad-field`, gold icon, hover `--wash`, pressed `--wash-press`.
- **Search field:** 50px tall, `--r-m`, magnifier left, italic placeholder `--muted`, count right separated by a `--line-soft` rule.
- **Icon tabs:** equal columns, 62px tall, icon over label + count, active gets `--text` label, `--gold-hi` icon, vermilion 2px underline inset 22% each side.
- **Section header:** 15.5 serif semibold left, italic 12.5 `--muted` count right; 32px tall in Library, 22px in compact lists.
- **List row:** Library 60px with 40×56 cover, 15.5 semibold title, 12.5 muted author, right column kind + percent + 56px bar. Compact lists 48–52px with 48px minimum row.
- **Progress:** 2.5–3px track `--bar-track`, fill `--verm`, diamond knob `--gold-hi` rotated 45° with 2px ground ring at the current point. Percent text uses `--gold-hi` tabular numerals.
- **"New" badge:** inline italic text in `--lime`, never a filled pill; one per screen at most.
- **Pills over film:** 38px visual height, `--r-s`, dark translucent fill, `--line` border, 48px hit via `::before`; off state drops tick and dims to `--muted`.
- **Bottom sheet:** `--r-sheet` top corners, `--grad-sheet` fill, `--shadow-sheet`, 38×4 handle in `--line`, title 20 display, close button 48px, content on 16px margins, bottom inset for the gesture bar. Height fits content; scrolls inside if long.
- **Selection:** vermilion square `--r-s` with cream tick, unselected 22px square with `--line-soft` border on `--field`; whole row is a 48px+ target.
- **Empty state:** dashed `--line-soft` border on `--r-m`, centred serif heading, italic explanation, one clear action when an action exists.
- **Disabled:** opacity about .45, `cursor:not-allowed`, `aria-disabled="true"`, plus helper text saying why.
- **Focus:** `outline:2px solid var(--focus); outline-offset:2px` on every interactive element; never removed.
- **Status text:** Working uses `--gold-hi` with a small gold dot; Failing uses `--verm` with the reason written out and Retry / Update / Open in browser actions. Never colour alone.
- **Reading paper:** cream sheet with running head, chapter label, display heading, dropped vermilion seal, gold highlight, small-caps and seal footnote; Night switches paper to lacquer. Tap/Enter hides controls.
- **Watching:** 16:9 film frame `--r-l`, vignette, overlay pills top, gold play seal, timecode + ticked scrubber bottom; console below with transport, gold play, 7 extras in a four-column wrap, 48px each.

## 9. Motion

| Token | Value | Use |
| --- | --- | --- |
| `--dur-fast` | 120ms | Hover, press, tick |
| `--dur-base` | 200ms | Tabs, pills, fades |
| `--dur-slow` | 280ms | Reading controls hide, sheet slide |
| `--dur-sheet` | 320ms | Full sheet enter/exit |
| `--ease` | `cubic-bezier(.2,.7,.2,1)` | Standard enter/ease-out |

No looping animation except the equaliser on the current chapter, and that pauses when playback is paused. `prefers-reduced-motion: reduce` drops durations to 0 and turns off animation.

## 10. States every screen must cover

| State | What shows |
| --- | --- |
| Loading | Quiet lacquer panel with the section name; no spinner storm. Progress bar only when percent is known |
| Empty | Why it is empty and the one action that fills it |
| Error | What failed, the reason in plain words, Retry, and where useful Update plugin / Open in browser |
| Offline | Local content still opens; network-only rows say "Needs internet" and keep cached data visible |
| Disabled | Looks different and says why |
| Long text | Ellipsis on single-line rows, wrapping prose, tested at large system font |
| Light and dark | Both themes via tokens; no screen hard-codes a theme colour |
| Rotation | Layouts fit 390 × 844 portrait reference; landscape keeps prose readable and controls reachable |

## 11. Changing the design later

The owner may want a tweak at any time. The tokens make that cheap.

1. **Value tweak** (for example gold more orange, larger corners, tighter rows, a different accent): edit the value in `tokens.css` and the table here, then reflect it in the mockups that show it. Run the checks: contrast, 48px targets, overflow, the unslop detector. Commit locally and show the owner.
2. **Direction stays, screen changes** (new row, new action, new sheet order): update that screen's mockup, check it against these tokens and `SCREENS.md`, and ask for approval before UI code.
3. **Structural change** (navigation, overall layout, a new visual motif): a fresh mockup and owner approval first. No UI code before approval.

Tokens are fixed only at the value level; the system is built to be edited in one place and carried everywhere.
