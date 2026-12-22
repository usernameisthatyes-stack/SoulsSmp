"""Soul Sovereign assets for the SoulsSMP resource pack (adds files only, never overwrites existing ones).

  python3 make_sovereign.py <pack folder> [plugin resources folder]

Adds: the flat Sovereign sprite (from art/sovereign_reference.png; normal + anger) and its single-quad model, the anger energy circle, the Sovereign item, the announcement
fonts (serif bitmap font, glow variant, spacer font, anger background), the two typing sounds and sounds.json, and an
animated "blessed" variant of every Soul item (a sweeping shine in that Soul's own colour).
Also writes sovereign_font_widths.json (glyph advances used by the plugin to lay out and centre announcements).
Needs Pillow, numpy and ffmpeg (with libvorbis) for the sounds.
"""
import json, math, re, shutil, subprocess, sys, tempfile, wave
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent
NS = 'assets/soulssmp'

def write_json(path, data):
    path = Path(path); path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=1), encoding='utf-8')

def new_file(path):
    """Refuses to replace a file that already exists in the pack."""
    path = Path(path)
    if path.exists(): raise SystemExit(f'Refusing to overwrite existing pack file: {path}')
    path.parent.mkdir(parents=True, exist_ok=True)
    return path

# ------------------------------------------------------------------ star
NORMAL = [(255,255,255), (250,246,255), (233,221,255), (210,190,252), (186,158,240)]
ANGER  = [(255,240,232), (255,172,150), (238,64,72), (184,22,42), (112,6,22)]

def star(size, bands):
    im = Image.new('RGBA', (size, size)); c = (size - 1) / 2
    p, ld, pd = 0.56, 0.70, 0.90
    for y in range(size):
        for x in range(size):
            dx, dy = (x - c) / (c + .5), (y - c) / (c + .5)
            u, v = (dx + dy) / 1.4142, (dx - dy) / 1.4142
            main = abs(dx) ** p + abs(dy) ** p <= 1
            diag = (abs(u) / ld) ** pd + (abs(v) / (ld * .42)) ** pd <= 1 or (abs(v) / ld) ** pd + (abs(u) / (ld * .42)) ** pd <= 1
            if not (main or diag): continue
            r = math.hypot(dx, dy)
            band = 0 if r < 0.17 else 1 if r < 0.34 else 2 if r < 0.55 else 3 if r < 0.78 else 4
            im.putpixel((x, y), bands[band] + (255,))
    return im

# ------------------------------------------------------------------ the Sovereign sprite (flat, always faces the viewer)
import colorsys
REFERENCE = ROOT / 'art' / 'sovereign_reference.png'

def load_sprite(path, size=64):
    """Reference art -> clean pixel sprite: haze removed, cropped square, box-downscaled, hard (non-blurry) transparent edge."""
    a = np.array(Image.open(path).convert('RGBA')).astype(float)
    a[..., 3] = np.where(a[..., 3] < 30, 0, a[..., 3])
    ys, xs = np.where(a[..., 3] > 0)
    x0, x1, y0, y1 = xs.min(), xs.max() + 1, ys.min(), ys.max() + 1
    side = max(x1 - x0, y1 - y0) + 8
    ox, oy = int((x0 + x1) / 2 - side / 2), int((y0 + y1) / 2 - side / 2)
    canvas = np.zeros((side, side, 4))
    for yy in range(side):
        sy = oy + yy
        if 0 <= sy < a.shape[0]:
            xa, xb = max(0, ox), min(a.shape[1], ox + side)
            canvas[yy, xa - ox:xb - ox] = a[sy, xa:xb]
    canvas[..., :3] *= canvas[..., 3:4] / 255                                  # premultiplied: no dark fringe on the edge
    chans = [np.array(Image.fromarray(canvas[..., i].astype('float32'), mode='F').resize((size, size), Image.BOX)) for i in range(4)]
    out = np.stack(chans, -1); alpha = out[..., 3]
    rgb = np.where(alpha[..., None] > 1, out[..., :3] / np.maximum(alpha[..., None], 1) * 255, 0)
    mask = alpha >= 110
    res = np.zeros((size, size, 4), dtype='uint8')
    res[mask, :3] = np.clip(rgb[mask], 0, 255).astype('uint8'); res[mask, 3] = 255
    return Image.fromarray(res, 'RGBA')

