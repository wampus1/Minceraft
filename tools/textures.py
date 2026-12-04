"""Generates Minceraft's textures (python3 tools/textures.py). Every sprite is built from shapes and shaded the way
vanilla items are: a hue-shifted ramp per material, light from the top-left, an inner outline in the material's
darkest tone, and a few hand-placed highlight pixels."""
import math, os, sys
from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'assets', 'minceraft', 'textures')

def hexc(h):
    h = h.lstrip('#'); return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), 255)

class Sprite:
    """A grid of (material, tone) cells. Tone 0 is the darkest (outline) colour of the material's ramp."""
    def __init__(self, w=16, h=16):
        self.w, self.h = w, h
        self.cells = [[None] * w for _ in range(h)]
        self.ramps = {}

    def ramp(self, name, *colors): self.ramps[name] = [hexc(c) for c in colors]; return self

    def inside(self, x, y): return 0 <= x < self.w and 0 <= y < self.h

    def put(self, x, y, mat, tone):
        if self.inside(x, y): self.cells[y][x] = (mat, tone)

    def get(self, x, y): return self.cells[y][x] if self.inside(x, y) else None

    def fill(self, test, mat, shade):
        """Fill every pixel where test(x+.5, y+.5) holds; shade(x, y) gives the tone (clamped to the ramp)."""
        n = len(self.ramps[mat])
        for y in range(self.h):
            for x in range(self.w):
                if test(x + 0.5, y + 0.5):
                    self.cells[y][x] = (mat, max(1, min(n - 1, int(round(shade(x + 0.5, y + 0.5))))))

    def outline(self, mats=None, tone=0, diagonal=False):
        """Darken silhouette edges (pixels touching transparency) of the given materials."""
        edge = []
        for y in range(self.h):
            for x in range(self.w):
                c = self.cells[y][x]
                if c is None or (mats and c[0] not in mats): continue
                nbrs = [(1, 0), (-1, 0), (0, 1), (0, -1)] + ([(1, 1), (-1, -1), (1, -1), (-1, 1)] if diagonal else [])
                if any(self.get(x + dx, y + dy) is None for dx, dy in nbrs): edge.append((x, y, c[0]))
        for x, y, m in edge: self.cells[y][x] = (m, tone)
        return self

    def border(self, mat_from, mat_to, tone):
        """Pixels of mat_from touching mat_to become tone (seams between materials)."""
        hits = []
        for y in range(self.h):
            for x in range(self.w):
                c = self.cells[y][x]
                if c and c[0] == mat_from and any((self.get(x + dx, y + dy) or (None,))[0] == mat_to for dx, dy in [(1, 0), (-1, 0), (0, 1), (0, -1)]):
                    hits.append((x, y))
        for x, y in hits: self.cells[y][x] = (mat_from, tone)

    def pixels(self, art, legend):
        """Hand-placed pixels: art is a list of strings, legend maps chars to (mat, tone) or None (clear)."""
        for y, row in enumerate(art):
            for x, ch in enumerate(row):
                if ch in legend: self.cells[y][x] = legend[ch]
        return self

    def image(self):
        im = Image.new('RGBA', (self.w, self.h), (0, 0, 0, 0))
        for y in range(self.h):
            for x in range(self.w):
                c = self.cells[y][x]
                if c: im.putpixel((x, y), self.ramps[c[0]][c[1]])
        return im

    def save(self, rel):
        path = os.path.join(ROOT, rel)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        self.image().save(path)
        return self

# ---------------------------------------------------------------- shape helpers

def ellipse(cx, cy, rx, ry): return lambda x, y: ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2 <= 1

def poly(*pts):
    def test(x, y):
        inside = False
        j = len(pts) - 1
        for i in range(len(pts)):
            xi, yi = pts[i]; xj, yj = pts[j]
            if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / (yj - yi) + xi: inside = not inside
            j = i
        return inside
    return test

def rect(x0, y0, x1, y1): return lambda x, y: x0 <= x < x1 and y0 <= y < y1

def lit_sphere(cx, cy, r, lo, hi, lx=-0.6, ly=-0.7):
    """Tone for a sphere lit from the top-left: lo at the shadow side, hi at the highlight."""
    def shade(x, y):
        nx, ny = (x - cx) / r, (y - cy) / r
        nz = math.sqrt(max(0.0, 1 - nx * nx - ny * ny))
        d = max(0.0, nx * lx + ny * ly + nz * 0.55)
        return lo + (hi - lo) * min(1.0, d)
    return shade

def across(ax, ay, bx, by, lo, hi):
    """Tone by which side of the line a->b a pixel is on (left side lit): for faceted bars and shards."""
    dx, dy = bx - ax, by - ay
    ln = math.hypot(dx, dy)
    def shade(x, y):
        side = ((x - ax) * dy - (y - ay) * dx) / ln  # >0 right of the axis
        return (lo + hi) / 2 - side * (hi - lo) / 3
    return shade
