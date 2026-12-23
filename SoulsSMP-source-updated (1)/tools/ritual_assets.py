"""Restoration Ritual textures and models. Called by generate_pack.py (needs Pillow)."""
import math, random
from PIL import Image

GOLD = [(255, 250, 205), (255, 214, 64), (201, 140, 16)]
RED = [(255, 190, 170), (226, 38, 38), (130, 6, 16)]

def sparkle(colors, f):
    im = Image.new("RGBA", (16, 16))
    r = [2, 3, 5, 6, 5, 4, 3, 2][f]
    for k in range(r):
        c = colors[min(2, k * 3 // r)]
        for x, y in ((7 + k, 7), (8 - k - 1, 7), (7, 7 + k), (7, 7 - k), (8, 8 + k), (8, 8 - k - 1)):
            im.putpixel((x, y), c + (255,))
    for x, y in ((7, 7), (8, 7), (7, 8), (8, 8)):
        im.putpixel((x, y), colors[0] + (255,))
    return im

def rune(colors, f):
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            d = abs(x - 7.5) + abs(y - 7.5)
            if d <= 6:
                im.putpixel((x, y), colors[2 if d > 4 else 0 if d <= 1 + f % 4 // 2 else 1] + (255,))
    return im

def burst(colors, f):
    im = Image.new("RGBA", (16, 16))
    radius = 1.5 + f * 0.9
    rnd = random.Random(f)
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            if abs(d - radius) < 0.9 and rnd.random() > f / 10:
                im.putpixel((x, y), colors[min(2, f // 3)] + (255,))
    return im

def beam(colors, f):
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            v = (y + f * 2 + (x // 3) * 5) % 16
            im.putpixel((x, y), colors[0 if v < 3 else 1 if v < 11 else 2] + (255,))
    return im

def build(root, image, write, tools):
    base = "assets/soulssmp"
    def flat(name, frames, frametime=2):
        strip = Image.new("RGBA", (16, 16 * len(frames)))
        for i, im in enumerate(frames):
            strip.paste(im, (0, 16 * i))
        image(f"{base}/textures/item/{name}.png", strip)
        if len(frames) > 1:
            write(f"{base}/textures/item/{name}.png.mcmeta", {"animation": {"frametime": frametime}})
    def definition(name, model):
        write(f"{base}/models/item/{name}.json", model)
        write(f"{base}/items/{name}.json", {"model": {"type": "minecraft:model", "model": f"soulssmp:item/{name}"}})
    def sprite(name, frames, frametime=2):
        flat(name, frames, frametime)
        definition(name, {"parent": "minecraft:item/generated", "textures": {"layer0": f"soulssmp:item/{name}"}})

    sprite("restoration_book", [Image.open(tools / "restoration_book.png").convert("RGBA")])
    page = Image.new("RGBA", (16, 16))
    for y in range(3, 13):
        for x in range(4, 12):
            page.putpixel((x, y), (150, 150, 140, 255) if y % 3 == 0 and 5 < x < 11 else (236, 234, 222, 255))
    sprite("fx_page", [page])
    for tone, colors in (("gold", GOLD), ("red", RED)):
        sprite(f"fx_{tone}", [sparkle(colors, f) for f in range(8)])
        sprite(f"fx_ring_{tone}", [rune(colors, f) for f in range(8)], 4)
        sprite(f"fx_burst_{tone}", [burst(colors, f) for f in range(8)], 1)
        flat(f"beam_{tone}", [beam(colors, f) for f in range(8)])
        face = {"uv": [0, 0, 16, 16], "texture": "#b"}
        definition(f"beam_{tone}", {"textures": {"b": f"soulssmp:item/beam_{tone}", "particle": f"soulssmp:item/beam_{tone}"},
            "elements": [{"from": [6, 0, 6], "to": [10, 16, 10], "light_emission": 15,
                          "faces": {s: face for s in ("north", "south", "east", "west")}}]})
