# Contact sheet of test screenshots: python tools/test/montage.py out.png shot1.png shot2.png ... [--cols 4 --width 480]
import sys
from PIL import Image, ImageDraw

args = sys.argv[1:]
cols, width = 4, 480
if "--cols" in args:
    i = args.index("--cols"); cols = int(args[i + 1]); del args[i:i + 2]
if "--width" in args:
    i = args.index("--width"); width = int(args[i + 1]); del args[i:i + 2]
out, files = args[0], args[1:]
assert files, "no input screenshots"
thumbs = []
for f in files:
    im = Image.open(f).convert("RGB")
    im = im.resize((width, int(im.height * width / im.width)))
    thumbs.append((f.replace("\\", "/").split("/")[-1].rsplit(".", 1)[0], im))
h = thumbs[0][1].height + 22
rows = (len(thumbs) + cols - 1) // cols
sheet = Image.new("RGB", (cols * (width + 6) + 6, rows * (h + 6) + 6), (24, 26, 32))
d = ImageDraw.Draw(sheet)
for k, (name, im) in enumerate(thumbs):
    x, y = 6 + (k % cols) * (width + 6), 6 + (k // cols) * (h + 6)
    sheet.paste(im, (x, y + 22))
    d.text((x + 4, y + 5), name, fill=(235, 235, 235))
sheet.save(out)
print(out, sheet.size)
