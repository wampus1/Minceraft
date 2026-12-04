"""Isometric preview of the statue from a block dump (not a game render).

  ./gradlew runGameTest -PdumpStatue -q | grep STATUEBLOCK | sed 's/.*STATUEBLOCK //' > statue.txt
  python3 tools/statue_preview.py <minecraft client jar> statue.txt out.png

Draws two views (front three-quarter and back three-quarter) with the real block textures, slabs at half height.
"""
import io, math, re, sys, zipfile
from PIL import Image, ImageEnhance

jar, dump, out = sys.argv[1:4]
Z = zipfile.ZipFile(jar)
CACHE = {}

def tex(name):
    if name not in CACHE:
        try: CACHE[name] = Image.open(io.BytesIO(Z.read(f'assets/minecraft/textures/block/{name}.png'))).convert('RGBA').crop((0, 0, 16, 16))
        except KeyError: CACHE[name] = Image.new('RGBA', (16, 16), (255, 0, 255, 255))
    return CACHE[name]

# block -> (side texture, top texture)
TEX = {
    'smooth_sandstone': ('sandstone_top', 'sandstone_top'), 'sandstone': ('sandstone', 'sandstone_top'),
    'cut_sandstone': ('cut_sandstone', 'sandstone_top'), 'chiseled_sandstone': ('chiseled_sandstone', 'sandstone_top'),
    'smooth_stone': ('smooth_stone', 'smooth_stone'), 'stone_bricks': ('stone_bricks', 'stone_bricks'),
    'mossy_stone_bricks': ('mossy_stone_bricks', 'mossy_stone_bricks'), 'cracked_stone_bricks': ('cracked_stone_bricks', 'cracked_stone_bricks'),
    'chiseled_stone_bricks': ('chiseled_stone_bricks', 'chiseled_stone_bricks'),
}
SLAB = {'smooth_sandstone_slab': 'smooth_sandstone', 'cut_sandstone_slab': 'cut_sandstone', 'sandstone_slab': 'sandstone',
        'smooth_stone_slab': None, 'stone_brick_slab': 'stone_bricks'}

blocks = []
for line in open(dump):
    m = re.match(r'(-?\d+) (-?\d+) (-?\d+) Block\{\w+:(\w+)\}(?:\[(.*)\])?', line.strip())
    if not m: continue
    x, y, z, name, props = int(m[1]), int(m[2]), int(m[3]), m[4], m[5] or ''
    y0, y1 = 0.0, 1.0
    if name in SLAB:
        t = re.search(r'type=(\w+)', props)[1]
        if t == 'bottom': y1 = 0.5
        elif t == 'top': y0 = 0.5
        base = SLAB[name]
        side, top = (('smooth_stone_slab_side', 'smooth_stone') if base is None else TEX[base])
    elif name in TEX: side, top = TEX[name]
    else: side = top = None  # the statue heart: drawn as a red block
    blocks.append((x, y, z, y0, y1, side, top))

S = 18
C = math.cos(math.radians(30))

def render(flip):
    pts = []
    for (x, y, z, y0, y1, side, top) in blocks:
        if flip: x, z = -x - 1, -z - 1
        pts.append((x, y, z, y0, y1, side, top))
    def P(x, y, z): return ((x - z) * C * S, -y * S - (x + z) * S * 0.5)
    xs = [P(b[0] + dx, b[1] + dy, b[2] + dz) for b in pts for dx in (0, 1) for dy in (0, 1) for dz in (0, 1)]
    minx = min(p[0] for p in xs) - 10; miny = min(p[1] for p in xs) - 10
    W = int(max(p[0] for p in xs) - minx) + 10; H = int(max(p[1] for p in xs) - miny) + 10
    im = Image.new('RGBA', (W, H), (36, 40, 50, 255))
    def face(img, o, u, v, shade):
        img = ImageEnhance.Brightness(img).enhance(shade)
        ox, oy = o[0] - minx, o[1] - miny
        a, b, c, d = u[0], v[0], u[1], v[1]
        det = a * d - b * c
        if abs(det) < 1e-6: return
        ia, ib, ic, id_ = d / det, -b / det, -c / det, a / det
        # input (texture px in 0..16) for output px: t = M^-1 (p - o) * 16
        coeffs = (ia * 16, ib * 16, -(ia * ox + ib * oy) * 16, ic * 16, id_ * 16, -(ic * ox + id_ * oy) * 16)
        layer = img.transform((W, H), Image.AFFINE, coeffs, Image.NEAREST)
        # mask to the parallelogram
        from PIL import ImageDraw
        m = Image.new('L', (W, H), 0)
        q = [(ox, oy), (ox + u[0], oy + u[1]), (ox + u[0] + v[0], oy + u[1] + v[1]), (ox + v[0], oy + v[1])]
        ImageDraw.Draw(m).polygon(q, fill=255)
        im.paste(layer, (0, 0), Image.composite(layer.split()[3], Image.new('L', (W, H), 0), m))
    occupied = {(b[0], b[1], b[2]) for b in pts if b[4] - b[3] == 1.0}
    for (x, y, z, y0, y1, side, top) in sorted(pts, key=lambda b: (-(b[0] + b[2]), b[1])):
        if side is None:
            st = sm = Image.new('RGBA', (16, 16), (210, 30, 50, 255))
        else:
            st, sm = tex(side), tex(top)
        h = y1 - y0
        sc = sm  # top texture
        sd = st.crop((0, int(16 * (1 - y1)), 16, int(16 * (1 - y0)))).resize((16, 16), Image.NEAREST) if h < 1 else st
        top_p = P(x, y + y1, z)
        if (x, y + 1, z) not in occupied or y1 < 1:
            face(sc, top_p, (P(x + 1, 0, z)[0] - P(x, 0, z)[0], P(x + 1, 0, z)[1] - P(x, 0, z)[1]),
                 (P(x, 0, z + 1)[0] - P(x, 0, z)[0], P(x, 0, z + 1)[1] - P(x, 0, z)[1]), 1.0)
        # north face (z), west face (x)
        if (x, y, z - 1) not in occupied:
            face(sd, top_p, (C * S, -0.5 * S), (0, h * S), 0.82)
        if (x - 1, y, z) not in occupied:
            o = P(x, y + y1, z + 1)
            face(sd, o, (C * S, 0.5 * S), (0, h * S), 0.62)
    return im

a, b = render(False), render(True)
canvas = Image.new('RGBA', (a.width + b.width + 20, max(a.height, b.height)), (36, 40, 50, 255))
canvas.paste(a, (0, 0)); canvas.paste(b, (a.width + 20, 0))
canvas.save(out)
print('wrote', out, canvas.size)
