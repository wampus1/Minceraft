"""Container GUI textures in the vanilla style: #C6C6C6 panel with a light/dark bevel, inset 18x18 slots."""
import os
from PIL import Image
from textures import ROOT, hexc

PANEL, LIGHT, DARK, EDGE = hexc('#c6c6c6'), hexc('#ffffff'), hexc('#555555'), hexc('#000000')
SLOT_BG, SLOT_DARK, SLOT_LIGHT = hexc('#8b8b8b'), hexc('#373737'), hexc('#ffffff')

def panel(im, x0, y0, w, h):
    px = im.load()
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            px[x, y] = PANEL
    # black outline with clipped corners, then a 2px white top-left and dark bottom-right bevel
    for x in range(x0 + 2, x0 + w - 2): px[x, y0] = EDGE; px[x, y0 + h - 1] = EDGE
    for y in range(y0 + 2, y0 + h - 2): px[x0, y] = EDGE; px[x0 + w - 1, y] = EDGE
    for c in [(x0 + 1, y0 + 1), (x0 + w - 2, y0 + h - 2), (x0 + w - 2, y0 + 1), (x0 + 1, y0 + h - 2)]: px[c] = EDGE
    for c in [(x0, y0), (x0 + 1, y0), (x0, y0 + 1), (x0 + w - 1, y0 + h - 1), (x0 + w - 2, y0 + h - 1), (x0 + w - 1, y0 + h - 2),
              (x0 + w - 1, y0), (x0 + w - 2, y0), (x0 + w - 1, y0 + 1), (x0, y0 + h - 1), (x0 + 1, y0 + h - 1), (x0, y0 + h - 2)]:
        px[c] = (0, 0, 0, 0)
    for x in range(x0 + 2, x0 + w - 3): px[x, y0 + 1] = LIGHT; px[x, y0 + 2] = LIGHT
    for y in range(y0 + 2, y0 + h - 3): px[x0 + 1, y] = LIGHT; px[x0 + 2, y] = LIGHT
    for x in range(x0 + 3, x0 + w - 2): px[x, y0 + h - 2] = DARK; px[x, y0 + h - 3] = DARK
    for y in range(y0 + 3, y0 + h - 2): px[x0 + w - 2, y] = DARK; px[x0 + w - 3, y] = DARK
    px[x0 + 3, y0 + 3] = LIGHT
    px[x0 + w - 4, y0 + h - 4] = DARK

def slot(im, x, y, bg=SLOT_BG, dark=SLOT_DARK, light=SLOT_LIGHT):
    """An 18x18 inset slot whose item sits at (x, y) - so the slot box starts at (x-1, y-1)."""
    px = im.load()
    x0, y0 = x - 1, y - 1
    for yy in range(y0, y0 + 18):
        for xx in range(x0, x0 + 18): px[xx, yy] = bg
    for i in range(17): px[x0 + i, y0] = dark; px[x0, y0 + i] = dark
    for i in range(1, 18): px[x0 + i, y0 + 17] = light; px[x0 + 17, y0 + i] = light
    px[x0 + 17, y0] = bg; px[x0, y0 + 17] = bg

def inset(im, x0, y0, w, h, bg=SLOT_BG):
    px = im.load()
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w): px[x, y] = bg
    for x in range(x0, x0 + w - 1): px[x, y0] = SLOT_DARK
    for y in range(y0, y0 + h - 1): px[x0, y] = SLOT_DARK
    for x in range(x0 + 1, x0 + w): px[x, y0 + h - 1] = SLOT_LIGHT
    for y in range(y0 + 1, y0 + h): px[x0 + w - 1, y] = SLOT_LIGHT

