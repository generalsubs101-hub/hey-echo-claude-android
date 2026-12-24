"""Goodbye mock-ups with the Claude mascot: python mascot.py  ->  goodbye-mascot.gif"""
import math, os
from PIL import Image, ImageDraw, ImageFont
Z, S = 4.4, 2
W, H, GAP, TOP = 340, 310, 14, 46
K = Z * S
BG, PANEL, INK = (18, 17, 16), (112, 74, 58), (245, 240, 235)
ORANGE, LIGHT, BLACK = (217, 119, 87), (240, 160, 120), (20, 14, 11)
f = lambda n: ImageFont.truetype("C:/Windows/Fonts/segoeuib.ttf", n)
clamp = lambda v: max(0, min(1, v))
ease = lambda x: (lambda v: v * v * (3 - 2 * v))(clamp(x))
def back(x):
    x = clamp(x) - 1
    return 1 + 2.7 * x ** 3 + 1.7 * x ** 2
def mascot(d, cx, top, u, pose, step=0, blink=False, eyes=True):
    """18 x 5 cells, each cell u wide and 2u high. pose: 0 arm down, 1 arm up, 2 arm out."""
    x0 = cx - 9 * u
    def cell(c, r, w=1, h=1, col=ORANGE): d.rectangle([x0 + c * u, top + r * 2 * u, x0 + (c + w) * u - 1, top + (r + h) * 2 * u - 1], fill=col)
    edge = max(2, u * .35)           # dark edge, so it shows on an orange or light screen
    arm = {0: [(15, 2, 2, 1)], 1: [(15, 1, 2, 1), (16, 0, 1, 1)], 2: [(15, 1, 2, 1)]}[pose]
    legs = [(4, 0), (6, 1), (11, 0), (13, 1)]
    parts = [(3, 0, 12, 4), (1, 2, 2, 1)] + arm + [(c, 4, 1, .55 if step and k == step - 1 else 1) for c, k in legs]
    for c, r, w, h in parts: d.rectangle([x0 + c * u - edge, top + r * 2 * u - edge, x0 + (c + w) * u + edge, top + (r + h) * 2 * u + edge], fill=(58, 32, 22))
    for p in parts: cell(*p)
    if eyes:
        for c in (5, 12): cell(c, 1.35 if blink else 1, 1, .3 if blink else 1, BLACK)
T0, T_OUT, T_END, LOOP = .8, 1.95, 2.2, 3.0
def panel(kind, t):
    im = Image.new("RGB", (W * S, H * S), PANEL); d = ImageDraw.Draw(im)
    cx, cy, cam = W * S / 2, 74 * S, 5.5 * K
    inn = back((t - T0) / .2) if t > T0 else 0
    out = ease((t - T_OUT) / (T_END - T_OUT)); on = inn * (1 - out)
    pose = 0 if t < T0 + .2 or t > T_OUT else 1 + int((t - T0) / .13) % 2
    step = 1 + int((t - T0) / .13) % 2
    blink = 1.42 < t < 1.52
    if kind == 1:                    # the camera eyes become the mascot's eyes
        u = 4.3 * K * on
        if u > K * .4: mascot(d, cx, cy - 3 * u, u, pose, blink=blink)
    elif on > .05:
        u = 2.5 * K * (.35 + .65 * on)
        mascot(d, cx, cy + (12 * K) * on - 6 * K * (1 - on), u, pose, step if kind == 2 else 0, blink)
        if kind == 2 and inn > .7 and out < .3:
            bx, by, bw, bh = cx, cy + 45 * K - 3 * K, 19 * K, 4.6 * K
            d.rounded_rectangle([bx - bw, by - bh, bx + bw, by + bh], 3 * K, fill=INK)
            d.polygon([(bx - 2.5 * K, by - bh), (bx + 2.5 * K, by - bh), (bx, by - bh - 2.6 * K)], fill=INK)
            d.text((bx, by - .4 * K), "bye bye!", font=f(round(6.4 * K)), fill=BLACK, anchor="mm")
    d.ellipse([cx - cam, cy - cam, cx + cam, cy + cam], fill=(8, 8, 8))
    if t < T_END - .04:
        r = cam + 3.5 * K * (1 - out)
        d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=LIGHT if on > .1 else ORANGE, width=round(1.8 * K))
    shut = ease((t - T0) / .15)      # the plain eyes slide into the camera, or turn into the mascot's
    if shut < .95 and t < T0 + .15:
        for s in (-1, 1):
            x = cx + s * ((cam + 9.5 * K) * (1 - (0 if kind == 1 else shut))); h = 4 * K
            d.rounded_rectangle([x - 1.4 * K, cy - h, x + 1.4 * K, cy + h], 1.4 * K, fill=LIGHT)
    return im.resize((W, H), Image.LANCZOS)
NAMES = ["1  Pops out and waves", "2  Eyes become Claude", "3  Says bye bye"]
def frame(t):
    im = Image.new("RGB", (3 * W + 4 * GAP, H + TOP + GAP), BG); d = ImageDraw.Draw(im)
    for i, n in enumerate(NAMES):
        x = GAP + i * (W + GAP); d.text((x + W / 2, TOP / 2), n, font=f(21), fill=INK, anchor="mm"); im.paste(panel(i, t), (x, TOP))
    return im
fr = [frame(i * .04) for i in range(round(LOOP / .04))]
pal = fr[35].quantize(128)
q = [x.quantize(palette=pal, dither=0) for x in fr]
q[0].save(os.path.join(os.path.dirname(os.path.abspath(__file__)), "goodbye-mascot.gif"), save_all=True, append_images=q[1:], duration=40, loop=0, optimize=True)
s = Image.new("RGB", (fr[0].width, fr[0].height * 4))
for i, n in enumerate((10, 30, 33, 52)): s.paste(q[n].convert("RGB"), (0, i * fr[0].height))
s.save(os.environ["STILLS"])
