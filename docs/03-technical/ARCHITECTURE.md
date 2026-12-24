# Architecture

## Stack [proposal, locked in Phase 0]

Native Android, Kotlin, Jetpack Compose. Reason: Mihon extensions are APKs loaded directly by an Android app.

| Part | Choice |
| --- | --- |
| UI | Jetpack Compose |
| Database | Room |
| Video | Media3 |
| JS plugins | QuickJS |
| HTML | jsoup |

Check the latest stable versions in Phase 0, then lock them in `libs.versions.toml`. Minimum SDK: Android 8 [Assumption].

## Layers

```
app
 └ feature (screens)
     └ core (logic)
```

- `feature` modules do not depend on each other.
- `core` does not know about `feature`.

## Key to "one layout"

```
File / Plugin / Web
      │
      ▼
  Content provider  →  Document (text, image, table blocks)  →  Reading layout
  Video provider    →  Media (stream, subtitles, headers)    →  Watching layout
```

A new format or source only adds a **provider**. The layout is not touched.

## Key to "original text"

The document stores text as is. Name replacement and cleanup apply at display time and are never saved.

## Decisions for Phase 0

1. Video decoder: Media3 + FFmpeg, or libmpv. Affects FR-025 and the format list.
2. PDF: how to render pages and extract text.
3. Dependency injection.
4. applicationId.

For each: 2 options, short trade-offs, the owner picks.

The options, trade-offs, recommendations, license notes and the researched version table are in [`DECISIONS.md`](DECISIONS.md).