def to_anger(im):
    """Same art, lavender -> crimson / dark red. Only the almost-white core keeps its white."""
    a = np.array(im).astype(float) / 255; out = a.copy()
    for y in range(a.shape[0]):
        for x in range(a.shape[1]):
            if a[y, x, 3] == 0: continue
            h, s, v = colorsys.rgb_to_hsv(*a[y, x, :3])
            if s < 0.08 and v > 0.92: continue                                # the white-hot centre
            s = min(1.0, 0.42 + s * 2.2)                                        # pale lavender is low-saturation: make it properly red
            if v < 0.35: s = min(1.0, s + 0.1)
            out[y, x, :3] = colorsys.hsv_to_rgb(352 / 360, s, v * 0.9)
    return Image.fromarray((out * 255).astype('uint8'), 'RGBA')

def circle(size=64):
    im = Image.new('RGBA', (size, size)); c = (size - 1) / 2
    for y in range(size):
        for x in range(size):
            dx, dy = (x - c) / (c + .5), (y - c) / (c + .5); r = math.hypot(dx, dy)
            if r > 1: continue
            ang = math.atan2(dy, dx)
            col = (150, 12, 24) if r < .25 else (110, 6, 18) if r < .55 else (78, 3, 12) if r < .85 else (52, 0, 8)
            ring = (abs(r - .55) < .028 or abs(r - .80) < .024) and int((ang + math.pi) / (2 * math.pi) * 22) % 3 != 0
            if ring: col = (196, 28, 40)
            if r > .965: col = (214, 40, 52)
            im.putpixel((x, y), col + (255,))
    return im

def scepter():
    im = Image.new('RGBA', (16, 16)); px = im.putpixel
    for y in range(7, 16): px((7, y), (150, 120, 205, 255)); px((8, y), (206, 188, 250, 255))
    px((7, 14), (110, 80, 165, 255)); px((8, 14), (110, 80, 165, 255))
    s = star(11, NORMAL); im.alpha_composite(s, (3, 0))
    return im

# ------------------------------------------------------------------ font
CHARS = ["ABCDEFGHIJKLMNOP", "QRSTUVWXYZ012345", "6789.,!?'-:;\"()/", "&+%*_<>=#@[]\u0000\u0000\u0000\u0000"]
CELL = 9
SERIF = '/usr/share/fonts/truetype/freefont/FreeSerifBold.ttf'

def font_atlas():
    img = Image.new('RGBA', (16 * CELL, len(CHARS) * CELL))
    f = ImageFont.truetype(SERIF, 11)
    d = ImageDraw.Draw(img); d.fontmode = '1'
    widths = {}
    for r, row in enumerate(CHARS):
        for c, ch in enumerate(row):
            if ch == '\u0000': continue
            tile = Image.new('L', (CELL, CELL), 0); ImageDraw.Draw(tile).fontmode = '1'
            td = ImageDraw.Draw(tile); td.fontmode = '1'
            td.text((1, 8), ch, font=f, fill=255, anchor='ls')
            bbox = tile.getbbox()
            if not bbox: continue
            for y in range(CELL):
                for x in range(CELL):
                    if tile.getpixel((x, y)) > 127: img.putpixel((c * CELL + x, r * CELL + y), (255, 255, 255, 255))
            widths[ch] = bbox[2] + 1          # vanilla: advance = right-most opaque column + 1
    widths[' '] = 4
    return img, widths

SPACER = {}
def space_font():
    adv = {}
    for k in range(8):
        adv[chr(0xE000 + k)] = float(1 << k)
        adv[chr(0xE010 + k)] = -float(1 << k)
    return {'providers': [{'type': 'space', 'advances': adv}]}

