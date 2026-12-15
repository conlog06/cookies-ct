#!/usr/bin/env python3
"""Baut das Cookies-Resourcepack (Pixel-Art per Code) → resourcepack/ und src/main/resources/cookies-pack.zip."""
import json, os, random, zipfile, shutil, sys
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "resourcepack")
ZIP = os.path.join(ROOT, "src", "main", "resources", "cookies-pack.zip")

DOUGH = [(214, 160, 92), (201, 145, 78), (226, 176, 108), (190, 133, 70)]
CHOC = [(74, 44, 28), (92, 56, 34), (60, 35, 22)]
EDGE = (150, 98, 52)
OUTL = (96, 60, 30)
T = (0, 0, 0, 0)


def img():
    return Image.new("RGBA", (16, 16), T)


def put(im, x, y, c):
    if 0 <= x < 16 and 0 <= y < 16:
        im.putpixel((x, y), c + ((255,) if len(c) == 3 else ()))


def disc(im, cx, cy, r, fill, edge=None, seed=1, chips=()):
    rnd = random.Random(seed)
    for y in range(16):
        for x in range(16):
            d = ((x + 0.5 - cx) ** 2 + (y + 0.5 - cy) ** 2) ** 0.5
            if d <= r:
                c = fill[rnd.randrange(len(fill))]
                if edge and d > r - 1.1:
                    c = edge
                put(im, x, y, c)
            elif d <= r + 0.7 and edge:
                put(im, x, y, OUTL)
    for (x, y) in chips:
        put(im, x, y, CHOC[(x + y) % len(CHOC)])
        put(im, x + 1, y, CHOC[(x * y) % len(CHOC)])


def cookie(gold=False):
    im = img()
    fill = [(255, 214, 102), (250, 200, 80), (255, 226, 130)] if gold else DOUGH
    edge = (214, 160, 40) if gold else EDGE
    disc(im, 8, 8, 6.6, fill, edge, 3, chips=[(5, 5), (9, 4), (6, 9), (10, 10), (11, 7), (4, 11)] if not gold else [])
    if gold:
        for (x, y) in [(5, 5), (10, 6), (7, 10)]:
            put(im, x, y, (255, 250, 220))
    return im


def cookie_block():
    im = Image.new("RGBA", (16, 16))
    rnd = random.Random(7)
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), DOUGH[rnd.randrange(len(DOUGH))] + (255,))
    for (x, y) in [(2, 2), (7, 1), (12, 3), (4, 7), (10, 8), (13, 12), (2, 12), (7, 13), (9, 4), (5, 10)]:
        for dx, dy in [(0, 0), (1, 0), (0, 1)]:
            put(im, x + dx, y + dy, CHOC[(x + y + dx) % 3])
    for i in range(16):  # Backrand
        for (x, y) in [(i, 0), (i, 15), (0, i), (15, i)]:
            put(im, x, y, EDGE)
    return im


