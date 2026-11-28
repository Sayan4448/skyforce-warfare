# Copies test screenshots into a folder as full-size JPEGs (light enough to commit, sharp enough to critique).
# Usage: python tools/test/export_shots.py <out_dir> shot1.png shot2.png ... [--quality 88]
import os
import sys
from PIL import Image

args = sys.argv[1:]
quality = 88
if "--quality" in args:
    i = args.index("--quality"); quality = int(args[i + 1]); del args[i:i + 2]
out, files = args[0], args[1:]
assert files, "no input screenshots"
os.makedirs(out, exist_ok=True)
for f in files:
    name = os.path.splitext(os.path.basename(f))[0] + ".jpg"
    Image.open(f).convert("RGB").save(os.path.join(out, name), quality=quality, optimize=True)
print(out, len(files), "shots")