# ------------------------------------------------------------------ sounds
def tone_sound(path, kind):
    sr = 44100
    if kind == 'normal':           # soft, high, magical blip
        n = int(sr * .13); t = np.arange(n) / sr
        s = np.sin(2*np.pi*1760*t) * .6 + np.sin(2*np.pi*2637*t) * .3 + np.sin(2*np.pi*3520*t) * .12
        env = np.minimum(1, t / .004) * np.exp(-t * 34)
        s = s * env * .55
    else:                          # deep, slightly distorted
        n = int(sr * .15); t = np.arange(n) / sr
        s = np.sin(2*np.pi*(150 - 40 * t * 6) * t) * .8 + np.sign(np.sin(2*np.pi*75*t)) * .22
        s = np.tanh(s * 2.6) * np.minimum(1, t / .003) * np.exp(-t * 22) * .6
    pcm = (np.clip(s, -1, 1) * 32767).astype('<i2')
    tmp = Path(tempfile.mkdtemp()) / 'a.wav'
    with wave.open(str(tmp), 'wb') as w: w.setnchannels(1); w.setsampwidth(2); w.setframerate(sr); w.writeframes(pcm.tobytes())
    path.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', str(tmp), '-ac', '1', '-c:a', 'libvorbis', '-q:a', '4', str(path)], check=True)

# ------------------------------------------------------------------ blessed souls
def soul_colors():
    src = (ROOT / 'src/main/java/com/soulssmp/Soul.java').read_text()
    out = {}
    for m in re.finditer(r'^\s+([A-Z_]+)\("[^"]*",\s*"[^"]*",\s*"[^"]*",\s*"[^"]*",\s*\d+,\s*0x([0-9A-Fa-f]{6}),\s*0x([0-9A-Fa-f]{6})', src, re.M):
        main, light = int(m.group(2), 16), int(m.group(3), 16)
        lum = (.299 * (main >> 16) + .587 * ((main >> 8) & 255) + .114 * (main & 255))
        use = light if lum < 60 else main            # Manipulation's black soul glints with its dark-purple highlight
        out[m.group(1).lower()] = ((use >> 16) & 255, (use >> 8) & 255, use & 255)
    return out

FRAMES, SWEEP = 20, 14
def blessed_strip(src, color):
    base = Image.open(src).convert('RGBA'); w, h = base.size
    strip = Image.new('RGBA', (w, h * FRAMES))
    glint = tuple(int(c + (255 - c) * .35) for c in color)
    for f in range(FRAMES):
        frame = base.copy()
        if f < SWEEP:
            pos = -4 + (f / (SWEEP - 1)) * (w + h + 8)
            for y in range(h):
                for x in range(w):
                    r, g, b, a = frame.getpixel((x, y))
                    if a == 0: continue
                    dist = abs((x + y) - pos)
                    k = max(0.0, 1 - dist / 3.2) * .78
                    if k > 0: frame.putpixel((x, y), (int(r + (glint[0] - r) * k), int(g + (glint[1] - g) * k), int(b + (glint[2] - b) * k), a))
        strip.paste(frame, (0, f * h))
    return strip

