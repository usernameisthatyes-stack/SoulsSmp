"""Custom Soul particle textures for the SoulsSMP resource pack.

A resource pack cannot add new particle *types*; it can only change the textures of existing ones. So every Soul owns
one vanilla particle type (see SoulParticleManager.spriteOf), and this script:

  1. draws 5 hand-made 8x8 pixel-art sprites per Soul into assets/soulssmp/textures/particle/<soul>/
  2. writes assets/minecraft/particles/<type>.json so that the type uses those sprites instead of the vanilla ones

  python3 make_particles.py <pack folder>      adds the particles to an existing, unzipped pack (nothing else is touched)
make_textures.py calls build() too, so a rebuilt pack always contains them.
Needs Pillow.
"""
import json, sys
from pathlib import Path
from PIL import Image

# soul -> (vanilla particle type it replaces, palette, [(sprite name, 8 rows of 8 characters)])
# Palette letters: a darkest, b mid, c light, d highlight, e accent, f = soft glow (light colour, translucent). '.' = empty.
SOULS = {
 'frost': ('snowflake', dict(a=(40,110,170), b=(85,200,235), c=(170,240,255), d=(255,255,255), e=(255,255,255)), [
  ('star',   ["d..cc..d", ".d.cc.d.", "..dccd..", "cccddccc", "cccddccc", "..dccd..", ".d.cc.d.", "d..cc..d"]),
  ('crystal',["...cc...", "..cddc..", ".cdbbdc.", ".cbbbbc.", ".cbbbbc.", ".cdbbdc.", "..cddc..", "...cc..."]),
  ('flake',  ["........", "..c..c..", "...cc...", ".cccccc.", ".cccccc.", "...cc...", "..c..c..", "........"]),
  ('shard',  ["........", "....c...", "...cdc..", "..cdbbc.", "..cbbbc.", ".cbbbac.", ".cccaac.", "........"]),
  ('glint',  ["........", "........", "...f....", "..fdf...", "...f....", "........", "........", "........"])]),
 'flame': ('small_flame', dict(a=(150,30,10), b=(240,100,20), c=(255,190,60), d=(255,245,170), e=(255,230,120)), [
  ('ember',  ["...c....", "...cc...", "..cddc..", "..cddc..", ".cbddbc.", ".bbddbb.", ".abbbba.", "..aaaa.."]),
  ('glow',   ["........", "..cccc..", ".cddddc.", ".cddddc.", ".cdddbc.", "..cbbb..", "...aa...", "........"]),
  ('spark',  ["........", ".....c..", "....cd..", "...cdb..", "..cdbb..", ".cbba...", "..ca....", "........"]),
  ('cinders',["........", "..c..d..", "........", ".d....c.", "...cc...", ".c..d...", "........", "..d...c."]),
  ('ash',    ["........", "........", "...bb...", "..baab..", "...bb...", "........", "........", "........"])]),
 'tide': ('bubble_pop', dict(a=(15,70,140), b=(32,170,200), c=(130,235,230), d=(235,255,255), e=(235,255,255)), [
  ('droplet',["...cc...", "...cc...", "..cddc..", ".cbddbc.", ".cbbbbc.", ".cbbbbc.", "..cbbc..", "...cc..."]),
  ('swirl',  [".cccccc.", "c......c", "c.cccc.c", "c.c..c.c", "c.c.bb.c", "c.b....c", ".bbbbbb.", "........"]),
  ('bubble', ["..cccc..", ".c....c.", "c.dd...c", "c.d....c", "c......c", "c.....bc", ".c...bc.", "..cccc.."]),
  ('splash', ["........", "..c.....", ".cdc..c.", "..c..cdc", ".....bc.", ".c..b...", "cdc.....", ".c......"]),
  ('mist',   ["........", "..ffff..", ".f....f.", ".f....f.", ".f....f.", "..ffff..", "........", "........"])]),
 'tuft': ('white_ash', dict(a=(150,200,215), b=(205,235,245), c=(240,250,255), d=(255,255,255), e=(200,235,200)), [
  ('feather',["......dd", ".....ddc", "....ddc.", "...ddc..", "..ddcb..", ".ddcb...", "dccb....", "cb......"]),
  ('spiral', ["..cccc..", ".c....c.", ".c.cc.c.", ".c.c..c.", ".c.cccc.", "..c.....", "...cc...", "........"]),
  ('plume',  [".....c..", "....cdc.", "...cdc..", "..cdc...", ".cdc.c..", "cbc.....", "b.......", "........"]),
  ('puff',   ["........", "...cc...", "..cdddc.", ".cdddddc", ".bcddddc", "..bbbbb.", "........", "........"]),
  ('streak', ["........", ".....f..", "....f...", "...f....", "..f.....", ".f......", "........", "........"])]),
 'life': ('happy_villager', dict(a=(25,110,50), b=(60,200,90), c=(170,245,110), d=(250,255,190), e=(255,230,110)), [
  ('leaf',   ["....ccc.", "...cdddc", "..cdddbc", ".cddbbc.", "cddbbc..", ".cbbc...", "cb.c....", "b......."]),
  ('pollen', ["........", "...ff...", "..fcef..", "..ceec..", "..fcef..", "...ff...", "........", "........"]),
  ('sprout', ["........", ".cc..cc.", "cdbccbdc", ".cbddbc.", "..cddc..", "...cc...", "...b....", "...b...."]),
  ('motes',  ["........", ".e...e..", "..e.....", "....e..e", ".e......", "...e.e..", "......e.", ".e......"]),
  ('petal',  ["........", "........", "..bbb...", ".bccbb..", "..bbb...", "...b....", "........", "........"])]),
 'ward': ('sculk_soul', dict(a=(30,10,55), b=(85,40,150), c=(150,90,220), d=(215,180,255), e=(215,180,255)), [
  ('wisp',   ["...bb...", "..bccb..", "..bcb...", "...bcb..", "..bccb..", ".bcddcb.", ".bcddcb.", "..bbbb.."]),
  ('shard',  [".a......", ".ab.....", ".abb..a.", "..abbab.", "..abccb.", "...abcb.", "....aba.", ".....a.."]),
  ('tendril',["....cc..", "...cb...", "..cb....", "...cb...", "....cb..", "...cb...", "..bb....", "..b....."]),
  ('ring',   ["........", "..aaaa..", ".a.bb.a.", ".ab..ba.", ".ab..ba.", ".a.bb.a.", "..aaaa..", "........"]),
  ('glimmer',["........", "...f....", "..fcf...", "...f....", "........", "........", "........", "........"])]),
 'determination': ('crimson_spore', dict(a=(120,10,30), b=(220,35,60), c=(255,95,100), d=(255,215,200), e=(255,215,200)), [
  ('crystal',["...dd...", "..dccd..", ".dccccb.", "dcccccbb", ".bcccbb.", "..bcbb..", "...ba...", "........"]),
  ('flash',  ["...dd...", "...cc...", "..bccb..", "dccddccd", "dccddccd", "..bccb..", "...cc...", "...dd..."]),
  ('fragment',["........", ".d......", ".dcc....", ".dccb...", ".dcccb..", ".dbbbbb.", ".aaaaaa.", "........"]),
  ('embers', ["........", "..c..d..", "........", ".d....c.", "...cc...", ".c..d...", "........", "..d...c."]),
  ('halo',   ["........", "..ffff..", ".ffccff.", ".fcddcf.", ".fcddcf.", ".ffccff.", "..ffff..", "........"])]),
 'speed': ('electric_spark', dict(a=(190,130,0), b=(255,205,20), c=(255,240,130), d=(255,255,235), e=(255,255,235)), [
  ('bolt',   ["....dd..", "...dc...", "..dc....", ".dccccc.", "...cc...", "..cb....", ".cb.....", "b......."]),
  ('streak', ["........", "........", ".......d", "...dddcc", ".dcccbb.", "cbb.....", "........", "........"]),
  ('slash',  ["......dd", ".....dcc", "....dcb.", "...dcb..", "..dcb...", ".dcb....", "dcb.....", "cb......"]),
  ('sparks', ["........", "..d...d.", ".....c..", ".d......", "....d..c", "..c.....", ".....d..", ".c......"]),
  ('trail',  ["........", "........", "........", ".ffffff.", "........", "........", "........", "........"])]),
 'manipulation': ('soul', dict(a=(10,6,18), b=(45,24,80), c=(120,60,190), d=(200,150,255), e=(235,225,255)), [
  ('twist',  [".ccccc..", "cd....c.", "cd......", ".cdbb...", "...bbcd.", "......dc", ".c....dc", "..ccccc."]),
  ('glitch', [".cc.....", ".cdc..bb", ".cdc..bd", ".cc...bb", ".....cc.", "bb...cdc", "bd...cdc", "bb....cc"]),
  ('rune',   ["...cc...", "..cddc..", ".cd..dc.", "cd.ee.dc", "cd.ee.dc", ".cd..dc.", "..cddc..", "...cc..."]),
  ('smoke',  ["........", "..aab...", ".abbbb..", ".abbcbb.", "..abbb..", "...ab...", "........", "........"]),
  ('static', ["........", ".f...f..", "........", "...f....", ".f.....f", "........", "..f.f...", "........"])]),
}

