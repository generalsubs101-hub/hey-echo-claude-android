"""Draws the mascot, pixel by pixel, into the app's pictures:  python docs/mascot/make.py  (needs Pillow)

asleep = waiting for the wake phrase, awake = on a call, off = Hey Echo is switched off.
The backdrop is not in the pictures, and the app makes them bigger (MascotScreen.java).
"""
import pathlib
from PIL import Image, ImageDraw

W, H = 56, 48
RES = pathlib.Path(__file__).resolve().parents[2] / "app/src/main/res/drawable-nodpi"
DAY = dict(front="#F0714A", side="#C9502F", ink="#231815", cup="#FFFDF8", rim="#CDBFAE", coffee="#5B3A29",
           lid="#2B2A30", base="#47454E", logo="#F5F0EA", soft="#C9B8A4", wave="#D9532F")
NIGHT = dict(DAY, front="#C77A60", side="#96523F", cup="#D8D2C8", rim="#9C948A", lid="#34333D", base="#4A4854", soft="#E8E2DA")
OFF = dict(NIGHT, front="#77706A", side="#57514D", cup="#A09A93", rim="#77716B", coffee="#3E3935", logo="#A09A93")
Z = ["1111", "0010", "0100", "1111"]
BARS = [[1, 1, 2, 4, 6, 4, 7, 9, 6, 8, 4, 5, 2, 1, 1], [1, 2, 4, 3, 7, 9, 5, 6, 9, 5, 7, 3, 4, 2, 1],
        [1, 1, 3, 6, 4, 7, 9, 5, 7, 9, 5, 6, 3, 1, 1], [1, 1, 1, 3, 5, 3, 5, 7, 4, 5, 3, 2, 1, 1, 1]]


def draw(c, eyes, mouth=0, sink=0, steam=None, zs=0, bars=None):
    im = Image.new("RGBA", (W, H))
    d = ImageDraw.Draw(im)

    def box(x, y, w, h, col): d.rectangle([x, y, x + w - 1, y + h - 1], fill=c[col])

    s = sink                                   # asleep, the body goes down one pixel and up again: breathing
    box(17, 28, 4, 4, "side"); box(23, 28, 3, 4, "front")                      # feet stay on the floor
    box(13, 10 + s, 4, 18 - s, "side"); box(14, 9 + s, 4, 1, "side"); box(14, 28, 4, 2, "side")
    box(16, 8 + s, 24, 21 - s, "front"); box(17, 7 + s, 22, 1, "front")        # head and body are one block
    box(40, 17 + s, 3, 6, "front"); box(43, 19 + s, 1, 4, "front")             # right arm
    box(10, 19 + s, 4, 4, "side")                                              # left arm, holding the cup
    for x in (21, 33):
        if eyes == "open": box(x, 13 + s, 2, 5, "ink")
        elif eyes == "shut": box(x - 1, 16 + s, 4, 1, "ink")
        else: box(x - 1, 15 + s, 1, 1, "ink"); box(x, 14 + s, 2, 1, "ink"); box(x + 2, 15 + s, 1, 1, "ink")   # happy
    if mouth: box(27, 19, 2, mouth, "ink")
    box(3, 17, 7, 8, "cup"); box(4, 25, 5, 1, "rim"); box(3, 17, 7, 1, "rim"); box(4, 17, 5, 1, "coffee")
    box(9, 18, 1, 7, "rim")
    if steam is not None:
        for i, y in enumerate((14, 12, 10)): box(5 + (i + steam) % 2 * 2, y, 1, 2, "soft")
    for y in range(9): box(31 - y // 4, 22 + y, 17, 1, "lid")                  # laptop, seen from behind
    box(25, 31, 21, 1, "base")
    for x, y in ((37, 25), (39, 26), (41, 25), (38, 27), (42, 27)): box(x, y, 1, 1, "logo")
    for n, (x, y) in enumerate(((43, 12), (46, 7), (49, 2))[:zs]):
        for r, line in enumerate(Z):
            for k, on in enumerate(line):
                if on == "1": box(x + k, y + r, 1, 1, "soft")
    if bars:
        for i, h in enumerate(bars): box(6 + 3 * i, 40 - h // 2, 2, h, "wave")
    return im


FRAMES = {
    "mascot_off": draw(OFF, "shut"),
    **{f"mascot_asleep_{i}": draw(NIGHT, "shut", sink=i // 2, zs=i) for i in range(4)},
    **{f"mascot_awake_{i}": draw(DAY, "shut" if i == 5 else "open", mouth=(1, 2, 1, 3, 1, 2, 3, 1)[i], steam=i // 4, bars=BARS[i % 4]) for i in range(8)},
}

if __name__ == "__main__":
    RES.mkdir(parents=True, exist_ok=True)
    for name, im in FRAMES.items():
        im.save(RES / f"{name}.png", optimize=True)
