"""Builds the resource pack. Run: python3 tools/generate_pack.py <output-dir>  (needs Pillow)."""
import json, math, random, sys, zipfile, hashlib, pathlib
from PIL import Image
import ritual_assets

# The crystal silhouette of the reference sprite. A outline, F shaded outline, D highlight,
# C light, B mid, E dark, G and H shade.
SHAPE = """
................
.......AA.......
.....AABCA......
....ACCBBCA.....
...ACCBBCBCA....
...ADBBCDBBA....
...AEDCDDCBDF...
....ABDDDDDBF...
....AEBDDDEGF...
.....AEGDDEF....
.....FGGDEF.....
......FHEHF.....
......FHBF......
.......FHF......
........F.......
................
""".split()
N = 16  # frames
ORDER = ["flame", "tide", "tuft", "withered", "speed", "strength", "frost", "life", "sculk"]
#        outline, shade, dark, mid, light, highlight, glint, accent
PALETTE = {
    "flame":    ("8A2E05", "D35A0A", "E86C0C", "FF8C1A", "FFA53A", "FFE08A", "FFD27A", "FFD23A"),
    "tide":     ("1F5E86", "3A9BC9", "43ACDC", "5FC4EE", "7FD6FF", "C6F0FF", "D6F6FF", "E8FBFF"),
    "tuft":     ("8A93A3", "BCC4D0", "CDD4DE", "E2E7EE", "F3F6F9", "FFFFFF", "FFFFFF", "DDEBFF"),
    "withered": ("0A0607", "1C0D11", "150B0E", "241216", "33181E", "5A1F27", "8C2A38", "6E1420"),
    "speed":    ("8A6A05", "D6A90C", "E8BD10", "FFD91F", "FFE84A", "FFF9B8", "FFF7A0", "FFFFE0"),
    "strength": ("5E070B", "9E0F15", "B81218", "DA1F26", "F23A3F", "FF9092", "FF8A8C", "FF5A2A"),
    "frost":    ("4E7F9E", "8FC3DE", "9ED2EC", "BDE6F8", "D9F3FF", "FFFFFF", "FFFFFF", "F0FCFF"),
    "life":     ("14591C", "247F2D", "2E9A37", "45C94F", "6FE172", "C9FFC0", "C4FFB8", "A8E63A"),
    "sculk":    ("021A20", "05343C", "073F48", "0A5C63", "0E7C80", "29DFEB", "6FF6FF", "29DFEB"),
}

def rgb(h, a=255):
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)

def inside(x, y):
    return 0 <= x < 16 and 0 <= y < 16 and SHAPE[y][x] != "."

def ring(x, y):
    """True for an empty pixel touching the soul."""
    return not inside(x, y) and any(inside(x + dx, y + dy) for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))