def ghost(im, icon_path, x, y, tint=(0x80, 0x80, 0x80), alpha=0.32):
    """A faint silhouette of an item inside an empty slot, like vanilla's armor/fuel slot hints."""
    icon = Image.open(icon_path).convert('RGBA')
    px = im.load()
    for yy in range(16):
        for xx in range(16):
            if icon.getpixel((xx, yy))[3] > 0:
                r, g, b, a = px[x + xx, y + yy]
                lum = sum(icon.getpixel((xx, yy))[:3]) / 765
                shade = 0.75 + 0.25 * lum
                t = tuple(int(c * shade) for c in tint)
                px[x + xx, y + yy] = tuple(int(r * (1 - alpha) + t[i] * alpha) for i, r in enumerate((r, g, b))) + (255,)

def shrine():
    im = Image.new('RGBA', (256, 256), (0, 0, 0, 0))
    W, H = 176, 178
    panel(im, 0, 0, W, H)
    # socket tray behind the shard sockets, in deepslate tones
    inset(im, 6, 18, 148, 40, hexc('#4a4a52'))
    shard = os.path.join(ROOT, 'item/deep_shard.png')
    for i in range(16):
        x, y = 8 + (i % 8) * 18, 20 + (i // 8) * 18
        slot(im, x, y, hexc('#2c2c33'), hexc('#18181c'), hexc('#6e6e78'))
        ghost(im, shard, x, y, tint=(0x5a, 0x7a, 0x80), alpha=0.35)
    slot(im, 8, 62)
    glow = '/tmp/glowstone_dust.png'
    if os.path.exists(glow): ghost(im, glow, 8, 62)
    # progress trough for the timer
    inset(im, 30, 72, 140, 7, hexc('#373737'))
    for x, y in [(8 + c * 18, 96 + r * 18) for r in range(3) for c in range(9)] + [(8 + c * 18, 154) for c in range(9)]:
        slot(im, x, y)
    # the bar fill, drawn by the screen from (0, 180): sculk-cyan with a bright top edge
    ramp = [hexc('#7ff7ee'), hexc('#2fc8c4'), hexc('#1d9aa0'), hexc('#137277'), hexc('#0d555a')]
    px = im.load()
    for x in range(138):
        for y in range(5): px[x, 180 + y] = ramp[y]
    os.makedirs(os.path.join(ROOT, 'gui/container'), exist_ok=True)
    im.save(os.path.join(ROOT, 'gui/container/delvers_shrine.png'))

def statue():
    """The Statue of the Ages screen (216x174): hearts tray, gift tray with a progress trough, list of nearby
    players. Buttons are vanilla widgets drawn by the screen."""
    im = Image.new('RGBA', (256, 256), (0, 0, 0, 0))
    panel(im, 0, 0, 216, 174)
    sand, sand_dark = hexc('#d8c99c'), hexc('#b9a876')
    inset(im, 7, 17, 202, 30, hexc('#5a3a3a'))           # hearts tray, a deep red like the HUD heart's shadow
    inset(im, 7, 51, 202, 28, sand)                      # gift tray, in the statue's limestone
    inset(im, 31, 69, 108, 6, hexc('#373737'))           # active-days trough
    inset(im, 7, 93, 202, 50, hexc('#8b8b8b'))           # nearby players
    px = im.load()
    for x in range(8, 208):                              # faint courses in the limestone tray
        for y in (59, 67):
            if px[x, y] == sand: px[x, y] = sand_dark
    # trough fill, drawn by the screen from (0, 180): warm heart red
    ramp = [hexc('#ff8a8a'), hexc('#e23a3a'), hexc('#b51e1e'), hexc('#7c1010')]
    for x in range(106):
        for y in range(4): px[x, 180 + y] = ramp[y]
    im.save(os.path.join(ROOT, 'gui/container/statue.png'))

def ages():
    """The statue's Ages screen (216x210): a header tray (age, your share), seven requirement rows each with an item
    slot and a progress trough, and room for the Back button. Buttons are vanilla widgets drawn by the screen."""
    im = Image.new('RGBA', (256, 256), (0, 0, 0, 0))
    panel(im, 0, 0, 216, 210)
    sand, sand_dark = hexc('#d8c99c'), hexc('#b9a876')
    inset(im, 7, 17, 202, 30, sand)                      # header, in the statue's limestone
    inset(im, 139, 37, 66, 6, hexc('#373737'))           # share trough
    inset(im, 7, 50, 202, 130, hexc('#8b8b8b'))          # requirement list
    px = im.load()
    for x in range(8, 208):                              # a faint course in the limestone
        if px[x, 32] == sand: px[x, 32] = sand_dark
    for i in range(7):
        y = 51 + i * 18
        slot(im, 9, y + 1)
        inset(im, 29, y + 11, 102, 5, hexc('#373737'))   # delivered trough
    # fills drawn by the screen: amethyst for delivered (0, 220), gold for your part (0, 226), green when done (0, 232)
    for row, ramp in ((220, ['#e6c6ff', '#b07de8', '#7d4fb8']), (226, ['#fff2a8', '#f2c230', '#b88a10']),
                      (232, ['#b8ffb0', '#52d64a', '#2a8f24'])):
        for x in range(100):
            for y in range(3): px[x, row + y] = hexc(ramp[y])
    im.save(os.path.join(ROOT, 'gui/container/ages.png'))

def vanilla_sprite(name):
    """A sprite from the Minecraft client jar in Loom's cache, or None if it isn't there."""
    import glob, io, zipfile
    for jar in glob.glob(os.path.expanduser('~/.gradle/caches/fabric-loom/*/minecraft-client.jar')):
        with zipfile.ZipFile(jar) as z:
            try: return Image.open(io.BytesIO(z.read('assets/minecraft/textures/gui/sprites/' + name + '.png'))).convert('RGBA')
            except KeyError: pass
    return None

def silhouette(im, sprite, x, y, color):
    """Paint the sprite's shape flat in {@code color}, like the empty arrow and flame of a furnace."""
    if sprite is None: return
    px = im.load()
    for yy in range(sprite.height):
        for xx in range(sprite.width):
            p = sprite.getpixel((xx, yy))
            if p[3] > 0 and p[:3] != (198, 198, 198): px[x + xx, y + yy] = color  # the sprite sits on panel grey

def cooking_pot():
    """The Cooking Pot screen (212x176): a food tray, a seasoning tray, a platter slot over the fire, an arrow to the
    meal it would make, then the inventory. The fill of the arrow and flame are vanilla furnace sprites drawn live."""
    im = Image.new('RGBA', (256, 256), (0, 0, 0, 0))
    panel(im, 0, 0, 212, 176)
    inset(im, 6, 17, 58, 40, hexc('#7a5634'))            # food tray, a wooden board
    inset(im, 70, 17, 58, 40, hexc('#5d7044'))           # seasoning tray, herb green
    px = im.load()
    for y in (27, 46):                                   # board grain
        for x in range(7, 63):
            if px[x, y] == hexc('#7a5634'): px[x, y] = hexc('#6a4a2c')
    for i in range(6):
        slot(im, 8 + (i % 3) * 18, 19 + (i // 3) * 18, hexc('#9c7a55'), hexc('#4a321c'), hexc('#c9a77e'))
        slot(im, 72 + (i % 3) * 18, 19 + (i // 3) * 18, hexc('#869a6a'), hexc('#3a4a28'), hexc('#b4c79a'))
    slot(im, 136, 28)
    ghost(im, os.path.join(ROOT, 'item/platter.png'), 136, 28)
    silhouette(im, vanilla_sprite('container/furnace/lit_progress'), 137, 48, hexc('#8b8b8b'))  # the fire under it
    silhouette(im, vanilla_sprite('container/furnace/burn_progress'), 156, 29, hexc('#8b8b8b'))
    inset(im, 182, 23, 26, 26)                           # the meal, like a furnace's output
    for x, y in [(26 + c * 18, 94 + r * 18) for r in range(3) for c in range(9)] + [(26 + c * 18, 152) for c in range(9)]:
        slot(im, x, y)
    im.save(os.path.join(ROOT, 'gui/container/cooking_pot.png'))

if __name__ == '__main__':
    shrine()
    statue()
    ages()
    cooking_pot()