def machine(kind):
    im = img()
    if kind == "plant":
        for y in range(11, 15):
            for x in range(4, 12):
                put(im, x, y, (139, 90, 60) if y > 11 else (110, 70, 45))
        for (x, y, c) in [(7, 10, (60, 140, 60)), (8, 9, (60, 140, 60)), (8, 8, (70, 160, 70)), (7, 7, (70, 160, 70)), (8, 6, (80, 170, 80))]:
            put(im, x, y, c)
        disc(im, 10.5, 5.5, 3, DOUGH, EDGE, 2, chips=[(9, 5)])
        disc(im, 5, 5, 2.3, DOUGH, EDGE, 4, chips=[(4, 5)])
    elif kind == "oven":
        for y in range(3, 15):
            for x in range(2, 14):
                put(im, x, y, (120, 120, 125) if (x + y) % 5 else (100, 100, 106))
        for y in range(8, 13):
            for x in range(5, 11):
                put(im, x, y, (255, 140, 40) if y > 10 else (40, 30, 30))
        for x in range(6, 10):
            put(im, x, 11, (255, 200, 80))
        for y in range(0, 3):
            put(im, 11, y, (90, 90, 95))
    elif kind == "factory":
        for y in range(7, 15):
            for x in range(1, 15):
                put(im, x, y, (170, 74, 60) if (y % 3) else (140, 60, 48))
        for x in range(2, 14, 4):
            for y in range(9, 12):
                put(im, x, y, (255, 214, 102))
                put(im, x + 1, y, (255, 214, 102))
        for y in range(1, 7):
            put(im, 12, y, (120, 50, 40)); put(im, 13, y, (120, 50, 40))
        put(im, 12, 0, (200, 200, 200)); put(im, 14, 0, (220, 220, 220))
    elif kind == "drill":
        for y in range(10, 15):
            for x in range(3, 13):
                put(im, x, y, (150, 155, 160))
        for i in range(8):
            for x in range(6 - i // 3, 10 + i // 3):
                if 0 <= 9 - i:
                    put(im, x, 9 - i, (90, 95, 100) if i % 2 else (190, 195, 200))
        put(im, 7, 1, (255, 214, 102)); put(im, 8, 1, (255, 214, 102))
    elif kind == "shrine":
        for y in range(12, 15):
            for x in range(2, 14):
                put(im, x, y, (150, 100, 190))
        for y in range(4, 12):
            for x in range(6, 10):
                put(im, x, y, (190, 140, 230) if (x + y) % 2 else (170, 120, 210))
        disc(im, 8, 3.5, 2.6, [(255, 214, 102), (255, 230, 150)], (220, 170, 60), 5)
        for (x, y) in [(3, 3), (12, 2), (2, 8), (13, 9)]:
            put(im, x, y, (255, 250, 200))
    return im


def bridge_egg():
    im = img()
    disc(im, 8, 9, 5, [(245, 235, 210), (235, 222, 195)], (200, 180, 140), 9)
    for x in range(4, 13):
        put(im, x, 9, (214, 160, 92))
        put(im, x, 10, (190, 133, 70))
    return im


def rescue():
    im = img()
    for y in range(9, 13):
        for x in range(1, 15):
            put(im, x, y, (120, 200, 90) if (x + y) % 3 else (90, 170, 70))
    for y in range(2, 9):
        put(im, 7, y, (200, 200, 200)); put(im, 8, y, (230, 230, 230))
    for x in range(5, 11):
        put(im, x, 2, (230, 230, 230))
    return im


def bomb():
    im = img()
    disc(im, 8, 9, 5.5, [(70, 45, 30), (85, 55, 35)], (50, 30, 20), 11)
    for (x, y) in [(6, 7), (9, 10), (10, 7)]:
        put(im, x, y, (214, 160, 92))
    for y in range(1, 4):
        put(im, 9, y, (120, 120, 120))
    put(im, 10, 0, (255, 160, 40)); put(im, 9, 0, (255, 220, 80))
    return im


def save(im, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    im.save(path)


def main():
    if os.path.isdir(OUT):
        shutil.rmtree(OUT)
    a = os.path.join(OUT, "assets")
    save(cookie(), f"{a}/minecraft/textures/item/cookie.png")
    save(cookie_block(), f"{a}/minecraft/textures/block/brown_glazed_terracotta.png")
    custom = {
        "golden_cookie": cookie(True),
        "machine_plant": machine("plant"), "machine_oven": machine("oven"), "machine_factory": machine("factory"),
        "machine_drill": machine("drill"), "machine_shrine": machine("shrine"),
        "bridge_egg": bridge_egg(), "rescue_platform": rescue(), "cookie_bomb": bomb(),
    }
    for name, im in custom.items():
        save(im, f"{a}/cookies/textures/item/{name}.png")
        os.makedirs(f"{a}/cookies/models/item", exist_ok=True)
        os.makedirs(f"{a}/cookies/items", exist_ok=True)
        json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": f"cookies:item/{name}"}},
                  open(f"{a}/cookies/models/item/{name}.json", "w"), indent=2)
        json.dump({"model": {"type": "minecraft:model", "model": f"cookies:item/{name}"}},
                  open(f"{a}/cookies/items/{name}.json", "w"), indent=2)
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import build_sounds
    length = build_sounds.build(a)
    print("Musik:", round(length, 1), "s")
    icon = cookie().resize((128, 128), Image.NEAREST)
    save(icon, f"{OUT}/pack.png")
    meta = {"pack": {"description": "§6§lCookies §7– Texturen für CrafterTeam", "pack_format": 46,
                     "supported_formats": {"min_inclusive": 46, "max_inclusive": 999}, "min_format": 46, "max_format": 999}}
    json.dump(meta, open(f"{OUT}/pack.mcmeta", "w", encoding="utf-8"), indent=2, ensure_ascii=False)
    os.makedirs(os.path.dirname(ZIP), exist_ok=True)
    with zipfile.ZipFile(ZIP, "w", zipfile.ZIP_DEFLATED) as z:
        for base, _, files in sorted(os.walk(OUT)):
            for f in sorted(files):
                full = os.path.join(base, f)
                info = zipfile.ZipInfo(os.path.relpath(full, OUT).replace(os.sep, "/"), date_time=(2026, 1, 1, 0, 0, 0))
                info.compress_type = zipfile.ZIP_DEFLATED
                z.writestr(info, open(full, "rb").read())
    print("ok", ZIP, os.path.getsize(ZIP))


if __name__ == "__main__":
    main()
