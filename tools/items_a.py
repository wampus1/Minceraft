from textures import *

def deep_shard():
    """A shard of deepslate crystal with a sculk-lit seam: chunky, faceted, lit facet up-left."""
    s = Sprite()
    s.ramp('rock', '#0b1317', '#15242b', '#1f3640', '#2c4c57', '#3f6a74', '#5b8f96')
    s.ramp('glow', '#0f6b6c', '#22a8a2', '#5be6d6', '#c4fff4')
    art = [
        "................",
        "...........00...",
        "..........0hg0..",
        ".........05h30..",
        "........054g30..",
        ".......054g320..",
        "......054g320...",
        ".....054g320....",
        "....054G320.....",
        "...054G320..00..",
        "..054G320..0h0..",
        "..04G320..04g0..",
        "..0G320..04G20..",
        "..0320..0432 0..",
        "...000..00000...",
        "................",
    ]
    leg = {'0': ('rock', 0), '1': ('rock', 1), '2': ('rock', 2), '3': ('rock', 3), '4': ('rock', 4), '5': ('rock', 5),
           'G': ('glow', 1), 'g': ('glow', 2), 'h': ('glow', 3)}
    s.pixels(art, leg)
    s.put(12, 13, 'rock', 0)
    s.save('item/deep_shard.png')

def boss_key():
    """Built like a trial key (heavy head with two eyes, collar, toothed shaft), in vault materials:
    a polished-blackstone head with gilded merlons and soul-blue eyes, and a gold shaft."""
    s = Sprite()
    s.ramp('stone', '#110e16', '#1f1a26', '#2d2736', '#3d3648', '#51485e', '#6b617a')
    s.ramp('gold', '#4f1f04', '#8a4508', '#c27b12', '#e8b021', '#fadb50', '#fff7b0')
    s.ramp('eye', '#0b3d57', '#2ba3d6', '#9af6ff')
    art = [
        "....0a0a0a0.....",
        "...0cdcdcdc0....",
        "...045555540....",
        "...04EF5EF40....",
        "...03e434e30....",
        "....0322230.....",
        ".....01110......",
        "......BLMB......",
        "......BLDB......",
        "......BMDB......",
        "......BLDBBB....",
        "......BMDDCB....",
        "......BLDBB.....",
        "......BMDDCB....",
        "......BMDCB.....",
        "......BBBBB.....",
    ]
    leg = {'0': ('stone', 0), '1': ('stone', 1), '2': ('stone', 2), '3': ('stone', 3), '4': ('stone', 4), '5': ('stone', 5),
           'a': ('gold', 4), 'c': ('gold', 2), 'd': ('gold', 3),
           'E': ('eye', 2), 'F': ('eye', 1), 'e': ('stone', 1),
           'B': ('gold', 1), 'C': ('gold', 2), 'D': ('gold', 3), 'L': ('gold', 5), 'M': ('gold', 4)}
    s.pixels(art, leg)
    s.save('item/boss_key.png')

def boss_core():
    """What the vault Wither leaves behind: a blackened core split open on a violet soul fire."""
    s = Sprite()
    s.ramp('shell', '#0b090e', '#17131c', '#231e2a', '#312a3a', '#433a4f', '#5d526b')
    s.ramp('fire', '#3d0f5a', '#7224aa', '#aa52e6', '#e2abff', '#fdf3ff')
    body = poly((5, 1.5), (11, 1.5), (14.5, 5), (14.5, 11), (11, 14.5), (5, 14.5), (1.5, 11), (1.5, 5))
    s.fill(body, 'shell', lit_sphere(8, 8, 7.2, 1, 5.4))
    s.outline()
    # glowing heart and the cracks running out from it
    glow = {(7, 7): 4, (8, 7): 3, (7, 8): 3, (8, 8): 2,
            (6, 6): 2, (5, 5): 1, (5, 4): 1, (9, 6): 2, (10, 5): 1, (11, 4): 1,
            (9, 9): 2, (10, 10): 1, (10, 11): 1, (6, 9): 2, (5, 10): 1, (4, 11): 1, (7, 10): 1, (7, 11): 1}
    for (x, y), t in glow.items(): s.put(x, y, 'fire', t)
    for x, y in [(4, 3), (5, 3), (3, 4)]: s.put(x, y, 'shell', 5)
    s.save('item/boss_core.png')

if __name__ == '__main__':
    deep_shard(); boss_key(); boss_core()
