from textures import *

def elder_eye():
    """A guardian's eye: pale eyeball, amber iris with a slit pupil, wrapped in a ring of prismarine spikes."""
    s = Sprite()
    s.ramp('spike', '#4a2a12', '#7a4a22', '#a8703a', '#d39a5a')
    s.ramp('lid', '#123c36', '#1e5a50', '#2f7f70', '#4aa391', '#74c7b2')
    s.ramp('ball', '#6f8a84', '#a3bbb4', '#cfe0da', '#eef7f3', '#ffffff')
    s.ramp('iris', '#5a2306', '#a24c0c', '#e08718', '#ffc23a', '#fff07a')
    s.ramp('pupil', '#0d0705', '#2a1508')
    s.fill(ellipse(8, 8, 6.4, 6.4), 'lid', lit_sphere(8, 8, 6.4, 1, 4.4))
    # spikes growing out of the lid in eight directions
    for k in range(8):
        a = math.pi / 4 * k
        for r in (6.3, 7.2, 7.9):
            x, y = int(8 + math.cos(a) * r), int(8 + math.sin(a) * r)
            if 0 <= x < 16 and 0 <= y < 16 and s.get(x, y) is None:
                s.put(x, y, 'spike', 3 if math.cos(a) + math.sin(a) < 0 else 1)
    s.fill(ellipse(8, 8, 5.0, 4.4), 'ball', lit_sphere(8, 8, 5, 0.6, 4.3))
    s.fill(ellipse(8.2, 8.2, 2.9, 2.9), 'iris', lit_sphere(8.2, 8.2, 2.9, 1, 4.2))
    for y in range(6, 11): s.put(8, y, 'pupil', 0)
    s.put(8, 6, 'pupil', 1); s.put(8, 10, 'pupil', 1)
    s.outline(mats=['lid', 'spike'])
    s.border('ball', 'lid', 0)
    s.put(6, 6, 'ball', 4); s.put(5, 7, 'ball', 4)
    s.save('item/elder_eye.png')

def warden_catalyst():
    """The Warden's heart: a knot of sculk around a glowing soul core, with roots trailing off it."""
    s = Sprite()
    s.ramp('sculk', '#03090c', '#08161b', '#0d2229', '#11313a', '#17434e', '#1f5866')
    s.ramp('soul', '#0d5b66', '#159aa8', '#2fd3da', '#9ffbff', '#ffffff')
    heart = lambda x, y: ellipse(5.2, 6.0, 3.4, 3.5)(x, y) or ellipse(10.8, 6.0, 3.4, 3.5)(x, y) or poly((1.9, 6.6), (14.1, 6.6), (8, 13.8))(x, y)
    s.fill(heart, 'sculk', lit_sphere(7.4, 7, 7, 1, 5.3))
    s.outline()
    core = {(7, 6): 3, (8, 6): 2, (7, 7): 4, (8, 7): 3, (6, 7): 2, (9, 7): 2, (7, 8): 3, (8, 8): 2, (7, 9): 1, (8, 9): 1,
            (5, 5): 1, (4, 6): 1, (10, 5): 1, (11, 6): 1, (6, 10): 1, (9, 10): 1}
    for (x, y), t in core.items(): s.put(x, y, 'soul', t)
    s.put(4, 3, 'sculk', 5); s.put(10, 3, 'sculk', 5); s.put(3, 4, 'sculk', 5)
    s.save('item/warden_catalyst.png')

