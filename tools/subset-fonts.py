#!/usr/bin/env python3
"""Builds the bundled Latin fonts from the Google Fonts variable originals (SIL OFL-1.1).

Usage: python3 -I tools/subset-fonts.py <folder with the originals> <output res/font folder>
Originals: github.com/google/fonts, ofl/notoserif and ofl/notoserifdisplay. Needs fonttools.

Only unused parts are removed: other scripts (the system font covers them), the width axis
and weights outside 400-600. Outlines and spacing are unchanged.
"""
import io
import sys
import zipfile
from pathlib import Path

from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

FONTS = {
    "NotoSerif[wdth,wght].ttf": "noto_serif.ttf",
    "NotoSerif-Italic[wdth,wght].ttf": "noto_serif_italic.ttf",
    "NotoSerifDisplay[wdth,wght].ttf": "noto_serif_display.ttf",
}
# Latin with its extensions (Indonesian, Vietnamese, pinyin, romaji), punctuation and symbols.
RANGES = [(0x0000, 0x024F), (0x0250, 0x02FF), (0x0300, 0x036F), (0x1E00, 0x1EFF), (0x2000, 0x206F),
          (0x20A0, 0x20CF), (0x2100, 0x218F), (0x2190, 0x21FF), (0x2200, 0x22FF), (0x25A0, 0x25FF),
          (0xFB00, 0xFB06), (0xFEFF, 0xFEFF), (0xFFFD, 0xFFFD)]


def deflated(data: bytes) -> int:
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", zipfile.ZIP_DEFLATED) as archive:
        archive.writestr("font", data)
    return len(buffer.getvalue())


def build(source: Path, target: Path) -> None:
    font = TTFont(source)
    font = instancer.instantiateVariableFont(font, {"wdth": 100, "wght": (400, 400, 600)})
    # Reload, because subsetting cannot work on the instancer's lazily loaded tables.
    buffer = io.BytesIO()
    font.save(buffer)
    buffer.seek(0)
    font = TTFont(buffer)
    options = subset.Options()
    options.layout_features = ["*"]
    options.name_IDs = ["*"]
    subsetter = subset.Subsetter(options)
    subsetter.populate(unicodes=[c for first, last in RANGES for c in range(first, last + 1)])
    subsetter.subset(font)
    font.save(target)


def main(source_dir: str, out_dir: str) -> None:
    total = [0, 0, 0, 0]
    for original, name in FONTS.items():
        source, target = Path(source_dir, original), Path(out_dir, name)
        build(source, target)
        before, after = source.read_bytes(), target.read_bytes()
        sizes = [len(before), len(after), deflated(before), deflated(after)]
        total = [a + b for a, b in zip(total, sizes)]
        print(f"{name}: raw {sizes[0]} -> {sizes[1]}, compressed {sizes[2]} -> {sizes[3]}")
    print(f"total: raw {total[0]} -> {total[1]}, compressed {total[2]} -> {total[3]}")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