def sprite(palette, rows):
    assert len(rows) == 8 and all(len(r) == 8 for r in rows), rows
    im = Image.new('RGBA', (8, 8))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch == '.': continue
            if ch == 'f': im.putpixel((x, y), palette['c'] + (110,))
            else: im.putpixel((x, y), palette[ch] + (255,))
    return im

def build(pack):
    pack = Path(pack)
    for soul, (vanilla, palette, frames) in SOULS.items():
        folder = pack / 'assets/soulssmp/textures/particle' / soul
        folder.mkdir(parents=True, exist_ok=True)
        for name, rows in frames:
            sprite(palette, rows).save(folder / f'{name}.png')
        definition = pack / 'assets/minecraft/particles' / f'{vanilla}.json'
        definition.parent.mkdir(parents=True, exist_ok=True)
        definition.write_text(json.dumps({'textures': [f'soulssmp:{soul}/{n}' for n, _ in frames]}, indent=1), encoding='utf-8')
    return pack

def preview(pack, out):
    sheet = Image.new('RGBA', (5 * 8, len(SOULS) * 8), (24, 24, 30, 255))
    for r, (soul, (_, _, frames)) in enumerate(SOULS.items()):
        for c, (name, _) in enumerate(frames):
            sheet.alpha_composite(Image.open(Path(pack) / f'assets/soulssmp/textures/particle/{soul}/{name}.png'), (c * 8, r * 8))
    sheet.resize((sheet.width * 16, sheet.height * 16), Image.NEAREST).save(out)

if __name__ == '__main__':
    if len(sys.argv) < 2: raise SystemExit(__doc__)
    build(sys.argv[1]); print('Particles added to', sys.argv[1])
