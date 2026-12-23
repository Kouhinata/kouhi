# Plugins

Every type is translated into one Kouhi contract (`plugin-api`): search, popular, latest, details, chapter/episode list, content.

| Type | Shape | Bridge | Phase |
| --- | --- | --- | --- |
| LNReader (novels) | JavaScript | Sandboxed JS engine (QuickJS) | 4 |
| Own sites | HTML selector rules | Built in Kouhi | 4 |
| Mihon (manga) | APK | Load classes from APK | 5 |
| Anime (Aniyomi or successor) | APK | Load classes from APK | 6 |
| CloudStream (movies/dramas) | .cs3 | Load code from file | 6 |

## Technical points

- APK extensions are identified by the `tachiyomi.extension` feature and metadata in the manifest.
- Extensions call classes by exact names. Kouhi writes those classes itself, with **identical** names and function shapes.
- Extensions carry a library version. Target 1.6 and up; decide on 1.4 in Phase 5 because Mihon plans to drop it.
- Release builds need R8 rules so those classes are not renamed.
- APK/.cs3 code runs inside the app: check signatures, warn on install, give no access to Mitsuki data.

## Own plugin repo [proposal]

Start with the LNReader format, the lightest to write and test.

## When a plugin fails

Show plugin name, version, failing step, original message and a copy button.

## Verify at the start of each phase

Ecosystem formats and versions change. Read the latest documentation before writing a bridge.
