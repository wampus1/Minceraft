import json, os, sys, glob
src = sys.argv[1]; out = sys.argv[2]
MAT = {"helmet":2,"chestplate":3,"leggings":2,"boots":1,"sword":1,"axe":1,"pickaxe":1,"shovel":1,"hoe":1}
n = 0
for f in glob.glob(os.path.join(src, "**/*.json"), recursive=True):
    rel = os.path.relpath(f, src)
    d = json.load(open(f))
    gives = d.get("gives", {}).get("id", "")
    name = gives.split(":")[-1]
    changed = False
    if name in ("bow", "crossbow", "fishing_rod") and "given_item_modifier" in d:
        del d["given_item_modifier"]; changed = True
    tier, _, piece = name.partition("_")
    if tier in ("iron", "diamond") and piece in MAT and d.get("wants", {}).get("id") == "minecraft:emerald":
        d.pop("given_item_modifier", None)
        base = d["wants"].get("count", 1)
        d["wants"]["count"] = max(1, round(base * (0.75 if tier == "diamond" else 0.6)))
        d["additional_wants"] = {"id": "minecraft:" + ("diamond" if tier == "diamond" else "iron_ingot"), "count": MAT[piece]}
        changed = True
    if changed:
        p = os.path.join(out, rel); os.makedirs(os.path.dirname(p), exist_ok=True)
        json.dump(d, open(p, "w"), indent=2); n += 1
        print(rel, gives, d["wants"]["count"], d.get("additional_wants"))
print(n, "overrides")
