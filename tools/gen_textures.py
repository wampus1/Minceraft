"""Generates the mod's pixel-art textures. Usage: python3 gen_textures.py <vanilla assets dir> <mod assets dir>
Most textures are recolors of vanilla sprites so they match Minecraft's style."""
import os, sys
from PIL import Image

V, OUT = sys.argv[1], sys.argv[2]
def vtex(n): return Image.open(os.path.join(V, 'minecraft/textures', n + '.png')).convert('RGBA')
def save(img, n):
    p = os.path.join(OUT, 'minceraft/textures', n + '.png'); os.makedirs(os.path.dirname(p), exist_ok=True); img.save(p)
def hexc(h): return tuple(int(h[i:i+2], 16) for i in (0, 2, 4))
def shade(c, f): return tuple(max(0, min(255, int(v * f))) for v in c)
def lum(px): return (px[0] * 299 + px[1] * 587 + px[2] * 114) / 255000

def recolor(img, dark, light):
    out = img.copy()
    d, l = hexc(dark), hexc(light)
    for y in range(img.height):
        for x in range(img.width):
            p = img.getpixel((x, y))
            if p[3] == 0: continue
            t = lum(p)
            out.putpixel((x, y), tuple(int(d[i] + (l[i] - d[i]) * t) for i in range(3)) + (p[3],))
    return out

# Repair kits: a leather bundle with a tier-colored band and clasp.
TIERS = {'wood': 'a8834a', 'stone': '8f8f8f', 'copper': 'd07a4e', 'gold': 'f2d13d', 'iron': 'dcdcdc',
         'diamond': '4fe3d6', 'netherite': '4c4146'}
bundle = vtex('item/bundle')
for name, col in TIERS.items():
    img = bundle.copy(); c = hexc(col)
    for y in (8, 9):
        for x in range(16):
            if img.getpixel((x, y))[3]:
                img.putpixel((x, y), shade(c, 1.15 if y == 8 else 0.8) + (255,))
    for x, y in ((7, 8), (8, 8)):
        img.putpixel((x, y), shade(c, 1.4) + (255,))
    for x, y in ((7, 9), (8, 9)):
        img.putpixel((x, y), shade(c, 0.6) + (255,))
    save(img, f'item/{name}_repair_kit')

# Platter: a flat stone plate.
def plate():
    img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for y in range(16):
        for x in range(16):
            dx, dy = (x - 7.5) / 7.5, (y - 9.5) / 3.6
            r = dx * dx + dy * dy
            if r <= 1.0:
                base = (205, 205, 200) if r < 0.55 else ((235, 235, 230) if y < 9.5 else (140, 140, 138))
                img.putpixel((x, y), base + (255,))
    for x in range(16):
        for y in range(16):
            if img.getpixel((x, y))[3] and (y + 1 >= 16 or img.getpixel((x, y + 1))[3] == 0):
                img.putpixel((x, y), (96, 96, 96, 255))
    return img
save(plate(), 'item/platter')

meal = plate()
for (x, y, c) in [(4, 8, '7a4a2a'), (5, 8, '8b5a32'), (4, 9, '6a3d22'), (7, 7, 'e08a2e'), (8, 7, 'f0a040'), (8, 8, 'c87020'),
                  (10, 8, '5fa83a'), (11, 8, '78c050'), (11, 9, '4a8a2a'), (6, 10, 'c83030'), (7, 10, 'e04848'), (9, 10, 'f2e07a'), (10, 10, 'e0c860')]:
    meal.putpixel((x, y), hexc(c) + (255,))
save(meal, 'item/meal')

# Cloud block: soft, bright wool.
save(recolor(vtex('block/white_wool'), 'aebfd6', 'ffffff'), 'block/cloud_block')
# Cloud Boots: iron boots in white and sky blue.
save(recolor(vtex('item/iron_boots'), '6f93c4', 'ffffff'), 'item/cloud_boots')
save(recolor(vtex('entity/equipment/humanoid/iron'), '6f93c4', 'ffffff'), 'entity/equipment/humanoid/cloud')
print('ok')

# Deep Shard: an echo shard in deep teal.
save(recolor(vtex('item/echo_shard'), '0b2a33', '7af0e0'), 'item/deep_shard')
print('ok')

# Malnourished effect icon: the hunger icon in sickly yellow-brown.
save(recolor(vtex('mob_effect/hunger'), '3a2c0c', 'd8c060'), 'mob_effect/malnourished')
print('ok')
