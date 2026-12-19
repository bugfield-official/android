"""Draw the app's icon at each density from one square picture: square with rounded corners as
the game's own, and round.

usage: icons.py <picture> <out folder>  -> <density>.png and <density>-round.png"""
import sys
from pathlib import Path

from PIL import Image, ImageDraw

SIZES = {"ldpi": 36, "mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
#: The corners' radius, as a part of the side, and how much finer the edge is drawn first.
CORNER, FINER = 0.08, 8

picture, out = Path(sys.argv[1]), Path(sys.argv[2])
image = Image.open(picture).convert("RGB")
if image.width != image.height or image.width < max(SIZES.values()):
    sys.exit(f"{picture}: the icon must be square, {max(SIZES.values())} pixels or more")
out.mkdir(parents=True, exist_ok=True)
for density, size in SIZES.items():
    small = image.resize((size, size), Image.LANCZOS)
    for name, radius in ((density, CORNER * size), (f"{density}-round", size / 2)):
        mask = Image.new("L", (size * FINER, size * FINER), 0)
        ImageDraw.Draw(mask).rounded_rectangle((0, 0, size * FINER - 1, size * FINER - 1), radius * FINER, fill=255)
        icon = small.convert("RGBA")
        icon.putalpha(mask.resize((size, size), Image.LANCZOS))
        icon.save(out / f"{name}.png", optimize=True)
