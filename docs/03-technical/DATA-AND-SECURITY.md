# Data and security

## Entities

| Entity | Main content |
| --- | --- |
| Item | title, type, format, source, location, cover, size, date |
| Group, Tag, Status | organisation |
| Progress | reading/watching position, percent, last time |
| Bookmark, Highlight | position, text, note |
| Source, Plugin | type, version, language, repo, signature |
| Download | queue, status, failure reason |
| Setting | global and per item |

## Data rules

- Schema changes always use a migration and a test. Never wipe data to "fix" something.
- Re-importing a file whose bytes match an item in the library never creates a second row: the user is notified and chooses Skip or Update (FR-001).
- Deleting an item always says whether the original file goes too.
- Mitsuki data lives in a separate database and folder, designed in Phase 0.

## Security

- The PIN is stored as a salted hash.
- Passwords and cookies never go into logs or unencrypted backups.
- The APK signing key never enters the repo and is backed up in two places. If lost, the installed app cannot be updated.

## Distribution

Android developer verification already applies in Indonesia to participating stores and widens globally in 2027. Register before sharing the APK.
