"""Boon pillar: textures and the two display models (python3 tools/pillar.py).

The pillar is drawn by item displays (not a block), so its models live in models/display/ and are picked with the
item_model component. Model space: 16 px per block, floor at y = -16, pillar axis at x = z = 8. The arm model
points toward -z; the item display renderer turns models half a turn, so in the world it points toward +z and the
server yaws each arm toward its orb.
"""
import json, os, random
from textures import Sprite, ROOT

MODELS = os.path.join(ROOT, '..', 'models', 'display')
ITEMS = os.path.join(ROOT, '..', 'items')

STONE = ('#07090d', '#10141b', '#191f28', '#232b36', '#2f3946', '#3f4b5a', '#56647a')
RUNE = ('#0a3a44', '#127a86', '#2fc7cf', '#7ff3ee', '#e6fffd')
BRASS = ('#2a1606', '#55300c', '#875414', '#b9821f', '#e0b445', '#fbe38c')


def stone_tile():
    """Plinth and capital: two courses of dressed deepslate, bevel lit from the top-left."""
    s = Sprite(); s.ramp('st', *STONE)
    rnd = random.Random(7)
    for y in range(16):
        for x in range(16):
            row = y // 8
            off = 4 if row else 0
            bx = (x + off) % 8
            by = y % 8
            t = 3 + (rnd.random() < 0.25) - (rnd.random() < 0.15)
            if by == 0 or bx == 0: t = 5          # lit top/left bevel
            if by == 7 or bx == 7: t = 1          # shadowed bottom/right bevel
            if (by == 0 and bx == 7) or (by == 7 and bx == 0): t = 2
            s.put(x, y, 'st', t)
    s.save('block/boon_pillar_stone.png')


def stone_top():
    """Top faces: a ring of slabs around a carved rosette."""
    s = Sprite(); s.ramp('st', *STONE); s.ramp('ru', *RUNE)
    rnd = random.Random(3)
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            d = max(abs(dx), abs(dy))
            t = 3 + (rnd.random() < 0.2)
            if d > 6.5: t = 1 if (dx > 0 or dy > 0) else 5
            elif d > 5.5: t = 2
            if abs(dx) < 3.6 and abs(dy) < 3.6 and (abs(dx) + abs(dy)) < 4.6: t = 1
            s.put(x, y, 'st', t)
    for x, y in [(7, 5), (8, 5), (5, 7), (5, 8), (10, 7), (10, 8), (7, 10), (8, 10), (7, 7), (8, 8)]:
        s.put(x, y, 'ru', 2)
    s.put(7, 8, 'ru', 3); s.put(8, 7, 'ru', 3)
    s.save('block/boon_pillar_top.png')


GLYPHS = [
    # 6 wide, 5 tall each; '#' is a carved stroke
    ["#....#", ".#..#.", "..##..", ".#..#.", "#....#"],
    ["..##..", ".#..#.", "######", "..##..", "..##.."],
    ["#.##.#", "#....#", "#.##.#", "..##..", ".####."],
    ["######", "#....#", "..##..", "#....#", "######"],
]


def shaft():
    """Shaft faces (columns 4..11 are used): fluted deepslate with carved glyph channels in the middle, and the
    matching glow overlay that sits a hair in front and lights the channels."""
    s = Sprite(); s.ramp('st', *STONE)
    g = Sprite(); g.ramp('ru', *RUNE)
    rnd = random.Random(11)
    for y in range(16):
        for x in range(16):
            c = x - 4
            t = 3 + (rnd.random() < 0.2) - (rnd.random() < 0.12)
            if c in (0, 7): t = 1 if c == 7 else 4            # corner arrises
            if c in (1, 6): t = 2                              # flute shadow
            s.put(x, y, 'st', t)
    # glyphs stacked: two in the upper section (rows 0..10), one in the lower (rows 8..15)
    places = [(1, 0), (5, 1), (10, 2)]
    for top, gi in places:
        for gy, row in enumerate(GLYPHS[gi]):
            for gx, ch in enumerate(row):
                if ch != '#': continue
                x, y = 5 + gx, top + gy
                if y > 15: continue
                s.put(x, y, 'st', 0)                       # carved
                g.put(x, y, 'ru', 3 if (gx + gy) % 3 == 0 else 2)
    s.save('block/boon_pillar_shaft.png')
    g.save('block/boon_pillar_runes.png')


def brass():
    """The arms: old brass with a worn highlight along the top edge."""
    s = Sprite(); s.ramp('b', *BRASS)
    rnd = random.Random(5)
    for y in range(16):
        for x in range(16):
            t = 3 + (rnd.random() < 0.25) - (rnd.random() < 0.2)
            if y % 4 == 0: t = 4
            if y % 4 == 3: t = 2
            if rnd.random() < 0.04: t = 5
            s.put(x, y, 'b', t)
    s.save('block/boon_pillar_brass.png')


def crystal():
    """The crown crystal: faceted, cold light from within."""
    s = Sprite(); s.ramp('c', *RUNE)
    for y in range(16):
        for x in range(16):
            t = 2
            if x < 8 and y < 8: t = 3
            if x + y < 6: t = 4
            if x > 11 or y > 12: t = 1
            if abs(x - y) <= 0 and x < 10: t = 4
            s.put(x, y, 'c', t)
    s.save('block/boon_pillar_crystal.png')


# ------------------------------------------------------------------ models