def heart_token():
    """A Heart Gift: a heart crystal with a gold clasp."""
    s = Sprite()
    s.ramp('heart', '#3d0610', '#6e0c1c', '#a3142a', '#d1233a', '#ef4f5c', '#ffa3a6')
    s.ramp('gold', '#5a2a04', '#a8650e', '#e0a820', '#fbe164', '#fffbd0')
    heart = lambda x, y: ellipse(4.9, 5.4, 3.5, 3.4)(x, y) or ellipse(11.1, 5.4, 3.5, 3.4)(x, y) or poly((1.5, 6.2), (14.5, 6.2), (8, 14.2))(x, y)
    s.fill(heart, 'heart', lit_sphere(7, 6.5, 7.2, 1.2, 5.2))
    s.outline()
    for x, y in [(4, 3), (3, 4), (4, 4), (3, 5)]: s.put(x, y, 'heart', 5)
    s.put(10, 4, 'heart', 5)
    # clasp where the lobes meet
    for x, y, t in [(7, 3, 2), (8, 3, 3), (7, 4, 3), (8, 4, 4), (7, 5, 1), (8, 5, 2)]: s.put(x, y, 'gold', t)
    s.put(7, 2, 'gold', 0); s.put(8, 2, 'gold', 0)
    s.save('item/heart_token.png')

TIERS = {
    'wood': ['#3b2410', '#5c3a1a', '#7d5428', '#9c6d38', '#b8884a', '#d6ab6a'],
    'stone': ['#262626', '#444444', '#5d5d5d', '#777777', '#919191', '#b2b2b2'],
    'copper': ['#46190c', '#76301b', '#a44a2b', '#c9663b', '#e58b5c', '#f8b892'],
    'gold': ['#5a2a04', '#9a5a0a', '#d0951a', '#f0c430', '#fbe46a', '#fffbc4'],
    'iron': ['#323232', '#575757', '#7a7a7a', '#a3a3a3', '#cecece', '#f6f6f6'],
    'diamond': ['#083a37', '#0f615a', '#1a9488', '#2bc8b7', '#74eedd', '#d2fff7'],
    'netherite': ['#120c0d', '#251d20', '#372d31', '#4a3f44', '#615459', '#80727a'],
}

def bar(s, x0, y0, mat):
    """An ingot-like bar seen from above-front: top face, front face, end face; outlined."""
    top = poly((x0, y0 + 2), (x0 + 3, y0), (x0 + 11, y0), (x0 + 8, y0 + 2))
    front = rect(x0, y0 + 2, x0 + 8, y0 + 5)
    end = poly((x0 + 8, y0 + 2), (x0 + 11, y0), (x0 + 11, y0 + 3), (x0 + 8, y0 + 5))
    shape = lambda x, y: top(x, y) or front(x, y) or end(x, y)
    mine = []
    for y in range(16):
        for x in range(16):
            px, py = x + 0.5, y + 0.5
            if top(px, py): t = 4
            elif front(px, py): t = 3 if py < y0 + 3.5 else 2
            elif end(px, py): t = 1
            else: continue
            mine.append((x, y)); s.put(x, y, mat, t)
    pts = set(mine)
    for x, y in mine:
        if any((x + dx, y + dy) not in pts for dx, dy in [(1, 0), (-1, 0), (0, 1), (0, -1)]): s.put(x, y, mat, 0)
    # top-left glint along the top face
    for i in range(3): s.put(x0 + 3 + i, y0 + 1, mat, 5)

def repair_kit(tier):
    s = Sprite()
    s.ramp('m', *TIERS[tier])
    s.ramp('str', '#3c3a36', '#8f8b82', '#d6d2c8', '#ffffff')
    bar(s, 4, 3, 'm')
    bar(s, 2, 7, 'm')
    if tier == 'wood':  # grain
        for x in range(4, 9): s.put(x, 10, 'm', 2)
    if tier == 'stone':  # speckles
        for x, y in [(4, 10), (7, 11), (9, 9), (10, 5)]: s.put(x, y, 'm', 1)
    # string wrapped round both bars, tied on top
    for y in range(4, 13):
        c = s.get(7, y)
        if c: s.put(7, y, 'str', 3 if y in (8, 9) else 2 if c[1] >= 3 else 1)
    for x, y, t in [(7, 2, 3), (6, 1, 2), (5, 2, 1), (6, 3, 1), (8, 1, 2), (9, 2, 1), (8, 3, 1)]: s.put(x, y, 'str', t)
    s.put(7, 12, 'str', 0)
    s.save(f'item/{tier}_repair_kit.png')

if __name__ == '__main__':
    elder_eye(); warden_catalyst(); heart_token()
    for t in TIERS: repair_kit(t)
