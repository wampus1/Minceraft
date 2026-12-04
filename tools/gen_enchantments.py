#!/usr/bin/env python3
"""Generate the enchantment overhaul data.

Usage: gen_enchantments.py <minecraft-common jar> <repo root>

- Vanilla stat enchantments get overrides with no effects and no supported items (they also get stripped
  from items in game), and every enchantment tag is rewritten to hold only the kept and new enchantments.
- The 16 new enchantments are written to data/minceraft/enchantment. Most of their behaviour is in Java
  (com.minceraft.enchant.Enchants); the JSON carries the attribute ones (Stride, Bracing).
"""
import json, os, sys, zipfile

jar, root = sys.argv[1], sys.argv[2]
DATA = os.path.join(root, "src/main/resources/data")
KEEP = ["silk_touch", "loyalty", "riptide", "channeling", "frost_walker", "soul_speed", "binding_curse", "vanishing_curse"]

def write(path, obj):
    full = os.path.join(DATA, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")

def cost(base, per=0):
    return {"base": base, "per_level_above_first": per}

# id: (supported items, slots, weight, anvil cost, min, max, exclusive group, effects)
# Low minimum costs, like vanilla's: a table with few bookshelves rolls levels under 10 and must still find these.
NEW = {
    "parry":        ("#minecraft:swords", ["mainhand"], 4, 2, 1, 50, None, {}),
    "lunge":        ("#minecraft:swords", ["mainhand"], 4, 2, 1, 50, None, {}),
    "cleave":       ("#minecraft:swords", ["mainhand"], 3, 4, 5, 55, None, {}),
    "timber":       ("#minecraft:axes", ["mainhand"], 4, 2, 1, 50, None, {}),
    "echo_sense":   ("#minecraft:pickaxes", ["mainhand"], 3, 4, 5, 55, None, {}),
    "steady":       ("#minecraft:pickaxes", ["mainhand"], 4, 2, 1, 50, None, {}),
    "unearth":      ("#minecraft:pickaxes", ["mainhand"], 2, 4, 9, 60, None, {}),
    "ricochet":     ("#minceraft:enchantable/ranged", ["mainhand"], 3, 4, 5, 55, "ranged", {}),
    "tether":       ("#minceraft:enchantable/ranged", ["mainhand"], 2, 4, 9, 60, "ranged", {}),
    "pinning":      ("#minecraft:enchantable/bow", ["mainhand"], 3, 4, 5, 55, None, {}),
    "grapple":      ("#minecraft:enchantable/fishing", ["mainhand"], 3, 4, 5, 55, None, {}),
    "lanternheart": ("#minecraft:enchantable/head_armor", ["head"], 4, 2, 1, 50, None, {}),
    "bracing":      ("#minecraft:enchantable/chest_armor", ["chest"], 4, 2, 1, 50, None, {
        "minecraft:attributes": [{"amount": 0.3, "attribute": "minecraft:knockback_resistance",
                                  "id": "minceraft:enchantment.bracing", "operation": "add_value"}]}),
    "stride":       ("#minecraft:enchantable/leg_armor", ["legs"], 4, 2, 1, 50, None, {
        "minecraft:attributes": [{"amount": 0.4, "attribute": "minecraft:step_height",
                                  "id": "minceraft:enchantment.stride", "operation": "add_value"}]}),
    "wallkick":     ("#minecraft:enchantable/foot_armor", ["feet"], 3, 4, 5, 55, None, {}),
    "sure_foot":    ("#minecraft:enchantable/foot_armor", ["feet"], 4, 2, 1, 50, None, {}),
}

with zipfile.ZipFile(jar) as z:
    vanilla = sorted(n.split("/")[-1][:-5] for n in z.namelist()
                     if n.startswith("data/minecraft/enchantment/") and n.endswith(".json"))
    for name in vanilla:
        if name in KEEP:
            continue
        d = json.loads(z.read(f"data/minecraft/enchantment/{name}.json"))
        d["effects"] = {}
        d["supported_items"] = "#minceraft:none"
        d.pop("primary_items", None)
        d.pop("exclusive_set", None)
        write(f"minecraft/enchantment/{name}.json", d)

write("minceraft/tags/item/none.json", {"values": []})
write("minceraft/tags/item/enchantable/ranged.json", {"values": ["#minecraft:enchantable/bow", "#minecraft:enchantable/crossbow"]})
write("minceraft/tags/enchantment/removed.json", {"values": [f"minecraft:{n}" for n in vanilla if n not in KEEP]})

for name, (items, slots, weight, anvil, lo, hi, group, effects) in NEW.items():
    d = {"anvil_cost": anvil, "description": {"translate": f"enchantment.minceraft.{name}"}, "effects": effects,
         "max_cost": cost(hi), "max_level": 1, "min_cost": cost(lo), "slots": slots,
         "supported_items": items, "weight": weight}
    if group:
        d["exclusive_set"] = f"#minceraft:exclusive_set/{group}"
    write(f"minceraft/enchantment/{name}.json", d)
groups = {}
for name, v in NEW.items():
    if v[6]:
        groups.setdefault(v[6], []).append(f"minceraft:{name}")
for g, members in groups.items():
    write(f"minceraft/tags/enchantment/exclusive_set/{g}.json", {"values": members})

new_ids = [f"minceraft:{n}" for n in NEW]
non_treasure = ["minecraft:silk_touch", "minecraft:loyalty", "minecraft:riptide", "minecraft:channeling"] + new_ids
tags = {
    "non_treasure": non_treasure,
    "in_enchanting_table": ["#minecraft:non_treasure"],
    "treasure": ["minecraft:binding_curse", "minecraft:vanishing_curse", "minecraft:soul_speed", "minecraft:frost_walker"],
    "tradeable": ["#minecraft:non_treasure", "minecraft:binding_curse", "minecraft:vanishing_curse", "minecraft:frost_walker"],
    "on_random_loot": ["#minecraft:non_treasure", "minecraft:binding_curse", "minecraft:vanishing_curse", "minecraft:frost_walker"],
    "on_mob_spawn_equipment": [],
    "on_traded_equipment": [],
    "tooltip_order": ["minecraft:binding_curse", "minecraft:vanishing_curse", "minecraft:riptide", "minecraft:channeling",
                      "minecraft:frost_walker", "minecraft:silk_touch", "minecraft:soul_speed", "minecraft:loyalty"] + new_ids,
}
for t, values in tags.items():
    write(f"minecraft/tags/enchantment/{t}.json", {"replace": True, "values": values})
# vanilla exclusive sets only listed removed enchantments (plus silk touch/fortune etc.); keep them harmless
for g in ["armor", "boots", "bow", "crossbow", "damage", "mining", "riptide"]:
    keep = {"boots": ["minecraft:frost_walker"], "riptide": ["minecraft:loyalty", "minecraft:channeling"]}.get(g, [])
    write(f"minecraft/tags/enchantment/exclusive_set/{g}.json", {"replace": True, "values": keep})
print(f"overrode {len(vanilla) - len(KEEP)} vanilla enchantments, wrote {len(NEW)} new ones")
