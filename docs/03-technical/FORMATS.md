# Formats

"Every format" is handled as a testable list. Add a row when a new one appears.

| Group | Formats | Phase |
| --- | --- | --- |
| Books | EPUB, TXT, MD, HTML, FB2 | 2 |
| Books | PDF, MOBI, AZW, AZW3, PRC | 2 |
| Documents | DOCX, ODT, RTF, MHTML | 2 |
| Comics | CBZ, CBR, CB7, CBT, image folders | 2 |
| Archives | ZIP, RAR, 7Z holding books/comics | 2 |
| Rare | DJVU, CHM, UMD | 8 |
| Video | MP4, MKV, WEBM, MOV, AVI, TS | 3 |
| Streams | HLS (m3u8), DASH (mpd) | 3 |
| Subtitles | SRT, ASS/SSA, VTT | 3 |

## Limits

- DRM files are not opened; show why.
- Some codecs depend on the phone or the decoder picked in Phase 0.
- Unknown file: show name, type and reason.

## Testing

Each format needs at least one normal, one large and one broken sample.