# ------------------------------------------------------------------ build
def build(pack, resources=None):
    pack = Path(pack)
    tex, mod, itm = pack / NS / 'textures/item', pack / NS / 'models/item', pack / NS / 'items'
    if REFERENCE.exists():
        sprite = load_sprite(REFERENCE)
        sprite.save(new_file(tex / 'sovereign_star.png'))
        to_anger(sprite).save(new_file(tex / 'sovereign_star_anger.png'))
    else:                                                                  # no reference art in the project: procedural fallback
        star(32, NORMAL).save(new_file(tex / 'sovereign_star.png'))
        star(32, ANGER).save(new_file(tex / 'sovereign_star_anger.png'))
    circle().save(new_file(tex / 'sovereign_anger_circle.png'))
    scepter().save(new_file(tex / 'sovereign_scepter.png'))

    def plane(a, b): return {'uv': [0, 0, 16, 16], 'texture': '#0'}
    for name in ('sovereign_star', 'sovereign_star_anger'):
        face = {'uv': [0, 0, 16, 16], 'texture': '#0'}
        # ONE flat, zero-thickness quad (visible from both sides). The ItemDisplay uses a CENTER billboard, so each client
        # turns it to face its own camera; there is deliberately no other geometry.
        write_json(new_file(mod / f'{name}.json'), {
            'textures': {'0': f'soulssmp:item/{name}', 'particle': f'soulssmp:item/{name}'},
            'elements': [{'from': [0, 0, 8], 'to': [16, 16, 8], 'faces': {'north': face, 'south': face}}]})
        write_json(new_file(itm / f'{name}.json'), {'model': {'type': 'minecraft:model', 'model': f'soulssmp:item/{name}'}})
    for name in ('sovereign_anger_circle', 'sovereign_scepter'):
        write_json(new_file(mod / f'{name}.json'), {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'soulssmp:item/{name}'}})
        write_json(new_file(itm / f'{name}.json'), {'model': {'type': 'minecraft:model', 'model': f'soulssmp:item/{name}'}})

    atlas, widths = font_atlas()
    atlas.save(new_file(pack / NS / 'textures/font/sovereign.png'))
    circle().save(new_file(pack / NS / 'textures/font/sovereign_bg.png'))
    rows = [''.join(r) for r in CHARS]
    def bitmap(ascent): return {'providers': [
        {'type': 'space', 'advances': {' ': 4.0}},
        {'type': 'bitmap', 'file': 'soulssmp:font/sovereign.png', 'ascent': ascent, 'height': CELL, 'chars': rows}]}
    write_json(new_file(pack / NS / 'font/sovereign.json'), bitmap(8))
    write_json(new_file(pack / NS / 'font/sovereign_glow.json'), bitmap(7))          # one pixel lower: the glow / shadow layer
    write_json(new_file(pack / NS / 'font/sovereign_space.json'), space_font())
    write_json(new_file(pack / NS / 'font/sovereign_bg.json'), {'providers': [
        {'type': 'bitmap', 'file': 'soulssmp:font/sovereign_bg.png', 'ascent': 36, 'height': 64, 'chars': ['\uE300']}]})

    sounds = pack / NS / 'sounds.json'
    if sounds.exists(): raise SystemExit('sounds.json already exists; merge the sovereign events by hand')
    tone_sound(new_file(pack / NS / 'sounds/sovereign/type_normal.ogg'), 'normal')
    tone_sound(new_file(pack / NS / 'sounds/sovereign/type_anger.ogg'), 'anger')
    write_json(sounds, {
        'sovereign.type_normal': {'subtitle': 'subtitles.soulssmp.sovereign_type', 'sounds': [{'name': 'soulssmp:sovereign/type_normal', 'volume': 1.0, 'pitch': 1.0}]},
        'sovereign.type_anger': {'subtitle': 'subtitles.soulssmp.sovereign_type', 'sounds': [{'name': 'soulssmp:sovereign/type_anger', 'volume': 1.0, 'pitch': 1.0}]}})
    for k in ('sounds.json',):
        pass
    lang = pack / NS / 'lang/en_us.json'
    if not lang.exists(): write_json(lang, {'subtitles.soulssmp.sovereign_type': 'The Sovereign speaks'})

    colors = soul_colors()
    for soul, col in colors.items():
        src = tex / f'{soul}_soul.png'
        if not src.exists(): raise SystemExit(f'missing {src}')
        blessed_strip(src, col).save(new_file(tex / f'{soul}_soul_blessed.png'))
        write_json(new_file(tex / f'{soul}_soul_blessed.png.mcmeta'), {'animation': {'frametime': 3, 'interpolate': False}})
        model = json.loads((mod / f'{soul}_soul.json').read_text())
        model['textures'] = {'layer0': f'soulssmp:item/{soul}_soul_blessed'}
        write_json(new_file(mod / f'{soul}_soul_blessed.json'), model)
        write_json(new_file(itm / f'{soul}_soul_blessed.json'), {'model': {'type': 'minecraft:model', 'model': f'soulssmp:item/{soul}_soul_blessed'}})

    if resources:
        write_json(Path(resources) / 'sovereign_font_widths.json', widths)
    return widths, colors

if __name__ == '__main__':
    if len(sys.argv) < 2: raise SystemExit(__doc__)
    w, c = build(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else None)
    print('Sovereign assets added; glyphs:', len(w), '; blessed souls:', sorted(c))
