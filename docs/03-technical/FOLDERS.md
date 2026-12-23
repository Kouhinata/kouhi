# Code folders

```
app/                    entry point, navigation
core/
  model/                shared data shapes
  design/               colour and type tokens, components
  database/             Room, migrations
  repository/           data access
  documents/            format openers
  reader/               reading logic
  player/               player logic
  network/              HTTP, cookies
  plugin-api/           Kouhi's source contract
  plugin-lnreader/
  plugin-mihon/
  plugin-anime/
  plugin-cloudstream/
  vault/                Mitsuki keys and data
feature/
  library/  discover/  detail/  reader/  player/
  history/  downloads/  settings/  browser/  vault/
.github/workflows/
tools/
docs/
```

## Rules

- One module, one responsibility.
- A module is created when its phase arrives, not empty from the start.
- Only one `feature/reader` and one `feature/player`.
- UI text goes in resources, not in code.
