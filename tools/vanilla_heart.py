"""The Heart Gift uses the vanilla HUD heart as its texture.

Usage: python3 tools/vanilla_heart.py <minecraft client jar>
(e.g. ~/.gradle/caches/fabric-loom/26.3/minecraft-client.jar). Copies gui/sprites/hud/heart/full.png as-is.
"""
import os, sys, zipfile

OUT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'assets', 'minceraft', 'textures', 'item', 'heart_token.png')
with zipfile.ZipFile(sys.argv[1]) as z, open(OUT, 'wb') as f:
    f.write(z.read('assets/minecraft/textures/gui/sprites/hud/heart/full.png'))
print('wrote', os.path.normpath(OUT))
