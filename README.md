# Kouhi

One Android app for reading and watching: novels, books, comics, manga, manhwa, manhua, anime, donghua, movies and dramas. Plugin based, imports offline files, and has a private space called Mitsuki.

## ABSOLUTE RULES

Read all of them every time you start work. One violation = the work is rejected.

| ID | Rule | How to prove it |
| --- | --- | --- |
| K-01 | Read this README before touching anything. | The opening report names the rules that apply |
| K-02 | Do not invent. Anything not in the PRD is not built without permission. Ideas go to `docs/06-ideas/IDEAS.md` or are asked. | Every change cites an FR ID or an owner request |
| K-03 | Other apps are references only. Kouhi has its own design; no imitating, copying their code or using their assets. | Owner approved the mockup |
| K-04 | Original text is never altered: punctuation, capitals, diacritics, spacing. Cleanup is a display option, off by default. | Original-text test per format |
| K-05 | One reading layout for every format and source. No screen, route, ViewModel, header or sheet for a single format. Comic and PDF pages are image blocks in the same layout. | `tools/check-rules.sh` + side-by-side screenshots |
| K-06 | One watching layout for every source. | `tools/check-rules.sh` + side-by-side screenshots |
| K-07 | Android only. | `tools/check-rules.sh` |
| K-08 | Whatever is shown must work. No empty buttons, sample data or "coming soon". | `tools/check-rules.sh` + tap every button |
| K-09 | Show detailed information, including why an error happened. | Screenshots of detail and error screens |
| K-10 | Dead code is deleted, not parked. | `tools/check-rules.sh` |
| K-11 | One task at a time, only in that task's folders. | List of changed files |
| K-12 | The AI tests its own work on the Antigem virtual screen before saying it is done, never on the owner's main screen. | Screenshots from the virtual screen |
| K-13 | Do not add notes or log entries to documents for small changes. | Document diff |
| K-14 | Rules clash or the request has two meanings: stop and ask one clear question. | - |
| K-15 | Fix small mistakes you notice while working or testing, even when the owner's test list or an FR acceptance criterion does not mention them. Do not only log them. | Fix in the same task + Antigem proof |
| K-16 | `README.md`, `AGENTS.md`, `tools/` and `.github/` are locked. Change them only when the owner asks, and never set `RULES_LOCK`. | CI job `lock` |

## How to work

Follow `AGENTS.md`. The current position is in `docs/STATUS.md`.

## Map

| Looking for | Open |
| --- | --- |
| What is being built | `docs/01-product/PRD.md` |
| Design direction | `docs/02-design/` |
| How it is built | `docs/03-technical/` |
| Task list | `docs/04-plan/ROADMAP.md` |
| Antigem testing, phase audit, rule lock and prompts | `docs/05-work/` |
| Unapproved ideas | `docs/06-ideas/IDEAS.md` |

## Priority when things clash

Owner's latest words > README > PRD > other documents.
