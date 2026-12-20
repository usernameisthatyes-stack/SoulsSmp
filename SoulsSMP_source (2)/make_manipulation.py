"""Adds ONLY the Manipulation Soul art to an existing resource pack folder (nothing else is touched).

  python3 make_manipulation.py <pack folder>
"""
import json, sys, zipfile
from pathlib import Path
from PIL import Image
import make_textures as mt

pack = Path(sys.argv[1])
SHADE = {'o': (7, 5, 12), 'w': (150, 96, 214), 'l': (62, 36, 98), 'm': (26, 19, 38), 'd': (15, 11, 22), 's': (9, 7, 14)}
gem = Image.new('RGBA', (16, 16))
for y, row in enumerate(mt.GEM):
    for x, ch in enumerate(row):
        if ch in SHADE: gem.putpixel((x, y), SHADE[ch] + (255,))
# dark smoke wisps and a few dark-purple glints
for (x, y, c) in [(5, 5, (44, 26, 70)), (6, 7, (38, 22, 60)), (9, 6, (52, 30, 82)), (8, 9, (34, 20, 54)),
                  (7, 3, (95, 55, 150)), (10, 8, (80, 46, 130)), (5, 9, (30, 18, 48))]:
    if gem.getpixel((x, y))[3]: gem.putpixel((x, y), c + (255,))

def put(rel, data):
    t = pack / rel; t.parent.mkdir(parents=True, exist_ok=True)
    if isinstance(data, Image.Image): data.save(t)
    else: t.write_text(json.dumps(data, indent=1), encoding='utf-8')

def item(name, image):
    put(f'assets/soulssmp/textures/item/{name}.png', image)
    put(f'assets/soulssmp/models/item/{name}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'soulssmp:item/{name}'},
                                                     'display': mt.display(0.7, 0.85)})
    put(f'assets/soulssmp/items/{name}.json', {'model': {'type': 'minecraft:model', 'model': f'soulssmp:item/{name}'}})

item('manipulation_soul', gem)
a, b = mt.split_halves(gem)
item('manipulation_half_a', a); item('manipulation_half_b', b)
for stage in range(1, 6): item(f'manipulation_soul_{stage}', mt.shattered(gem, stage))
print('added', len(list(pack.rglob('manipulation_*'))), 'files')
