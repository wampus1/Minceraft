"""Cutaway isometric preview of a boss vault hall from a block dump (not a game render).

  ./gradlew runGameTest -PdumpVault -q | grep VAULTBLOCK | sed 's/.*VAULTBLOCK //' > vault.txt
  python3 tools/vault_preview.py <minecraft client jar> vault.txt out.png

Two views from opposite corners, the ceiling and the two nearest walls cut away so the inside shows.
"""
import io, math, re, sys, zipfile
from PIL import Image, ImageDraw, ImageEnhance

jar, dump, out = sys.argv[1:4]
Z = zipfile.ZipFile(jar)
CACHE = {}

def tex(name):
    if name not in CACHE:
        try: CACHE[name] = Image.open(io.BytesIO(Z.read(f'assets/minecraft/textures/block/{name}.png'))).convert('RGBA').crop((0, 0, 16, 16))
        except KeyError: CACHE[name] = Image.new('RGBA', (16, 16), (255, 0, 255, 255))
    return CACHE[name]

TEX = {  # block -> (side, top)
    'vault_wall': ('tuff_bricks', 'tuff_bricks'), 'vault_cover': ('tuff_bricks', 'tuff_bricks'),
    'vault_floor': ('polished_tuff', 'polished_tuff'), 'vault_chiseled_tuff': ('chiseled_tuff', 'chiseled_tuff_top'),
    'vault_chiseled_tuff_bricks': ('chiseled_tuff_bricks', 'chiseled_tuff_bricks_top'),
    'vault_cut_copper': ('oxidized_cut_copper', 'oxidized_cut_copper'), 'vault_chiseled_copper': ('oxidized_chiseled_copper', 'oxidized_chiseled_copper'),
    'vault_grate': ('oxidized_copper_grate', 'oxidized_copper_grate'), 'vault_portcullis': ('oxidized_copper', 'oxidized_copper'),
    'boss_vault_gate': ('vault_front_off_ominous', 'vault_top_ominous'),
}

blocks = []
for line in open(dump):
    m = re.match(r'(-?\d+) (-?\d+) (-?\d+) Block\{\w+:(\w+)\}(?:\[(.*)\])?', line.strip())
    if not m: continue
    x, y, z, name, props = int(m[1]), int(m[2]), int(m[3]), m[4], m[5] or ''
    if name == 'vault_lamp': side = top = 'copper_bulb_lit' if 'lit=true' in props else 'copper_bulb'
    elif name in TEX: side, top = TEX[name]
    else: side = top = name if name != 'air' else None
    blocks.append((x, y, z, side, top))
W_ = max(abs(b[0]) for b in blocks)
TOP = max(b[1] for b in blocks)
S = 12
C = math.cos(math.radians(30))

def render(rot):
    pts = []
    for (x, y, z, side, top) in blocks:
        for _ in range(rot): x, z = -z - 1 + 1, x  # quarter turn
        if y == TOP or x <= -W_ or z <= -W_: continue  # cut away the ceiling and the two walls nearest the viewer
        pts.append((x, y, z, side, top))
    def P(x, y, z): return ((x - z) * C * S, -y * S - (x + z) * S * 0.5)
    xs = [P(b[0] + dx, b[1] + dy, b[2] + dz) for b in pts for dx in (0, 1) for dy in (0, 1) for dz in (0, 1)]
    minx = min(p[0] for p in xs) - 10; miny = min(p[1] for p in xs) - 10
    Wd = int(max(p[0] for p in xs) - minx) + 10; H = int(max(p[1] for p in xs) - miny) + 10
    im = Image.new('RGBA', (Wd, H), (24, 26, 32, 255))
    def face(img, o, u, v, shade):
        img = ImageEnhance.Brightness(img).enhance(shade)
        ox, oy = o[0] - minx, o[1] - miny
        a, b, c, d = u[0], v[0], u[1], v[1]
        det = a * d - b * c
        if abs(det) < 1e-6: return
        ia, ib, ic, id_ = d / det, -b / det, -c / det, a / det
        coeffs = (ia * 16, ib * 16, -(ia * ox + ib * oy) * 16, ic * 16, id_ * 16, -(ic * ox + id_ * oy) * 16)
        bx0 = int(min(ox, ox + u[0], ox + v[0], ox + u[0] + v[0])) - 1; by0 = int(min(oy, oy + u[1], oy + v[1], oy + u[1] + v[1])) - 1
        bx1 = int(max(ox, ox + u[0], ox + v[0], ox + u[0] + v[0])) + 2; by1 = int(max(oy, oy + u[1], oy + v[1], oy + u[1] + v[1])) + 2
        w, h = bx1 - bx0, by1 - by0
        c2 = (coeffs[0], coeffs[1], coeffs[2] + coeffs[0] * bx0 + coeffs[1] * by0, coeffs[3], coeffs[4], coeffs[5] + coeffs[3] * bx0 + coeffs[4] * by0)
        layer = img.transform((w, h), Image.AFFINE, c2, Image.NEAREST)
        m = Image.new('L', (w, h), 0)
        q = [(ox - bx0, oy - by0), (ox + u[0] - bx0, oy + u[1] - by0), (ox + u[0] + v[0] - bx0, oy + u[1] + v[1] - by0), (ox + v[0] - bx0, oy + v[1] - by0)]
        ImageDraw.Draw(m).polygon(q, fill=255)
        from PIL import ImageChops
        im.paste(layer, (bx0, by0), ImageChops.multiply(layer.split()[3], m))
    occupied = {(b[0], b[1], b[2]) for b in pts}
    for (x, y, z, side, top) in sorted(pts, key=lambda b: (-(b[0] + b[2]), b[1])):
        st, sm = tex(side), tex(top)
        top_p = P(x, y + 1, z)
        if (x, y + 1, z) not in occupied:
            face(sm, top_p, (P(x + 1, 0, z)[0] - P(x, 0, z)[0], P(x + 1, 0, z)[1] - P(x, 0, z)[1]),
                 (P(x, 0, z + 1)[0] - P(x, 0, z)[0], P(x, 0, z + 1)[1] - P(x, 0, z)[1]), 1.0)
        if (x, y, z - 1) not in occupied: face(st, top_p, (C * S, -0.5 * S), (0, S), 0.82)
        if (x - 1, y, z) not in occupied: face(st, P(x, y + 1, z + 1), (C * S, 0.5 * S), (0, S), 0.62)
    return im

a, b = render(0), render(2)
canvas = Image.new('RGBA', (a.width + b.width + 20, max(a.height, b.height)), (24, 26, 32, 255))
canvas.paste(a, (0, 0)); canvas.paste(b, (a.width + 20, 0))
canvas.save(out)
print('wrote', out, canvas.size)
