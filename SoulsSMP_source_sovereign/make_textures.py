"""Builds the resource pack zip.

  python3 make_textures.py                        uses the stand-in gems
  python3 make_textures.py --reference gems.png   cuts the 8 gems out of your image
      The gems are read left to right, top to bottom, in this order unless --order is given:
      frost,tuft,determination,speed,life,tide,flame,ward
Needs Pillow (pip install pillow).
"""
import argparse, json, math, shutil, zipfile
from pathlib import Path
from PIL import Image

HERE = Path(__file__).parent
SOULS = {'frost': '55EFFF', 'tuft': 'DCF4FF', 'determination': 'D92745', 'speed': '347BFF',
         'life': '25D878', 'tide': '169C9E', 'flame': 'FF9638', 'ward': '9A8CFF'}
GEM = ["................", "......oooo......", ".....ollmmo.....", "....olwlmmmo....",
       "...olwllmmmmo...", "..olllllmmmmdo..", "..ollllmmmmddo..", "..olllmmmmdddo..",
       "..ommmmmmddddo..", "..ommmmmddddso..", "...ommmddddso...", "....omddddso....",
       ".....oddsso.....", "......osso......", ".......oo.......", "................"]

def rgb(h): return tuple(int(h[i:i+2], 16) for i in (0, 2, 4))
def mix(a, b, t): return tuple(round(x + (y - x) * t) for x, y in zip(a, b))

def stand_in(color):
    shade = {'o': mix(color, (0, 0, 0), .55), 'w': (255, 255, 255), 'l': mix(color, (255, 255, 255), .45),
             'm': color, 'd': mix(color, (0, 0, 0), .2), 's': mix(color, (0, 0, 0), .38)}
    im = Image.new('RGBA', (16, 16))
    for y, row in enumerate(GEM):
        for x, ch in enumerate(row):
            if ch in shade: im.putpixel((x, y), shade[ch] + (255,))
    return im

def is_background(p, corner):
    return p[3] < 20 or sum(abs(a - b) for a, b in zip(p[:3], corner[:3])) < 30