def frame(name, f, stage=0):
    out, shade, dark, mid, light, high, glint, accent = PALETTE[name]
    tone = dict(A=out, F=out, D=high, C=light, B=mid, E=dark, G=shade, H=shade)
    im = Image.new("RGBA", (16, 16))
    def put(x, y, c, a=255, over=False):
        x, y = int(x), int(y)
        if 0 <= x < 16 and 0 <= y < 16 and (over or not inside(x, y)):
            im.putpixel((x, y), rgb(c, a))
    for y in range(16):
        for x in range(16):
            if inside(x, y):
                put(x, y, tone[SHAPE[y][x]], over=True)
    t = f / N * 2 * math.pi
    rnd = random.Random(f // 2 * 31 + len(name))

    if name == "flame":
        for i, x in enumerate(range(3, 12)):
            h = int(2 + 1.6 * math.sin(t * 2 + i * 1.7))
            top = next(y for y in range(16) if inside(x, y))
            for k in range(1, h + 1):
                put(x, top - k, [accent, mid, shade, shade][min(k - 1, 3)], 255 - 40 * k)
        for x, phase in ((1, 0), (13, 7), (11, 11)):
            put(x, 14 - (f + phase) % N * 0.8, accent, 230)
    elif name == "tide":
        for y in range(16):
            for x in range(16):
                if inside(x, y) and SHAPE[y][x] not in "AF" and (x + int(round(1.5 * math.sin(t + y * 0.8))) + y * 2 - f) % 8 == 0:
                    put(x, y, high, over=True)
        for x in range(1, 15):
            put(x, 14.5 + math.sin(t + x * 0.9), mid if x % 3 else high, 200)
    elif name == "tuft":
        for row, phase, length in ((3, 0, 4), (8, 6, 3), (13, 11, 4)):
            start = (f + phase) % N * 1.5 - 5
            for k in range(length):
                put(start + k, row + (1 if k == length - 1 else 0), accent, 110 + 40 * k)
    elif name == "withered":
        for y in range(16):
            for x in range(16):
                if ring(x, y) and math.sin(x * 1.9 + y * 1.3 - t) > 0.2:
                    put(x, y, accent, 170)
        for x, phase in ((2, 0), (7, 5), (12, 10), (10, 13)):
            k = (f + phase) % N
            put(x + math.sin(t + x), 13 - k * 0.8, accent, max(40, 220 - 12 * k))
        put(5, 6, "B0283A", over=True); put(9, 6, "B0283A", over=True)
    elif name == "speed":
        for _ in range(2):
            x, y = rnd.choice([(1, 3), (12, 2), (1, 9), (12, 10), (10, 13), (3, 12)])
            for dx, dy in ((0, 0), (1, 1), (0, 2), (1, 3))[: 3 + f % 2]:
                put(x + dx, y + dy - 1, accent if (dy + f) % 2 else mid)
    elif name == "strength":
        beat = 0.5 + 0.5 * math.sin(t * 2)
        for y in range(16):
            for x in range(16):
                if ring(x, y):
                    put(x, y, accent, int(40 + 170 * beat))
        for i in range(6):
            a = i / 6 * 2 * math.pi + t / 2
            r = 6.5 + beat
            put(7.5 + r * math.cos(a), 7.5 + r * math.sin(a), mid, 220)
    elif name == "frost":
        for x, y, d in ((4, 3, (-1, -1)), (10, 3, (1, -1)), (12, 8, (1, 0)), (3, 7, (-1, 0))):
            grow = 1 + (f // 4 + x) % 2
            for k in range(1, grow + 1):
                put(x + d[0] * k, y + d[1] * k, high if k == grow else mid)
        for x, phase in ((2, 0), (12, 6), (14, 11)):
            y = (f + phase) % N
            put(x, y, high, 230)
        sx, sy = [(5, 4), (10, 6), (7, 11), (8, 3)][f // 4]
        put(sx, sy, "FFFFFF", over=True)
    elif name == "life":
        for i in range(4):
            a = t + i * math.pi / 2
            x, y = 7.5 + 6.5 * math.cos(a), 7.5 + 6.5 * math.sin(a)
            put(x, y, accent); put(x + 1, y - 1, high, 220)
        put(7 + f // 8, 0, accent); put(5, 1, mid); put(10, 1, accent)
    elif name == "sculk":
        beat = f in (0, 1, 4, 5)  # lub-dub, then rest
        for y in range(16):
            for x in range(16):
                if ring(x, y) and beat:
                    put(x, y, accent, 220 if f in (0, 4) else 130)
        for x, y in ((4, 2), (3, 1), (2, 1), (2, 0), (10, 2), (11, 1), (12, 1), (12, 0)):
            put(x, y, out if y else accent, over=True)
        for i, (x, y) in enumerate(((6, 4), (9, 7), (7, 10), (5, 8), (9, 4))):
            put(x, y, accent if (f + i * 3) % 8 < 3 or beat else mid, over=True)

    if stage:
        damage(im, name, stage)

    # Soul-coloured glint: a diagonal shimmer that crosses the sprite once per loop.
    sweep = f * 3 - 4
    for y in range(16):
        for x in range(16):
            d = abs(x + y - sweep)
            p = im.getpixel((x, y))
            if p[3] and d <= 2 and (x, y) not in cracked(stage):
                w = (0.65, 0.4, 0.2)[d] * (1 if not stage else 0.7)
                g = rgb(glint)
                im.putpixel((x, y), tuple(int(p[i] * (1 - w) + g[i] * w) for i in range(3)) + (p[3],))
    return im

# Damage stages: 1 = 4/10, 2 = 3/10, 3 = 2/10, 4 = 1/10. Each list adds to the ones before it.
CRACKS = [[(9, 3), (8, 4), (8, 5), (7, 6)],
          [(7, 7), (8, 8), (8, 9), (9, 10)],
          [(4, 6), (5, 7), (6, 7), (8, 10), (7, 11)],
          [(5, 3), (5, 4), (10, 8), (11, 7), (6, 10), (5, 10)]]
MISSING = [[],
           [(12, 6), (12, 7), (11, 7), (3, 6)],
           [(7, 1), (8, 1), (8, 2), (12, 8), (11, 8), (4, 9), (5, 9), (8, 14)],
           [(3, 4), (3, 5), (4, 5), (4, 4), (11, 3), (11, 4), (10, 4), (6, 12), (7, 13), (6, 11),
            (10, 10), (10, 11), (9, 11)]]
GREY = (0, 0.35, 0.55, 0.75, 0.85)
FADE = (1, 0.7, 0.5, 0.3, 0.15)  # how much of each soul's aura is left

def cracked(stage):
    return {p for layer in CRACKS[:stage] for p in layer}

def damage(im, name, stage):
    out, shade, dark, mid, light, high, glint, accent = PALETTE[name]
    # Cracks take the soul's own shade (Withered uses its dark red), never plain black.
    crack = rgb("B0405A") if name == "withered" else tuple(int(v * 0.7) for v in rgb(shade)[:3]) + (255,)
    gone = {p for layer in MISSING[:stage] for p in layer}
    for y in range(16):
        for x in range(16):
            r, g, b, a = im.getpixel((x, y))
            if not a:
                continue
            if (x, y) in gone:
                im.putpixel((x, y), (0, 0, 0, 0))
                continue
            if (x, y) in cracked(stage) and inside(x, y):
                r, g, b, a = crack
            lum = 0.299 * r + 0.587 * g + 0.114 * b
            k = GREY[stage] * (0.6 if (x, y) in cracked(stage) else 1)
            c = [int(v + (lum - v) * k) for v in (r, g, b)]
            if not inside(x, y):
                a = int(a * FADE[stage])
            im.putpixel((x, y), (*c, a))

ICONS = {
    "flame":    "...#....|..##....|..###.#.|.####.#.|.#oo###.|##oo###.|.#oo##..|..####..",
    "tide":     "...#....|...##...|..####..|..####..|.##o###.|.#o####.|.##o###.|..####..",
    "tuft":     "........|.#####..|......#.|####..#.|.....#..|######..|......#.|...###..",
    "withered": "..####..|.######.|##o##o##|##o##o##|.######.|..#..#..|..####..|..#.#...",
    "speed":    "....###.|...###..|..###...|.#####..|...###..|..##....|..#.....|.#......",
    "strength": "......##|.....###|....###.|#..###..|.####...|..##....|.##.#...|##...#..",
    "frost":    "#..#...#|.#.#..#.|..###...|###o###.|..###...|.#.#..#.|#..#...#|...#....",
    "life":     ".##..##.|####.###|###o####|########|.######.|..####..|...##...|........",
    "sculk":    "#......#|##....##|.#.##.#.|..####..|.##oo##.|.##oo##.|..####..|...##...",
}

def icon(name):
    mid, high = PALETTE[name][3], PALETTE[name][5]
    if name == "withered":
        mid, high = "7A2A36", "FF3048"
    if name == "sculk":
        mid = "12A0A6"
    im = Image.new("RGBA", (8, 8))
    for y, row in enumerate(ICONS[name].split("|")):
        for x, c in enumerate(row):
            if c != ".":
                im.putpixel((x, y), rgb(high if c == "o" else mid))
    return im

def scaled(rotation, translation, scale):
    return {"rotation": rotation, "translation": translation, "scale": [round(scale * 0.9, 3)] * 3}

# Vanilla item/generated transforms (what the Totem of Undying uses), each at 0.9 scale.
DISPLAY = {
    "gui": scaled([0, 0, 0], [0, 0, 0], 1),
    "ground": scaled([0, 0, 0], [0, 2, 0], 0.5),
    "fixed": scaled([0, 180, 0], [0, 0, 0], 1),
    "head": scaled([0, 180, 0], [0, 13, 7], 1),
    "thirdperson_righthand": scaled([0, 0, 0], [0, 3, 1], 0.55),
    "firstperson_righthand": scaled([0, -90, 25], [1.13, 3.2, 1.13], 0.68),
}

def main(out):
    out = pathlib.Path(out); out.mkdir(parents=True, exist_ok=True)
    root = out / "resourcepack"
    def write(path, data):
        p = root / path; p.parent.mkdir(parents=True, exist_ok=True); p.write_text(json.dumps(data, indent=1))
    def image(path, im):
        p = root / path; p.parent.mkdir(parents=True, exist_ok=True); im.save(p)
    write("pack.mcmeta", {"pack": {"description": "Souls SMP", "min_format": [75, 0], "max_format": [75, 0]}})
    def item(sid, strip):
        base = "assets/soulssmp"
        image(f"{base}/textures/item/{sid}.png", strip)
        write(f"{base}/textures/item/{sid}.png.mcmeta", {"animation": {"frametime": 2, "interpolate": False}})
        write(f"{base}/models/item/{sid}.json", {"parent": "minecraft:item/generated",
              "textures": {"layer0": f"soulssmp:item/{sid}"}, "display": DISPLAY if sid != "soul_fragment" else {}})
        write(f"{base}/items/{sid}.json", {"model": {"type": "minecraft:model", "model": f"soulssmp:item/{sid}"}})
    shard = Image.open(pathlib.Path(__file__).with_name("soul_fragment.png")).convert("RGBA")
    strip = Image.new("RGBA", (16, 16 * N))
    for f in range(N):
        im = shard.copy()
        for y in range(16):
            for x in range(16):
                p, d = im.getpixel((x, y)), abs(x + y - (f * 3 - 4))
                if p[3] and d <= 2:
                    w, g = (0.55, 0.36, 0.18)[d], (165, 220, 255)
                    im.putpixel((x, y), tuple(int(p[i] * (1 - w) + g[i] * w) for i in range(3)) + (p[3],))
        strip.paste(im, (0, 16 * f))
    item("soul_fragment", strip)
    providers = []
    for i, name in enumerate(ORDER):
        strip = Image.new("RGBA", (16, 16 * N))
        for f in range(N):
            strip.paste(frame(name, f), (0, 16 * f))
        base = "assets/soulssmp"
        image(f"{base}/textures/item/soul_{name}.png", strip)
        write(f"{base}/textures/item/soul_{name}.png.mcmeta", {"animation": {"frametime": 2, "interpolate": False}})
        write(f"{base}/models/item/soul_{name}.json", {"parent": "minecraft:item/generated",
              "textures": {"layer0": f"soulssmp:item/soul_{name}"}, "display": DISPLAY})
        write(f"{base}/items/soul_{name}.json", {"model": {"type": "minecraft:model", "model": f"soulssmp:item/soul_{name}"}})
        image(f"{base}/textures/font/{name}.png", icon(name))
        for stage in range(1, 5):
            sid = f"soul_{name}_{stage}"
            strip = Image.new("RGBA", (16, 16 * N))
            for f in range(N):
                strip.paste(frame(name, f, stage), (0, 16 * f))
            item(sid, strip)
        providers.append({"type": "bitmap", "file": f"soulssmp:font/{name}.png", "height": 8, "ascent": 7,
                          "chars": [chr(0xE000 + i)]})
    write("assets/soulssmp/font/icons.json", {"providers": providers})
    ritual_assets.build(root, image, write, pathlib.Path(__file__).parent)
    image("pack.png", frame("tide", 8).resize((128, 128), Image.NEAREST))
    z = out / "SoulsSMP-resourcepack.zip"
    with zipfile.ZipFile(z, "w", zipfile.ZIP_DEFLATED) as zf:
        for p in sorted(root.rglob("*")):
            if p.is_file():
                info = zipfile.ZipInfo(p.relative_to(root).as_posix(), (2026, 1, 1, 0, 0, 0))
                zf.writestr(info, p.read_bytes(), zipfile.ZIP_DEFLATED)
    (out / "SoulsSMP-resourcepack.sha1.txt").write_text(hashlib.sha1(z.read_bytes()).hexdigest() + "\n")
    # Preview sheet: several frames of each soul, enlarged.
    sheet = Image.new("RGBA", (8 * 104 + 104, 9 * 104), (58, 58, 62, 255))
    for r, name in enumerate(ORDER):
        for c in range(8):
            sheet.alpha_composite(frame(name, c * 2).resize((96, 96), Image.NEAREST), (c * 104 + 4, r * 104 + 4))
        sheet.alpha_composite(icon(name).resize((64, 64), Image.NEAREST), (8 * 104 + 20, r * 104 + 20))
    sheet.save(out / "preview.png")
    stages = Image.new("RGBA", (6 * 104, 9 * 104), (58, 58, 62, 255))
    for r, name in enumerate(ORDER):
        for stage in range(5):
            stages.alpha_composite(frame(name, 8, stage).resize((96, 96), Image.NEAREST), (stage * 104 + 4, r * 104 + 4))
    stages.alpha_composite(shard.resize((96, 96), Image.NEAREST), (5 * 104 + 4, 4))
    stages.save(out / "stages.png")

if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "build/pack")
