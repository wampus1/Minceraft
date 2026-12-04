"""HUD sprites (python3 tools/hud.py): the disturbance gauge, drawn as a stone trough filled with a
moss-to-ember gradient, in the 9px-tall style of the vanilla hunger and air rows."""
import os, random
from PIL import Image
from textures import ROOT, hexc

W, H = 81, 9          # whole gauge, sits where the hunger row was
CX0, CY0, CW, CH = 1, 2, 79, 5   # channel inside the trough

def lerp(a, b, t): return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3)) + (255,)

def gradient(t):
    """Colour along the gauge: moss green, ochre, amber, ember red, deep red at the collapse mark."""
    stops = [(0.0, hexc('#5e8c35')), (0.17, hexc('#86a83a')), (0.39, hexc('#d8b53c')), (0.67, hexc('#e07a2a')),
             (0.9, hexc('#c43a22')), (1.0, hexc('#8c1414'))]
    for (t0, c0), (t1, c1) in zip(stops, stops[1:]):
        if t <= t1: return lerp(c0, c1, (t - t0) / (t1 - t0))
    return stops[-1][1]

def shade(c, k): return tuple(max(0, min(255, int(v * k))) for v in c[:3]) + (255,)

def main():
    rnd = random.Random(7)
    im = Image.new('RGBA', (128, 32), (0, 0, 0, 0))
    px = im.load()
    stone = [hexc('#3b3b3b'), hexc('#4a4a4a'), hexc('#575757'), hexc('#666666')]
    # Row 0: the empty trough. Rough stone rim with a dark recessed channel.
    for y in range(H):
        for x in range(W):
            edge = x == 0 or x == W - 1 or y == 0 or y == H - 1
            corner = (x in (0, W - 1)) and (y in (0, H - 1))
            if corner: continue
            if edge: px[x, y] = hexc('#1c1c1c'); continue
            c = stone[rnd.randrange(1, 4)]
            if y == 1: c = stone[3]            # lit top lip
            if y == H - 2: c = stone[0]        # shadowed bottom lip
            px[x, y] = c
    for y in range(CY0, CY0 + CH):
        for x in range(CX0 + 1, CX0 + CW - 1):
            px[x, y] = hexc('#141414') if y == CY0 else hexc('#221d1d')
    # a few cracks in the rim
    for x, y in [(12, 1), (13, 1), (40, 7), (41, 7), (66, 1), (67, 1), (68, 1)]: px[x, y] = stone[0]
    # Row 1 (y=10): the fill, a lit gradient bar the width of the channel.
    for x in range(CW - 2):
        c = gradient(x / (CW - 3))
        for dy in range(CH - 1):
            k = 1.25 if dy == 0 else 1.0 if dy < CH - 2 else 0.72
            px[CX0 + 1 + x, 10 + CY0 + 1 + dy] = shade(c, k)
        if x % 7 == 3: px[CX0 + 1 + x, 10 + CY0 + 1] = shade(c, 1.45)   # glints
    # Row 2 (y=20): a notch marker (3x9) - an iron rivet top and bottom with a thin line between.
    iron = [hexc('#2a2a2a'), hexc('#8a8a8a'), hexc('#d8d8d8')]
    art = ['.0.', '021', '.1.', '.1.', '.1.', '.1.', '.1.', '021', '.0.']
    for y, row in enumerate(art):
        for x, ch in enumerate(row):
            if ch != '.': px[x, 20 + y] = iron[int(ch)]
    # Same notch, passed (darkened and glowing ember line).
    art2 = ['.0.', '021', '.3.', '.3.', '.3.', '.3.', '.3.', '021', '.0.']
    for y, row in enumerate(art2):
        for x, ch in enumerate(row):
            if ch != '.': px[4 + x, 20 + y] = hexc('#ffb347') if ch == '3' else iron[int(ch)]
    path = os.path.join(ROOT, 'gui', 'disturbance.png')
    os.makedirs(os.path.dirname(path), exist_ok=True)
    im.save(path)
    im.crop((0, 0, 81, 30)).resize((81 * 6, 30 * 6), Image.NEAREST).save('/tmp/claude-0/s/166128514712/scratchpad/gauge_preview.png')

if __name__ == '__main__': main()