def cut_gems(path):
    """Finds the 8 largest separate shapes and scales each to fit 16x16."""
    src = Image.open(path).convert('RGBA'); w, h = src.size; corner = src.getpixel((0, 0))
    todo = {(x, y) for x in range(w) for y in range(h) if not is_background(src.getpixel((x, y)), corner)}
    shapes = []
    while todo:
        first = todo.pop(); stack = [first]; shape = [first]
        while stack:
            x, y = stack.pop()
            for q in ((x+1, y), (x-1, y), (x, y+1), (x, y-1)):
                if q in todo: todo.remove(q); stack.append(q); shape.append(q)
        shapes.append(shape)
    shapes = sorted(shapes, key=len, reverse=True)[:8]
    if len(shapes) != 8: raise SystemExit('Could not find 8 separate gems on a plain background.')
    boxes = [(min(p[0] for p in s), min(p[1] for p in s), max(p[0] for p in s)+1, max(p[1] for p in s)+1, set(s)) for s in shapes]
    height = sorted(b[3]-b[1] for b in boxes)[4]
    boxes.sort(key=lambda b: (round((b[1]+b[3]) / 2 / height), b[0]))
    gems = []
    for x0, y0, x1, y1, pixels in boxes:
        gem = Image.new('RGBA', (x1-x0, y1-y0))
        for x, y in pixels: gem.putpixel((x-x0, y-y0), src.getpixel((x, y)))
        k = min(1, 16 / max(gem.size))
        gem = gem.resize((max(1, round(gem.width*k)), max(1, round(gem.height*k))), Image.NEAREST)
        out = Image.new('RGBA', (16, 16)); out.paste(gem, ((16-gem.width)//2, (16-gem.height)//2))
        gems.append(out)
    return gems

CRACKS = [[(8,2),(8,3),(7,4)], [(7,5),(8,6),(9,7),(5,6),(4,7)], [(9,8),(8,9),(8,10),(6,7),(5,8)],
          [(10,6),(11,7),(7,11),(6,9),(9,5)], [(7,7),(8,8),(6,10),(9,10)]]

def gone(x, y, stage):
    """Pieces missing at each stage; every stage includes the ones before."""
    tests = [(2, lambda: x + y >= 21 and x >= 11),
             (2, lambda: x <= 4 and y <= 5),
             (3, lambda: x >= 10 and y <= 6),
             (3, lambda: x <= 4 and y >= 9),
             (4, lambda: x >= 9 and y >= 8),
             (4, lambda: y <= 3),
             (5, lambda: y <= 7 or x >= 10 or x <= 3)]
    return any(stage >= s and t() for s, t in tests)

def shattered(gem, stage):
    out = Image.new('RGBA', (16, 16))
    cracked = {p for group in CRACKS[:stage] for p in group}
    for y in range(16):
        for x in range(16):
            p = gem.getpixel((x, y))
            if not p[3] or gone(x, y, stage): continue
            grey = .3*p[0] + .59*p[1] + .11*p[2]
            c = mix((grey,)*3, p[:3], .25)           # grey, keeping a little colour
            if (x, y) in cracked: c = mix(c, (20, 20, 26), .8)
            out.putpixel((x, y), c + (p[3],))
    return out

def shard():
    """The supplied 16x16 sprite with a cyan glint sweeping across it."""
    src = Image.open(HERE / 'art' / 'soul_shard.png').convert('RGBA')
    base = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            p = src.getpixel((int((x+.5)*src.width/16), int((y+.5)*src.height/16)))
            if p[3] > 20 and min(p[:3]) <= 245: base.putpixel((x, y), p[:3] + (255,))
    frames = 40
    strip = Image.new('RGBA', (16, 16*frames)); shots = []
    for f in range(frames):
        im = base.copy()
        for y in range(16):
            for x in range(16):
                p = base.getpixel((x, y))
                if not p[3]: continue
                k = 0
                for offset, width, power in ((0, 3.2, .7), (14, 2.0, .45)):
                    d = (x + y*.8 - f - offset) % 40
                    k = max(k, power * max(0, 1 - min(d, 40-d) / width))
                im.putpixel((x, y), mix(p[:3], (205, 255, 252), k) + (255,))
        strip.paste(im, (0, 16*f)); shots.append(im)
    return base, strip, shots

# ---------------------------------------------------------------- Soul Reforger (recipe-book style, teal)
BOOK = {'O': (9, 34, 44), 'S': (14, 84, 96), 'D': (19, 124, 134), 'M': (31, 168, 170), 'L': (79, 216, 207),
        'H': (176, 255, 241), 'P': (242, 251, 252), 'G': (176, 204, 212), 'W': (255, 255, 255), 'C': (64, 232, 255)}

def reforger_book():
    """A closed recipe book: teal cover, white pages along the bottom and right, a glowing soul gem on the front."""
    im = Image.new('RGBA', (16, 16))
    def rect(x0, y0, x1, y1, ch):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1): im.putpixel((x, y), BOOK[ch] + (255,))
    rect(1, 1, 14, 14, 'O')                 # outline
    rect(2, 2, 12, 11, 'M')                 # cover
    rect(2, 2, 4, 11, 'D'); rect(4, 2, 4, 11, 'S')      # spine
    rect(5, 2, 12, 2, 'L'); rect(2, 2, 3, 2, 'M')       # lit top edge
    rect(5, 11, 12, 11, 'D')                # shaded bottom edge of the cover
    rect(13, 2, 13, 12, 'P'); rect(13, 4, 13, 4, 'G'); rect(13, 8, 13, 8, 'G')   # page edge, right
    rect(2, 12, 13, 13, 'P'); rect(2, 13, 13, 13, 'G'); rect(3, 12, 3, 12, 'G')  # page edge, bottom
    for x, y in ((5, 3), (12, 3), (5, 10), (12, 10)): im.putpixel((x, y), BOOK['H'] + (255,))   # corner studs
    gem = ["....H....", "...LHL...", "..LHWCL..", ".LHWCCDL.", "..LCCDD..", "...LDD...", "....D...."]
    for j, row in enumerate(gem):
        for i, ch in enumerate(row):
            if ch != '.': im.putpixel((4 + i - 0 + 0, 3 + j), BOOK[ch] + (255,)) if 0 <= 4 + i < 16 else None
    for x, y in ((1, 1), (14, 1), (1, 14), (14, 14)): im.putpixel((x, y), (0, 0, 0, 0))   # rounded corners:
    for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)): im.putpixel((x, y), BOOK['O'] + (255,))   # a stepped, curved outline
    return im

def split_halves(gem):
    """Cuts a Soul texture along a jagged line into two pieces (a = left, b = right) with dark edges."""
    cut = [8, 9, 7, 8, 9, 8, 7, 8, 9, 8, 7, 8, 9, 8, 7, 8]
    a = Image.new('RGBA', (16, 16)); b = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            p = gem.getpixel((x, y))
            if not p[3]: continue
            if x < cut[y]:
                edge = x == cut[y] - 1
                a.putpixel((x, y), (mix(p[:3], (10, 10, 16), .55) if edge else p[:3]) + (255,))
            else:
                edge = x == cut[y]
                b.putpixel((x, y), (mix(p[:3], (10, 10, 16), .55) if edge else p[:3]) + (255,))
    return a, b

def flat_model(name, disp):
    """A paper-thin 2D sprite: one flat quad (both sides), no extruded edge in hand or on the ground."""
    face = {'uv': [0, 0, 16, 16], 'texture': '#layer0'}
    return {'textures': {'layer0': f'soulssmp:item/{name}', 'particle': f'soulssmp:item/{name}'},
            'elements': [{'from': [0, 0, 8], 'to': [16, 16, 8], 'faces': {'north': dict(face, uv=[16, 0, 0, 16]), 'south': dict(face)}}],   # the back is the mirror image, like one sheet
            'gui_light': 'front', 'display': disp}

