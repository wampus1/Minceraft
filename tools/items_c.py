from textures import *
import random

CLOUD = ['#5d6a86', '#8d9bb8', '#b8c4dc', '#dbe3f1', '#f2f6fc', '#ffffff']

def cloud_boots():
    """Leather-boot build in cloud cloth, with a two-bump cloud round each cuff."""
    s = Sprite()
    s.ramp('c', *CLOUD)
    s.ramp('sole', '#2e3446', '#4b5470', '#6b7590')
    art = [
        "................",
        "................",
        ".00.00...00.00..",
        "0550550.0550550.",
        "0554440.0554440.",
        ".03330...03330..",
        ".04430...04430..",
        ".04430...04430..",
        ".04330...04330..",
        ".043300..043300.",
        ".0433320.0433320",
        ".0444430.0444430",
        ".SSSSSSS.SSSSSSS",
        "................",
        "................",
        "................",
    ]
    assert all(len(r) == 16 for r in art)
    leg = {'0': ('c', 0), '2': ('c', 2), '3': ('c', 3), '4': ('c', 4), '5': ('c', 5), 'S': ('sole', 0)}
    s.pixels(art, leg)
    s.save('item/cloud_boots.png')

def cloud_armor():
    """Worn boots: the lower six rows of each leg and the soles, with a puffy cuff."""
    im = Image.new('RGBA', (64, 32), (0, 0, 0, 0))
    ramp = [hexc(c) for c in CLOUD]
    sole = hexc('#59637c')
    rnd = random.Random(7)
    # leg faces span x 0..16, y 20..32; soles at x 8..12, y 16..20
    for x in range(0, 16):
        for y in range(26, 32):
            t = 4 if y < 28 else 3
            if x % 4 == 3: t -= 1  # face edges darker
            if y == 31: t = 1
            if y in (26, 27) and rnd.random() < 0.5: t = 5  # puffy cuff
            im.putpixel((x, y), ramp[max(0, t)])
    for x in range(8, 12):
        for y in range(16, 20): im.putpixel((x, y), sole)
    for x in range(4, 8):
        for y in range(16, 20): im.putpixel((x, y), ramp[4])
    path = os.path.join(ROOT, 'entity/equipment/humanoid/cloud.png')
    im.save(path)

STONE = ['#4b4b4b', '#6b6b6b', '#888888', '#a2a2a2', '#bdbdbd', '#d8d8d8']

def platter(food=False):
    """A smooth-stone serving platter seen from above at an angle; with food for the meal item."""
    s = Sprite()
    s.ramp('st', *STONE)
    # underside band, then the rim, then the dished middle
    s.fill(ellipse(8, 10.2, 7.4, 4.4), 'st', lambda x, y: 1.6)
    s.fill(ellipse(8, 9.2, 7.4, 4.2), 'st', lambda x, y: 4.6 - (y - 5.5) * 0.25)
    s.fill(ellipse(8, 9.4, 5.6, 2.9), 'st', lambda x, y: 2.4 + (y - 7) * 0.45)
    s.outline()
    for x in range(4, 12):  # dish shadow under the back rim
        c = s.get(x, 7)
        if c and c[1] < 4: s.put(x, 7, 'st', 2)
    s.put(4, 6, 'st', 5); s.put(5, 6, 'st', 5); s.put(3, 7, 'st', 5)
    if food:
        s.ramp('bread', '#5a2f0e', '#8f5320', '#c18338', '#e3ad5c')
        s.ramp('carrot', '#6a2a04', '#c7600e', '#f59a26', '#ffc65a')
        s.ramp('berry', '#4a0812', '#8e1624', '#d42c3c', '#ff7a82')
        s.ramp('meat', '#3e160c', '#6e2a18', '#9e4a2c', '#c9744a')
        s.ramp('leaf', '#1d4a10', '#2f7a1a', '#4fae2a')
        art = [
            "................",
            "................",
            "................",
            "................",
            "................",
            "........MMM.....",
            "....bBBbMmmMm...",
            "...bBBBBbmmmMm..",
            "...bbbbbbMMMm...",
            "....lL.RrR.Cc...",
            "....LlRRr.CCc...",
            "......rR...cC...",
        ]
        leg = {'b': ('bread', 1), 'B': ('bread', 3), 'M': ('meat', 1), 'm': ('meat', 3),
               'l': ('leaf', 1), 'L': ('leaf', 2), 'R': ('berry', 2), 'r': ('berry', 1), 'C': ('carrot', 2), 'c': ('carrot', 1)}
        s.pixels(art, leg)
        s.save('item/meal.png')
    else:
        s.save('item/platter.png')

def cloud_block():
    """Tileable soft cloud: billows of white with cool lavender shadows."""
    rnd = random.Random(42)
    n = 16
    grid = [[rnd.random() for _ in range(4)] for _ in range(4)]
    def val(x, y):  # tileable smooth value noise on a 4x4 lattice
        gx, gy = x / 4.0, y / 4.0
        x0, y0 = int(gx) % 4, int(gy) % 4
        x1, y1 = (x0 + 1) % 4, (y0 + 1) % 4
        fx, fy = gx - int(gx), gy - int(gy)
        fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
        a = grid[y0][x0] * (1 - fx) + grid[y0][x1] * fx
        b = grid[y1][x0] * (1 - fx) + grid[y1][x1] * fx
        return a * (1 - fy) + b * fy
    ramp = [hexc(c) for c in ['#bcc6dc', '#d2daea', '#e4e9f4', '#f1f4fa', '#fafbfe', '#ffffff']]
    im = Image.new('RGBA', (n, n))
    for y in range(n):
        for x in range(n):
            v = val(x, y) * 0.9 + rnd.random() * 0.1
            # billow edges: darker just below brighter areas
            v2 = val(x, (y - 1) % n)
            t = int(v * 5.99)
            if v2 - v > 0.18: t = max(0, t - 2)
            im.putpixel((x, y), ramp[max(0, min(5, t))])
    im.save(os.path.join(ROOT, 'block/cloud_block.png'))

def malnourished():
    """Effect icon (18x18): a bare drumstick bone with a scrap of grey meat."""
    s = Sprite(18, 18)
    s.ramp('bone', '#6e6a5e', '#a8a394', '#d4cfbf', '#f2eee2')
    s.ramp('meat', '#3a2e2a', '#5e4c46', '#806a62', '#a08a80')
    s.fill(poly((4, 13), (11, 6), (13, 8), (6, 15)), 'bone', across(5, 14, 12, 7, 1, 3))
    for c in [(11.5, 5.2), (13.8, 7.5)]: s.fill(ellipse(c[0], c[1], 1.7, 1.7), 'bone', lambda x, y: 3)
    for c in [(3.6, 13.0), (5.8, 15.2)]: s.fill(ellipse(c[0], c[1], 1.6, 1.6), 'bone', lambda x, y: 2)
    s.fill(ellipse(9, 10, 2.6, 2.0), 'meat', lambda x, y: 2.6 - (y - 9) * 0.6)
    s.outline()
    s.save('mob_effect/malnourished.png')

if __name__ == '__main__':
    cloud_boots(); cloud_armor(); platter(); platter(True); cloud_block(); malnourished()
