"""Goodbye mock-ups: python make.py  ->  goodbye-options.gif, stills.png"""
import math, os
from PIL import Image, ImageDraw, ImageFont
Z, S = 4.4, 3                       # pixels per dp, supersampling
W, H, GAP, TOP = 340, 270, 14, 46
K = Z * S
BG, PANEL, INK = (18, 17, 16), (112, 74, 58), (245, 240, 235)
ORANGE, LIGHT, DARK = (217, 119, 87), (240, 160, 120), (58, 32, 22)
f = lambda n: ImageFont.truetype("C:/Windows/Fonts/segoeuib.ttf", n)
ease = lambda x: (lambda v: v * v * (3 - 2 * v))(max(0, min(1, x)))
def back(x):
    x = max(0, min(1, x)) - 1
    return 1 + 2.7 * x ** 3 + 1.7 * x ** 2
def cap(d, a, b, w, c):
    d.line([a, b], fill=c, width=round(w))
    for x, y in (a, b): d.ellipse([x - w / 2, y - w / 2, x + w / 2, y + w / 2], fill=c)
def hand(d, x, y, size, angle, side):
    """Open hand, wrist at x,y. side = -1 left hand, 1 right hand; the thumb points to the middle."""
    s = size * K / 12; ca, sa = math.cos(angle), math.sin(angle)
    p = lambda u, v: (x + (u * ca - v * sa) * s, y + (u * sa + v * ca) * s)
    parts = [((0, -3.4), (0, -4.6), 6.2)]
    parts += [((u, -5), (u * 1.45, v), 1.75) for u, v in ((-2.2, -9.6), (-.75, -11), (.75, -10.9), (2.2, -9.3))]
    parts += [((-side * 2, -3.4), (-side * 5, -6.2), 1.9)]
    for grow, c in ((1.3, DARK), (0, LIGHT)):
        for a, b, w in parts: cap(d, p(*a), p(*b), (w + grow) * s, c)
def panel(kind, t):
    im = Image.new("RGB", (W * S, H * S), PANEL); d = ImageDraw.Draw(im)
    cx, cy, cam = W * S / 2, 62 * S, 5.5 * K
    d.ellipse([cx - cam, cy - cam, cx + cam, cy + cam], fill=(8, 8, 8))
    if t < T_END:
        out = ease((t - T_OUT) / (T_END - T_OUT)); up = back((t - T0) / .16) if t > T0 else 0
        up *= 1 - out; bye = ease((t - T0) / .12)
        r = cam + 3.5 * K * (1 - out)
        if out < .98: d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=LIGHT if bye else ORANGE, width=round((1.6 + .6 * bye) * K))
        off = (cam + 9.5 * K) * (1 - out)
        for s in (-1, 1):
            x = cx + s * off
            if t < T0: cap(d, (x, cy - 4 * K), (x, cy + 4 * K), 2.8 * K, LIGHT)
            elif out < .85:            # smiling eyes
                w = 4.6 * K * (1 - out)
                pts = [(x + w * math.cos(a), cy + w * .55 - w * 1.15 * math.sin(a)) for a in (math.pi * i / 16 for i in range(1, 16))]
                for p1, p2 in zip(pts, pts[1:]): cap(d, p1, p2, 2.2 * K * (1 - out), LIGHT)
        if up > .05:
            wave = math.sin((t - T0) * 2 * math.pi * 3.2)
            y = cy + (31 if kind != 1 else 34) * K - 7 * K * (1 - up)
            if kind == 1: hand(d, cx, y, 17 * up, .42 * wave, 1)
            else:
                for s in (-1, 1): hand(d, cx + s * 15 * K, y, 13 * up, s * .12 + .36 * wave * s, s)
        if kind == 2 and up > .6:
            d.text((cx, cy + 40 * K), "bye bye", font=f(round(7 * K)), fill=INK, anchor="mm", stroke_width=round(.7 * K), stroke_fill=DARK)
    return im.resize((W, H), Image.LANCZOS)
T0, T_OUT, T_END, LOOP = .8, 1.75, 2.0, 2.8
NAMES = ["1  Two hands", "2  One big hand", "3  Two hands + bye bye"]
def frame(t):
    im = Image.new("RGB", (3 * W + 4 * GAP, H + TOP + GAP), BG); d = ImageDraw.Draw(im)
    for i, n in enumerate(NAMES):
        x = GAP + i * (W + GAP); d.text((x + W / 2, TOP / 2), n, font=f(21), fill=INK, anchor="mm"); im.paste(panel(i, t), (x, TOP))
    return im
here = os.path.dirname(os.path.abspath(__file__))
fr = [frame(i * .04) for i in range(round(LOOP / .04))]
pal = fr[30].quantize(128)
q = [x.quantize(palette=pal, dither=0) for x in fr]
q[0].save(f"{here}/goodbye-options.gif", save_all=True, append_images=q[1:], duration=40, loop=0, optimize=True)
st = [fr[i] for i in (10, 24, 28, 46)]
s = Image.new("RGB", (fr[0].width, fr[0].height * 4)); [s.paste(x, (0, i * x.height)) for i, x in enumerate(st)]; s.save(os.environ["STILLS"])