def display(scale, gui_scale):
    """Vanilla flat-item transforms with the size multiplied. 1.0 = normal size."""
    def t(rot, move, base, k=scale): return {'rotation': rot, 'translation': move, 'scale': [round(base * k, 3)] * 3}
    return {
        'gui': t([0, 0, 0], [0, 0, 0], 1.0, gui_scale),
        'ground': t([0, 0, 0], [0, 2, 0], 0.5),
        'fixed': t([0, 180, 0], [0, 0, 0], 1.0),
        'on_shelf': t([0, 180, 0], [0, 0, 0], 1.0),
        'thirdperson_righthand': t([0, 0, 0], [0, 3, 1], 0.55),
        'thirdperson_lefthand': t([0, 0, 0], [0, 3, 1], 0.55),
        'firstperson_righthand': t([0, -90, 25], [1.13, 3.2, 1.13], 0.68),
        'firstperson_lefthand': t([0, 90, -25], [1.13, 3.2, 1.13], 0.68),
    }

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--scale', type=float, default=0.7, help='size in hand, on the ground and in frames (1.0 = normal)')
    ap.add_argument('--gui-scale', type=float, default=0.85, help='size in inventory slots (1.0 = normal)')
    ap.add_argument('--reference'); ap.add_argument('--order', default=','.join(SOULS))
    ap.add_argument('--out', default=str(HERE))
    global args
    args = ap.parse_args()
    order = args.order.split(',')
    if sorted(order) != sorted(SOULS): raise SystemExit('--order must list each soul once.')
    gems = dict(zip(order, cut_gems(args.reference))) if args.reference else {n: stand_in(rgb(c)) for n, c in SOULS.items()}
    pack = HERE / 'resourcepack'; shutil.rmtree(pack, ignore_errors=True)

    def put(path, data):
        target = pack / path; target.parent.mkdir(parents=True, exist_ok=True)
        if isinstance(data, Image.Image): data.save(target)
        else: target.write_text(json.dumps(data, indent=1), encoding='utf-8')

    def item(name, image, flat=False):
        put(f'assets/soulssmp/textures/item/{name}.png', image)
        model = {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'soulssmp:item/{name}'},
                 'display': display(args.scale, args.gui_scale)}
        if flat: model = flat_model(name, model['display'])
        put(f'assets/soulssmp/models/item/{name}.json', model)
        put(f'assets/soulssmp/items/{name}.json', {'model': {'type': 'minecraft:model', 'model': f'soulssmp:item/{name}'}})

    put('pack.mcmeta', {'pack': {'description': '§bSouls SMP', 'min_format': 75, 'max_format': 75}})
    base, strip, shots = shard()
    item('soul_shard', strip)
    put('assets/soulssmp/textures/item/soul_shard.png.mcmeta', {'animation': {'frametime': 2, 'interpolate': True}})
    put('pack.png', base.resize((128, 128), Image.NEAREST))
    item('soul_reforger', reforger_book(), flat=True)
    sheet = Image.new('RGBA', (16*8, 16*6), (20, 22, 28, 255))
    for i, name in enumerate(SOULS):
        item(f'{name}_soul', gems[name]); sheet.alpha_composite(gems[name], (i*16, 0))
        half_a, half_b = split_halves(gems[name])           # used by the Soul Reforger animation
        item(f'{name}_half_a', half_a); item(f'{name}_half_b', half_b)
        for stage in range(1, 6):
            image = shattered(gems[name], stage)
            item(f'{name}_soul_{stage}', image); sheet.alpha_composite(image, (i*16, stage*16))
    import make_particles; make_particles.build(pack)       # custom Soul particle textures + definitions
    import make_sovereign; make_sovereign.build(pack)       # Soul Sovereign star, fonts, sounds and blessed Soul models
    out = Path(args.out)
    with zipfile.ZipFile(out / 'SoulsSMP_ResourcePack.zip', 'w', zipfile.ZIP_DEFLATED) as z:
        for f in sorted(pack.rglob('*')):
            if f.is_file(): z.write(f, f.relative_to(pack).as_posix())
    sheet.resize((sheet.width*6, sheet.height*6), Image.NEAREST).save(out / 'SoulsSMP_textures.png')
    big = [Image.alpha_composite(Image.new('RGBA', (16, 16), (20, 22, 28, 255)), s).resize((192, 192), Image.NEAREST) for s in shots]
    big[0].save(out / 'SoulShard_preview.gif', save_all=True, append_images=big[1:], duration=100, loop=0)
    print('Built', out / 'SoulsSMP_ResourcePack.zip')

if __name__ == '__main__':
    main()