def box(frm, to, tex, faces='nsewud', uv=None, glow=False, rot=None, inflate_uv=True):
    f = {}
    names = {'n': 'north', 's': 'south', 'e': 'east', 'w': 'west', 'u': 'up', 'd': 'down'}
    for k in faces:
        face = {'texture': '#' + tex}
        if uv and k in uv: face['uv'] = uv[k]
        f[names[k]] = face
    e = {'from': frm, 'to': to, 'faces': f}
    if glow: e['light_emission'] = 15
    if rot: e['rotation'] = rot
    return e


def side_uv(u0, v0, u1, v1):
    return {k: [u0, v0, u1, v1] for k in 'nsew'}


def pillar_model():
    T = {'stone': 'minceraft:block/boon_pillar_stone', 'top': 'minceraft:block/boon_pillar_top',
         'shaft': 'minceraft:block/boon_pillar_shaft', 'runes': 'minceraft:block/boon_pillar_runes',
         'crystal': 'minceraft:block/boon_pillar_crystal', 'particle': 'minceraft:block/boon_pillar_stone'}
    els = [
        # plinth: two steps
        box([1, -16, 1], [15, -13, 15], 'stone', uv={**side_uv(1, 0, 15, 3), 'u': [1, 1, 15, 15], 'd': [1, 1, 15, 15]}),
        box([2.5, -13, 2.5], [13.5, -11, 13.5], 'stone', 'nsewu', uv={**side_uv(2, 8, 13, 10), 'u': [2.5, 2.5, 13.5, 13.5]}),
        # shaft, lower and upper, split by a collar
        box([4, -11, 4], [12, -3, 12], 'shaft', 'nsew', uv=side_uv(4, 8, 12, 16)),
        box([3.9, -11, 3.9], [12.1, -3, 12.1], 'runes', 'nsew', uv=side_uv(4, 8, 12, 16), glow=True),
        box([3, -3, 3], [13, -1, 13], 'stone', 'nsewud', uv={**side_uv(3, 0, 13, 2), 'u': [3, 3, 13, 13], 'd': [3, 3, 13, 13]}),
        box([4, -1, 4], [12, 10, 12], 'shaft', 'nsew', uv=side_uv(4, 0, 12, 11)),
        box([3.9, -1, 3.9], [12.1, 10, 12.1], 'runes', 'nsew', uv=side_uv(4, 0, 12, 11), glow=True),
        # capital: necking, echinus, abacus
        box([3.5, 10, 3.5], [12.5, 12, 12.5], 'stone', 'nsewd', uv={**side_uv(3, 6, 12, 8), 'd': [3.5, 3.5, 12.5, 12.5]}),
        box([2, 12, 2], [14, 14, 14], 'stone', 'nsewd', uv={**side_uv(2, 0, 14, 2), 'd': [2, 2, 14, 14]}),
        box([1, 14, 1], [15, 16.5, 15], 'stone', uv={**side_uv(1, 8, 15, 10.5), 'u': [1, 1, 15, 15], 'd': [1, 1, 15, 15]}),
        box([1.05, 16.5, 1.05], [14.95, 16.6, 14.95], 'top', 'u', uv={'u': [1, 1, 15, 15]}),
        # crown crystal: a tall prism turned 45 degrees, and a short one beside it
        box([6.5, 16.5, 6.5], [9.5, 22, 9.5], 'crystal', glow=True,
            rot={'angle': 45, 'axis': 'y', 'origin': [8, 16, 8]}),
        box([5, 16.5, 8.5], [7, 19, 10.5], 'crystal', glow=True,
            rot={'angle': 22.5, 'axis': 'z', 'origin': [6, 16.5, 9.5]}),
    ]
    # corner ribs running the full shaft
    for x0, z0 in [(3.5, 3.5), (11, 3.5), (3.5, 11), (11, 11)]:
        els.append(box([x0, -11, z0], [x0 + 1.5, 10, z0 + 1.5], 'stone', 'nsew', uv=side_uv(0, 0, 1.5, 16)))
    return {'textures': T, 'elements': els, 'display': {'fixed': {'rotation': [0, 0, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]}}}


def arm_model():
    """One bracket from the capital out to an orb: a strut, an upright, and a four-pronged cradle. Points to -z."""
    T = {'brass': 'minceraft:block/boon_pillar_brass', 'crystal': 'minceraft:block/boon_pillar_crystal',
         'particle': 'minceraft:block/boon_pillar_brass'}
    els = [
        box([7, 13.5, -3], [9, 15, 3], 'brass'),                     # strut out of the capital
        box([7.25, 15, -3], [8.75, 21, -1.5], 'brass'),              # upright
        box([5, 21, -6.5], [11, 22, -0.5], 'brass'),                 # cradle plate
        box([6.5, 20, -5], [9.5, 21, -2], 'brass', 'nsewd'),         # boss under the plate
    ]
    for x0, z0 in [(5, -6.5), (10, -6.5), (5, -1.5), (10, -1.5)]:
        els.append(box([x0, 22, z0], [x0 + 1, 24, z0 + 1], 'brass'))
        els.append(box([x0 + 0.1, 24, z0 + 0.1], [x0 + 0.9, 24.8, z0 + 0.9], 'crystal', glow=True))
    return {'textures': T, 'elements': els, 'display': {'fixed': {'rotation': [0, 0, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]}}}


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f: json.dump(data, f, indent=2); f.write('\n')


if __name__ == '__main__':
    stone_tile(); stone_top(); shaft(); brass(); crystal()
    write(os.path.join(MODELS, 'boon_pillar.json'), pillar_model())
    write(os.path.join(MODELS, 'boon_pillar_arm.json'), arm_model())
    for n in ('boon_pillar', 'boon_pillar_arm'):
        write(os.path.join(ITEMS, n + '.json'), {'model': {'type': 'minecraft:model', 'model': 'minceraft:display/' + n}})
