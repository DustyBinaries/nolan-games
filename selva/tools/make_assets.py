#!/usr/bin/env python3
"""Cuts the sprites of "Atlas de Sprites Pixel Art Retro.png" into small PNGs in selva/assets/.
Usage: python3 -I tools/make_assets.py   (run from selva/)"""
import os
from PIL import Image
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
ATLAS = os.path.join(HERE, "..", "..", "Atlas de Sprites Pixel Art Retro.png")
OUT = os.path.join(HERE, "..", "assets")
os.makedirs(OUT, exist_ok=True)
atlas = Image.open(ATLAS).convert("RGBA")


def crop(box, trim=True):
    im = atlas.crop(box)
    if trim:
        bb = im.getchannel("A").point(lambda v: 255 if v > 128 else 0).getbbox()
        if bb:
            im = im.crop(bb)
    return im


def resize(im, w, h):
    r = im.convert("RGBa").resize((max(1, w), max(1, h)), Image.LANCZOS).convert("RGBA")
    a = np.array(r)
    a[..., 3] = np.where(a[..., 3] >= 110, 255, 0)
    return Image.fromarray(a)


def scaled(im, f):
    return resize(im, round(im.width * f), round(im.height * f))


def save(name, im):
    im.save(os.path.join(OUT, name + ".png"))


def frame(im, w, h):
    """Place sprite bottom-centred in a w x h transparent frame."""
    f = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    f.alpha_composite(im, ((w - im.width) // 2, h - im.height))
    return f


CHAR_X = [(135, 225), (230, 320), (328, 418), (424, 514), (520, 610)]
CHAR_Y = {"idle": (50, 152), "run": (158, 258), "jump": (264, 364), "fall": (370, 478)}
CF = 0.26
for k, (y0, y1) in CHAR_Y.items():
    for i, (x0, x1) in enumerate(CHAR_X):
        save("p_%s%d" % (k, i), frame(scaled(crop((x0, y0, x1, y1)), CF), 24, 26))

EN_X = [(660, 820), (830, 955), (960, 1085), (1090, 1220)]
for i, (x0, x1) in enumerate(EN_X):
    save("gator%d" % i, scaled(crop((x0, 85, x1, 140)), 0.2))
    save("scorp%d" % i, scaled(crop((x0 + 20 if i == 0 else x0, 175, x1, 255)), 0.17))
    save("snake%d" % i, scaled(crop((x0 + 20 if i == 0 else x0, 280, x1, 365)), 0.2))

ITEMS = {"diamond": (640, 705), "ruby": (712, 780), "heart": (785, 860), "key": (868, 930),
         "coin": (940, 1005), "spikes": (1015, 1085), "bone": (1090, 1150), "skull": (1158, 1225)}
for n, (x0, x1) in ITEMS.items():
    im = crop((x0, 425, x1, 510))
    f = 15.0 / max(im.width, im.height)
    if n == "spikes":
        f = 16.0 / im.width
    save(n, scaled(im, f))

TX = [(18, 110), (122, 215), (228, 320), (332, 425), (435, 525), (530, 612)]
TY = [(540, 625), (640, 727), (740, 835), (850, 940)]
for r, (y0, y1) in enumerate(TY):
    for c, (x0, x1) in enumerate(TX):
        im = crop((x0, y0, x1, y1))
        save("tile_%d%d" % (r, c), resize(im, 16, 16))
# dirt: square from the bottom of grass tiles
for c in range(3):
    x0, x1 = TX[c]
    im = crop((x0, 640, x1, 727))
    sq = im.crop((0, im.height - im.width + 6, im.width, im.height))
    save("dirt%d" % c, resize(sq, 16, 16))
wat = crop((432, 855, 595, 942))
save("water0", resize(wat.crop((0, 0, 85, 87)), 16, 16))
save("water1", resize(wat.crop((75, 0, 160, 87)), 16, 16))
vine = crop((625, 540, 680, 725))
save("vine", resize(vine.crop((0, 60, vine.width, 60 + vine.width * 1)), 16, 16))

save("tree", scaled(crop((715, 585, 945, 875)), 0.2))
save("bush", scaled(crop((955, 615, 1120, 710)), 0.15))
save("grass", scaled(crop((955, 750, 1120, 840)), 0.15))
save("tuft", scaled(crop((970, 870, 1120, 940)), 0.14))

OTH = {"sign": (30, 140), "crate": (185, 290), "chest": (585, 690), "rock": (715, 815),
       "barrel": (845, 930), "star": (960, 1055), "flag": (1100, 1205)}
for n, (x0, x1) in OTH.items():
    im = crop((x0, 1140, x1, 1250))
    save(n, scaled(im, 16.0 / im.width if n in ("chest", "star", "crate") else 0.17))

save("hud_heart", scaled(crop((25, 1020, 85, 1078)), 0.17))
save("hud_coin", scaled(crop((275, 1015, 335, 1078)), 0.17))
save("btn_left", resize(crop((790, 1018, 890, 1082)), 52, 30))
save("btn_right", resize(crop((918, 1018, 1008, 1082)), 52, 30))
save("btn_jump", resize(crop((1058, 1020, 1198, 1080)), 96, 30))
print("ok", len(os.listdir(OUT)))
