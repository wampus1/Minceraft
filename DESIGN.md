# Minceraft design

The agreed design for the mod. **Status** marks what's built: ✅ done, ⏳ not yet.
All numbers are defaults; they live in `config/minceraft.json`.

---

## 0. Show, don't tell
Features never send chat or action-bar text. Outcomes are conveyed with sounds and particles (`util/Fx`): deny = vault clunk + smoke, locked by age = chain rattle + large smoke, success = chime + sparkles, heart lost = break + damage marks, heart gained = pling + hearts. The age name title on an age change and the duel invitation (needs a reply) are the only text. Boons are shown as a HUD icon row (`BoonHud` payload → `ClientBoons`).

## 1. Hearts and PvP ✅
- Start 10 max hearts, cap 10, floor 3. Keep inventory on death (game rule set on server start).
- Any death: −1 max heart (nothing at the floor).
- PvP kill: the killer also loses 1 max heart and gets Resistance II for 90 s. Kill credit = last player to deal damage within 10 s (so lava, falls and TNT count).
- Floor exception: killing a 3-heart player who struck you first (within a 30 s fight window) costs nothing.
- Combat log: leaving within 15 s of PvP damage counts as a death.

## 2. Statue of the Ages ✅
Op-built at spawn (`/minceraft statue`, `StatueBuilder`): modelled on the Archaic Cypriot limestone votaries (bearded men in a tall conical cap and an ankle-length robe, holding an offering; the Met's Cesnola collection). About 22 blocks tall in sandstone on a 9×9 stepped stone-brick base: robe with chiton folds and a diagonal himation band, long squared beard, hair down the back, conical cap over a band, forearms bent forward cupping the statue block (the heart, 10 up and 3 forward of the base centre), which renders as a spinning, bobbing Heart Token display. `tools/statue_preview.py` draws it from a block dump (`./gradlew runGameTest -PdumpStatue`). The figure and heart are unbreakable in survival. Right-clicking the heart, or the figure's stone empty-handed, opens the statue's own screen (`StatueMenu` with an `ExtendedMenuType`, `StatueScreen`): HUD hearts with the cap and floor, the heart gift with an active-day trough, up to 3 nearby players with +1/+2 buttons, and Ages / Collect buttons:
- **Heart Gift**: every 3 *active days* (calendar day with ≥5 min online) a player can make a Heart Gift item worth +2 max hearts. The maker can't use it; it can be traded; it fades once the maker's next gift is available.
- **Give hearts**: offer 1 or 2 of your own max hearts to a player within 8 blocks of the statue; the offered heart floats over the giver (an ItemDisplay that follows them) and the receiver right-clicks the giver to take it; it fades after 60 s. Floor and cap enforced. A combat log strikes visual-only lightning where the player was.
- **Contribute to the next age** (§4): the Ages button opens its own screen (`AgeMenu`, `AgeScreen`): the current and next age, your share against the payout line, and one row per requirement with a delivered trough (your part in gold, green when done) and a Give button.
- **Collect items**: duel stakes owed to offline players, age payouts.

## 3. Duels ✅
- `/duel <player> [hearts] [items]`, `/duel accept|deny|forfeit`. Request expires after 30 s.
- Item wagers: each side fills a one-row stake chest; closing it locks the stakes.
- 3 s countdown with number titles, then a horn. The winner gets fireworks; no result text. Lethal damage from the opponent drops the loser to 1 HP (Resistance V 5 s) instead of killing them. No hearts are lost to each other except the wager.
- Ends on defeat, forfeit, logout (= loss), 10 min (draw) or 100+ blocks apart (draw). Draws return stakes. If the winner is at the cap, wagered hearts go back to the loser.
- Third parties hitting a duelist follow normal PvP rules.

## 4. Ages ✅
Server-wide progression: Iron → Diamond → Redstone → Dimensional → Enchanting → Netherite.

| Age | Restrictions | Cost to leave | Payout pool |
|---|---|---|---|
| Iron | No diamond/netherite crafting, no enchanting, no redstone power, no Nether/End | 128 raw iron, 128 coal, 128 wood, 32 diamonds, 2 Elder Eyes | 256 diamonds, 64 iron ingots, 128 wood |
| Diamond | No netherite crafting, no enchanting, no redstone power, no Nether/End | 228 redstone, 48 diamonds, 64 redstone-crafted items (max 16 per type), 4 Ominous Trial Keys, 1 Boss Core | 128 redstone blocks, 128 quartz, 32 diamonds, 64 iron ingots, 1 Boss Key per player |
| Redstone | No netherite crafting, no enchanting, no Nether/End | 4 Echo Shards, 1 Warden Catalyst (+ grind half TBD) | TBD |
| Dimensional | No netherite crafting, no enchanting | TBD | TBD |
| Enchanting | No netherite crafting | TBD | TBD |
| Netherite | — | — | — |

- Locked tiers are only **uncraftable**; gear obtained another way works fully.
- Before the Enchanting age: enchanting table off, books can't be applied (librarians still sell them).
- Redstone before its age: levers/buttons/plates may directly power doors, trapdoors, gates, bells; dust, torches, repeaters, comparators, observers, pistons, powered/detector/activator rails, dispensers, droppers, hoppers and crafters **can't be placed** (implemented as a placement block, so world-generated contraptions such as trial chamber traps still work).
- Contributions: each grind line weighs equally. Max 15% per player (or 100/active players % when fewer than 7 are active); under 4% gets no payout. Adventure items are exempt and credit everyone within 32 blocks of the kill.
- Payouts are a shared pool split evenly among eligible contributors (remainder goes to the biggest contributors); offline players receive theirs automatically on their next login.
- Elder Guardians drop an Elder Eye and the Warden a Warden Catalyst; the vault Wither drops the Boss Core (§5).
- Redstone-crafted items accepted: repeater, redstone torch, piston, sticky piston, observer, dispenser, dropper, redstone lamp, note block, powered/detector/activator rail, target, compass, clock.
- Boss Keys also drop from ominous vaults (5% per opening).

## 5. Bosses ✅
- **Elder Guardian**: one per monument (the top penthouse, hollowed on first approach into a hall 5 blocks wider each side and up to 5 taller, under the sea surface), 400 HP (+50%/extra player), boss bar, dash, block-piercing laser (not monument blocks), wall-bouncing prismatic laser below 50%, Mining Fatigue II; summons guardians at 66%. Drops 1 Elder Eye.
- **Warden**: 16 melee, 500 HP (+40%/extra player), boss bar, one per ancient city; telegraphed sonic boom (tracks the target, locks 0.5 s before firing), seismic slam rings that follow the terrain (up 4, down 6), sculk eruptions, darkness pulses; aggro follows loudest vibration; immune to dripstone/anvils/suffocation/fall/lava; burrows to unreachable targets. Drops Warden Catalyst.
- **Boss vault** (opened by a Boss Key): bullet-hell Wither, 600 HP (+300/extra player), spiral/fan/ring/homing skull patterns, shield phase at 50%, arena hazards at 20%. Drops the Boss Core. Fought in a warded hall beside each trial chamber behind a key-locked portcullis.
- Implementation notes:
  - The vault is a real room beside its trial chamber (`boss/VaultArena`): a 29×29×12 hall in trial-chamber materials (tuff bricks, polished and chiseled tuff, oxidized copper, copper bulbs, a copper-grate gallery, 8 cover pillars, a copper cross leading to a summoning circle). The first time a player walks into a chamber, the walkable spot nearest an edge of its bounds where a hall fits just outside (loaded, under ground, clear of other vaults) gets a 3×5 corridor out to the hall's gate wall. Vault entries made before this lose their loose gate and get a hall.
  - Gate: a 3×4 portcullis under an ominous-vault lock. A Boss Key on either raises it (block displays slide up into the wall) and lights the bulbs in a wave from the gate; monsters inside are burnt away. When someone steps in, a 4.5 s ritual runs (soul fire spirals inward, sparks along the cross, soul sand T rises, skulls descend), the gate slams shut and the Wither spawns; everyone inside fights. Nobody enters in 30 s: the gate drops, the key is spent. Win: the gate rises 4 s later and the hall restores itself 10 s after the last player leaves. Everyone inside dies: the hall resets, gate shut. A player found shut in with no fight (restart) gets the gate raised.
  - Warded blocks (`WardedBlock`): unbreakable, blast-proof, immovable, no spawns. Striking one shows runes in the enchanting-table alphabet on the struck face, rippling over neighbouring warded faces, with glyph particles, a chime and a push back. The cover pillars are warded against players but the Wither's skulls still wear them away. The old `minceraft:boss_vault` dimension is gone.
  - Skulls are server-moved item displays (wither skeleton skulls) flying flat at chest height, so they're dodged by moving, not jumping. Blue glowing homing skulls can be shot down with arrows. Skulls chip away the tuff-brick cover pillars. Phase 2 (≤50%): the vanilla wither armor turns on (arrows bounce), it drops into melee reach and summons wither skeletons (max 4). Phase 3 (≤20%): the floor withers inward 3 blocks every 10 s (soul soil + wither roses) down to radius 8, and patterns overlap.
  - Elder Guardian: the two wing elders are removed when they load, leaving the penthouse one; its room is enlarged once (`boss/ElderArena`). Its lasers are telegraphed with particle lines; the normal laser breaks up to 3 non-monument blocks in its path.
  - Warden: only one boss Warden per 160 blocks (extras despawn on load). The vanilla instant sonic boom is replaced by a 1.5 s telegraphed one, and darkness pulses every 30 s instead of 6 s.

## 6. Caving ✅
### Ore
Ore placed after carving: 60% of ore not touching air/water/lava is removed; an extra pass adds 20% more ore on cave surfaces (exposed ore ≈1.2×).

### Cave shapes and biomes
Lava tubes, sinkholes/cenotes, honeycomb pockets, column forests, natural bridges, spiral shafts, terraced cascades, collapsed caverns; set pieces (giant geode chamber, waterfall cavern, ribcage cave). Biomes: Root Tangles, Flooded Grottos, Fossil Hollows, Fungal Depths, Magma Tubes, Crystal Caverns. Vanilla geysers (26.2) used as-is.

Implementation notes (✅):
- Fluids (`worldgen/Pools`): no feature places water/lava into a fixed shape. A pool is a flood fill of the actual basin from a seed up to a flat level; if it leaks (escapes the 3x3-chunk window, exceeds its size cap, touches a non-solid block or the other fluid) nothing is placed. `Gen.carve` refuses to open the side or underside of existing fluid. Flooded Grottos use one level per 48×48 area and each basin is filled only by the chunk holding its lowest block, so chunks never disagree. Springs (lone sources in walls) still flow on purpose.
- Organic shapes: carving uses noise-warped ellipsoids (`Gen.warp`, 3D simplex per seed); cavern floors roll. After a shape is carved it tunnels (`Gen.worm`) to the nearest cave it didn't open into, 12-30 blocks away.
- Links (`CaveLink`, 2 tries per chunk): from cave air near a random point, find a different cave 16-36 blocks away and dig a winding tunnel. Restricted by `Links`: both ends in the same 112-block region, 75% of regions allow links, and caves with > 6000 reachable air blocks nearby get no more links.
- Great caverns (`GreatCavern`): 160-block cells, 50% hold a room (rx/rz 24-40, ry 12-18, centre y -32..12). Each chunk carves its own slice from the deterministic room, so rooms span chunks; rolling floor with gravel/tuff/andesite patches, rock pillars where a noise peaks. Collapsed caverns and column forests are now 1 in 16 chunks.
- No floating debris: after each shape carves, and once per chunk before zone decoration, `worldgen/Settle` clears clumps of up to 48 blocks of rock or cave decoration that touch only air (not ones touching fluid, holding structure blocks, or with a buried core). Carving from a neighbouring chunk can otherwise strand already-placed decoration. Collapsed-cavern boulders and scree rest on the real floor.
- Shapes are features in the `local_modifications` step (before ores and structures), so ore and structures fill in around them. Rarity per chunk: lava tube 1/20, honeycomb 1/24, column forest 1/28, collapsed cavern 1/28, natural bridge 1/32, cascades 1/32, spiral shaft 1/36, sinkhole 1/80 (from the surface, never into water), waterfall cavern 1/90, ribcage cave 1/110, geode chamber 1/120. Not in the deep dark. Edit `data/minceraft/worldgen/placed_feature/*.json` in a datapack to tune.
- One pass per chunk after ores (`underground_decoration`): 60% of ore touching no air/water/lava is turned back into stone/deepslate; then each ore type gets as many extra blocks again on exposed cave rock, in clusters of 2–4, at the depths it already appeared at in that chunk.
- **Cave biomes are themed zones, not registered biomes.** Fabric can't add Overworld biomes without a third-party library, so the same pass redecorates cave surfaces inside large noise regions, each in its own depth band: Root Tangles (Y 0–60), Flooded Grottos (−30–30), Fossil Hollows (−40–20), Fungal Depths (−20–50), Magma Tubes (−60 to −10), Crystal Caverns (−50–10). F3 still shows the vanilla biome; lush caves, dripstone caves and the deep dark are left alone. Only newly generated chunks change.

### Disturbance ✅
- Underground = no sky access and below Y 50. Only **mining natural ore** adds disturbance: ore value (coal/copper 1; iron/redstone/lapis 2; gold 3; emerald 5; diamond 8) × depth (1.0 at Y≥0 → 2.0 at Y −64) × exposure (exposed 1.0, buried 1.5) × light at the ore (1.0 dark → 0.6 at light 15). TNT ×1.25. Shared by players within 48 blocks. Player-placed ore ignored. Everything is then scaled by `disturbanceRate` (0.5).
- **No decay.** Resets only on reaching the surface (10 s with sky visible).
- Thresholds: 30 / 70 / 120 → waves (each once per trip); 180 → collapse.
- **Waves**: 10 + 4×stage mobs, +6 per extra player. Mobs dig out of the ground over ~15 s, 12–40 blocks away, spread ≥6 apart, with a 2 s crack warning; each one climbs up out of the floor over 2 s (frozen, passing through the floor, can't be hurt) before it moves. At most 4 skeletons/strays and 3 witches per wave. A non-enhanced wave mob has a 5% chance to drop a Deep Shard. They always know where the nearest underground player is. Survivors burrow back after 5 min. Clearing a wave gives 1/2/3 Deep Shards to participants.
- **Collapse**: roof blocks within 24 blocks (picked over open floor near the player's height, with ≥3 blocks of headroom) crack for 1.5 s then fall (2–4 damage); 80% shatter, 20% land. 1 crack every 0.5 s, +1 per 20 s up to 4; each neighbour has a 35% chance to crack with it. Ambient rumbles, distant blasts and rockfall sounds. A siege wave streams in one mob every 5 s (cap 8) until the player leaves or resets; it never pays out. Battle music (the dragon fight track) plays client-side during a wave or collapse. Never ore, player-placed blocks, or blocks within 3 of a player-placed full block, or into a 1-wide tunnel a player is in. Rate rises the longer you stay.
- HUD gauge (stone trough sprite, moss→ember fill, iron rivet marks) above the hotbar; escalating rumble/dust/camera-shake cues (shake toggleable, subtitles).

### Mobs ✅
- Depth scaling Y 0 → −64: up to +25% health, +15% damage, +10% speed.
- Enhanced chance: 0% at Y≥0 → 10% at Y −64, +up to 10% from disturbance, −2% per placed light source within 12 blocks (torches, lanterns, campfires, candles, lamps, glowstone and the like; lava, glow lichen and magma don't count), cap **20%**. Wave mobs roll 15% + 10% from depth + 10% from disturbance. Spawn eggs, dispensers and /summon roll like natural spawns. Never spawner mobs, buddies, split copies, silverfish/endermites.
- Enhanced look: 1.25× scale, a purple shimmer when they turn, a steady purple aura, and per-ability tells. 1 ability above Y −16, 1–2 to −40, 1–3 below.
- Abilities: Dash, Leaper, Ride, Poison, Buddies, Recruiter, Prepared, Effective, Climber, Explody, Shell, Regenerative, Lightsnuffer (torches out 12 s then relight), Splitter. (Numbers and exclusions as in the chat spec.)
- Ride: mounts nearby monsters; against a player it clings to them for up to 4 s (sneak 1 s or hit it to shake it off).
- Lightsnuffer: torches become burnt-out (unlit redstone) torches, campfires/candles go out, jack o'lanterns go dark; all relight after 12 s. Breaking a snuffed torch just relights it.
- Rewards only if players did ≥50% of the damage; one weighted roll per ability (XP bottles, bread, steak, copper, iron, gold, golden apple, 1–3 diamonds, low-level book from Enchanting age) + 10% Deep Shard.

### Delver's Shrine and boons ✅
- Recipe: 4 Deep Shards, 4 polished deepslate, 1 lantern. Overworld only. Its chunk stays loaded while it's working.
- A player is bound to the first shrine that gives them a boon; unbound players are served by the nearest fuelled shrine around them.
- Beacon-like: needs clear sky and Y ≥ 63. 16 shard sockets plus a catalyst slot in its own screen (`ShrineMenu`/`ShrineScreen`, with a countdown bar); glowstone → 3 min interval, redstone → 8 min, default 5.
- Affects players ≥20 below it, no sky, within 400 blocks. Ticks only while someone eligible is in range; 1 shard per tick, every eligible player gets a pick.
- **Boon pillar**: rises 8–20 blocks away on reachable floor (prefers dark), directional chime, glows. Drawn by item displays using its own models (`models/display/boon_pillar*.json`, made by `tools/pillar.py`): a stepped plinth, fluted shaft with emissive rune overlay, capital and crystal crown; once it has risen, three brass arms unfold toward the orbs. Three orbs; the one you look at swells and its label unfolds to show what it does; right-click to take. Owner-only; one pending pillar per player (extra picks queue); re-rises with the same options if you walk 48+ away.
- Boons (I/II/III): Steady Hands, Greed, Lantern-bearer, Second Wind, Prospector, Bulwark, Stoneskin, Keen Ears, Tough Hide, Fleet, Sure Grip, Iron Stomach, Seasoned, Deep Lungs, Bracing (numbers as in the chat spec). Prospector outlines and Keen Ears glows are only visible to their owner; outlines sit just inside the ore (so the crack overlay shows) and go the moment the ore is broken.
- Boons cap 16; duplicates upgrade I→III. Leaving the area suspends them; returning restores them. Cleared on death, after 10 s under open sky, or when the shrine runs dry. Unbound boons (ops command) are active anywhere underground.

## 7. Survival changes ✅
- **Durability**: no wear from use. Each death removes 1 point from every damageable item. Points: wood 1, stone 2, copper 2, gold 2, iron 3, diamond 4, netherite 5. At 0 the item is broken (no effect) until repaired with its tier's **repair kit** at an anvil. No loss within 20 min of the previous death.
- **Food**: no hunger bar, no natural regen. Regen foods eat in 0.5–2 s and give Regen II; heart foods eat in 1.5–5 s (1.5 s at nutrition 5, +0.7 s per point) and heal 0.8 half-hearts per nutrition instantly. Meals from a Cooking Pot: 3–6 different ingredients (raw meat, fish and potatoes count as their cooked selves) + 1 seasoning per ingredient + a platter; its own screen (`CookingMenu` with slots that only take the right items, `CookingScreen`) checks the mix live with the same `CookingMenu.problem` the server cooks by, names what's missing, lights the fire and shows the meal it would make; Cook is a menu-button click; placed as a block showing each food; each bite eats one chosen ingredient and gives that ingredient's long, low-impact effect (30 min–3 h).
- **Combat**: wind charge cooldown 5 s; mace smash bonus capped at +12; potions stack to 6 with shared cooldowns.
- **Elytra**: no firework boost; campfires (20 blocks) and soul campfires (30) lift gliders in a 3-wide plume; erupting geysers lift ~40.
- **Cloud Boots**: air-walk near Cloud Blocks is done on the client (`CloudWalk`): within 8 blocks of one, a falling player is held at their block height unless sneaking; the server only places the puffs. Air jet (speed 0.7) on a fresh jump press after ≥4 ticks airborne, not while air-walking, sent to the client as a motion packet; 6 s cooldown.

## 8. Enchantments ✅ and villagers ✅
- Stat enchantments removed (data overrides with no effect and nothing to apply to; stripped from carried items every 5 s, empty books become plain books). Kept: Silk Touch, Loyalty, Riptide, Channeling, Frost Walker, Soul Speed, curses. Mobs and trades never roll enchantments.
- New (all level I, from the table, loot and librarians):

| Item | Enchantment | Effect |
|---|---|---|
| Sword | Parry | Right-click: 0.3 s stance (3 s cooldown); a melee hit in it does nothing and staggers the attacker |
| Sword | Lunge | Sneak + swing: dash ~4 blocks (8 s cooldown) |
| Sword | Cleave | A hit chains to the nearest other enemy within 3 blocks for 60% |
| Axe | Timber | Fells a whole natural tree (not while sneaking; ignores placed logs) |
| Pickaxe | Echo-sense | Every 2 s, the 3 nearest exposed ores within 16 ring a bell from where they are (higher = rarer) |
| Pickaxe | Steady | −20% disturbance from ore you mine |
| Pickaxe | Unearth | 1% of overworld stone drops a small find (nuggets, coal, copper, flint, bone, amethyst, lapis, rarely emerald) |
| Bow/Crossbow | Ricochet | Arrows bounce once off blocks (exclusive with Tether) |
| Bow/Crossbow | Tether | An arrow hitting a block reels you to it (velocity re-sent every tick for up to 2 s, so ground friction can't stall it; sneak to let go) |
| Bow | Pinning | A hit roots the target for 1 s |
| Fishing rod | Grapple | Reeling in a hook resting on a block reels you to it (same reel as Tether) |
| Helmet | Lanternheart | You give off light 7 |
| Chestplate | Bracing | +30% knockback resistance, −30% cave-in damage |
| Leggings | Stride | Step up full blocks |
| Boots | Wallkick | Jump off a wall in mid-air (3 kicks before landing) |
| Boots | Sure-foot | No sliding on ice or slime; no dripstone damage |
- Trades keep a third to a half of the main material plus emeralds (e.g. diamond pickaxe = 1 diamond + 10 emeralds). No random enchantments.
- Curing a villager: one-time Grateful Bundle, no discounts.
- Cramped villagers (checked every 5 min) refuse trades, outline their reachable area in red particles and show a bed + workstation thought bubble.
- Golems: 150 HP, wide attack (no friendly fire), slow regen; armorers walk over and repair them when adjacent (daytime).
- Villagers take 30% less damage from monsters.
- Trades whose result belongs to a later age (diamond/netherite gear, redstone components, enchanted gear) show sold out with an "Unlocks in the … Age" line and can't be used until that age. Enchanted books stay buyable.
