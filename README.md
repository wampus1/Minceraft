# Minceraft

A Fabric mod for a multiplayer survival server: roguelike caving, shared max hearts, duels, and server-wide progression ages.

## Download

Get the newest jar from **[Releases → Latest](https://github.com/wampus1/Minceraft/releases/latest)**.
Every push to `main` builds, tests and publishes a new release automatically.

## Install

Requires **Minecraft Java 26.3**, **[Fabric Loader](https://fabricmc.net/use/) 0.20+** and **[Fabric API](https://modrinth.com/mod/fabric-api)**.
Put `minceraft-x.y.z.jar` (and Fabric API) in the `mods` folder of **the server and every player's client**.

On first start the server writes `config/minceraft.json`; every number in it can be changed and reloaded with `/minceraft reload`.

## What's in it so far

Minceraft shows rather than tells: features don't post chat messages. You learn what happened from sounds, particles and the world. A chain rattle and smoke mean something is locked behind a later age; a dull clunk means "no"; a chime means it worked. Your boons sit as icons in the top-left corner and dim when they're inactive. Duel invitations are the one exception, because another player has to answer them.

### Hearts
- Everyone starts with **10 max hearts**; the cap is 10 and the floor is 3.
- **You keep your inventory when you die**, but lose 1 max heart (nothing happens at the floor).
- **A PvP kill costs the killer a max heart too**, and gives them Resistance II for 90 seconds.
- Killing a 3-heart player who attacked you first is free (self-defense).
- Logging out within 15 seconds of being hit by a player counts as a death.

### The Statue of the Ages
An operator raises it at spawn with `/minceraft statue` (or from the Operator Utilities creative tab): a 22-block limestone figure in the style of the ancient Cypriot votary statues (a bearded man in a tall conical cap and a long robe) on a stepped stone base, cupping a floating heart in both hands. Survival players can't break it. Right-click it (the heart, or the stone empty-handed) to open its screen and:
- **Make a Heart Gift** once every 3 *active days* (a day you play 5+ minutes). The gift gives another player +2 max hearts. You can't use your own, and it fades when your next gift is ready.
- **Give hearts** to a player at the statue (+1 or +2 next to their name). The heart floats over your head; they take it by right-clicking you (or `/hearts accept`). If it's ignored it fades after a minute. While your heart gift is ready, the statue's heart throbs for you.
- **See the current age and contribute** to the next one.
- **Collect items** waiting for you. (They're also handed over automatically when you log in.)

### Ages
The whole server moves through **Iron → Diamond → Redstone → Dimensional → Enchanting → Netherite**.
- **Iron Age:** no crafting diamond or netherite gear, no enchanting, no redstone components, no Nether or End.
- **Diamond Age:** diamond gear can be crafted.
- **Redstone Age:** redstone components can be placed.
- **Dimensional Age:** portals work.
- **Enchanting Age:** the enchanting table works and books can be applied at an anvil.
- **Netherite Age:** netherite upgrades work.

Gear you *find* or *trade for* always works; only crafting is locked. Before the Redstone Age, levers, buttons and pressure plates can still open doors.

To advance, players bring resources to the statue: its Ages page shows each requirement with a progress bar (your part in gold) and a Give button that hands over what you carry. Nobody can give more than 15% of any one requirement
(more when fewer than 7 people are playing), and you need at least a 4% overall share to get a cut of the
payout when the next age starts. Boss items (Elder Eyes, the Warden Catalyst, the Boss Core) have no limit.

| Leaving | Needs | Payout (split among contributors) |
|---|---|---|
| Iron | 128 raw iron, 128 coal, 128 logs, 32 diamonds, 2 Elder Eyes | 256 diamonds, 64 iron ingots, 128 logs |
| Diamond | 228 redstone, 48 diamonds, 64 redstone-crafted items (max 16 per type), 4 Ominous Trial Keys, 1 Boss Core | 128 redstone blocks, 128 quartz, 32 diamonds, 64 iron ingots, + 1 Boss Key each |
| Redstone | 4 Echo Shards, 1 Warden Catalyst | – |
| Dimensional, Enchanting | not decided yet (operators use `/minceraft age set`) | – |

Elder Guardians drop an **Elder Eye**, the Warden drops a **Warden Catalyst**, and ominous trial vaults have a 5% chance of a **Boss Key**.
Costs and payouts can be edited in `config/minceraft.json`.

### Caving: disturbance
- Underground (below Y 50 with no sky), **mining ore makes noise**. Rarer, deeper, buried and darker ore is louder; blasting it with TNT is louder still. Nearby underground players share it. Player-placed ore makes none.
- Disturbance **never fades** while you're down there. Stand under open sky for 10 seconds to reset it.
- A stone gauge sits where the hunger bar was, with marks at **30 / 70 / 120** (waves) and full at **180** (cave-ins).
- **Waves:** monsters dig up out of the floor 12–40 blocks away over about 15 seconds. Cracking ground and a dig sound warn you first. They always know where the nearest underground player is. Each monster slowly climbs up out of the ground (it can't be hit until it's out). A wave is 10 + 4 per stage, +6 per extra player, with at most 4 skeletons and 3 witches. Ordinary wave monsters have a 5% chance to drop a Deep Shard. Clear it to earn 1/2/3 **Deep Shards**; survivors burrow away after 5 minutes.
- **Cave-ins** at 180: roof blocks over open floor crack, then fall and mostly shatter (2–4 damage), often several together. They start at about two a second and get faster the longer you stay. The cave rumbles, groans and booms around you, and a steady stream of monsters (up to 8 at once) keeps digging up after you until you leave. Your builds are safe: player-placed blocks and anything within 3 blocks of them never fall, and neither does the roof of a 1-wide tunnel you're standing in.
- The camera shakes and battle music plays during waves and cave-ins. Turn them off with `cameraShake` and `battleMusic` in `config/minceraft-client.json`.

### Caving: new caves (new chunks only)
- **Ore:** most ore buried in solid rock is gone (60%), and there's about 1.2× as much on cave walls, floors and ceilings. Explore caves instead of strip-mining.
- **Great caverns:** about one in every 160×160 area holds a huge room, up to ~80 blocks across and 35 tall, with a rolling floor and natural rock pillars.
- **Connected caves:** winding tunnels join nearby caves far more often, so you can follow a system a long way. Links stay within ~112-block regions (a quarter of regions get none), so no single cave sprawls forever.
- Cave walls are noise-warped rather than smooth shapes, and new shapes tunnel out to caves near them. Water and lava only ever fill a real basin to a flat level, wall to wall; carving never cuts into the side of a pool.
- **New shapes:** basalt-lined lava tubes with lava channels, honeycomb pockets, flat caverns full of stone columns, chasms crossed by natural stone bridges, spiral shafts with a ledge winding down to a pool, terraced pools fed by a spring, collapsed caverns full of rubble, and open sinkholes from the surface down to a pool. Rarer set pieces: giant geode chambers, mossy waterfall caverns, and a cave holding a giant skeleton.
- **Cave zones:** large regions where caves take on a theme at certain depths: **Root Tangles** (rooted dirt, moss, hanging roots), **Flooded Grottos** (flooded low caves, clay, seagrass, dripleaf), **Fossil Hollows** (calcite and bone), **Fungal Depths** (mycelium, mushrooms, small giant mushrooms, shroomlights), **Magma Tubes** (basalt, blackstone, magma, lava dips), **Crystal Caverns** (calcite, amethyst, crystal buds).

### Caving: deeper monsters
- Below Y 0, monsters get up to +25% health, +15% damage and +10% speed (full at Y −64).
- Some become **enhanced**: a quarter bigger, with a purple aura (spawn-egg and /summon mobs roll too). The chance is up to 10% from depth plus up to 10% from disturbance, −2% per placed light (torches, lanterns, campfires and the like; lava and glow lichen don't count) within 12 blocks, capped at 20%. Monsters from a wave are enhanced far more often (15% plus up to 20%). Spawner mobs never are.
- Enhanced mobs get 1–3 of: **Dash, Leaper, Ride, Poison, Buddies, Recruiter, Prepared, Effective, Climber, Explody, Shell, Regenerative, Lightsnuffer, Splitter**. Each has its own warning sign (wind-up whoosh, cloud puffs, dripping slime, recruit beam, scraping, hissing, arrows pinging off, green sparkles, an inhale and smoke, pink wobble).
- If players dealt at least half the damage, an enhanced mob drops one reward roll per ability (XP bottles, bread, steak, copper, iron, gold, golden apple, diamonds, or a low-level book once the Enchanting Age arrives), and has a 10% chance of a Deep Shard.

### Caving: the Delver's Shrine
- Craft a **Delver's Shrine** (4 Deep Shards around a lantern, with 4 polished deepslate) and place it under open sky at Y 63 or higher.
- Right-click it to open its screen: 16 shard sockets, a catalyst slot and a bar counting down to the next boon. Fill the sockets with Deep Shards. While a player is in its area (within 400 blocks, 20+ blocks below it, with no sky), it burns one shard every 5 minutes (3 with glowstone dust as its catalyst, 8 with redstone) and gives each of them a **boon**.
- A **boon pillar** (a carved deepslate column with glowing runes, a crystal crown and three brass arms, each cradling an orb) rises out of the floor 8-20 blocks from you, in a dark spot you can walk to, and chimes so you can find it. It chimes every 8 seconds once it's up, and glows through walls for you within 32 blocks. If there's no room near you it waits until there is. Look at an orb to read it and right-click to take it. Only you can take your pillar; extra picks wait their turn; if you walk 48 blocks away it rises again near you with the same choices.
- Boons: **Steady Hands** (less disturbance), **Greed** (more wave shards, more disturbance), **Lantern-bearer** (you glow), **Second Wind** (survive one lethal hit), **Prospector** (exposed ore is outlined), **Bulwark** (armor, knockback resistance), **Stoneskin** (absorption that refills), **Keen Ears** (waves come later, enhanced mobs glow), **Tough Hide** (less damage from enhanced mobs), **Fleet** (faster underground), **Sure Grip** (faster mining), **Iron Stomach** (food heals more), **Seasoned** (more XP from cave monsters), **Deep Lungs** (more air), **Bracing** (less cave-in damage, slower cracks). Taking one again upgrades it, up to III. At most 16 levels in total.
- You're bound to the first shrine that gives you a boon. Boons only work in its area; leave and they go quiet until you come back. They're lost when you die, when you spend 10 seconds back under open sky (the trip is over), or when your shrine is broken or runs dry (empty when its next boon is due). Picks from `/minceraft boonpillar` without a shrine work anywhere underground.

### Bosses
- **Elder Guardian:** one per ocean monument, in the top chamber, which grows into a big flooded prismarine hall the first time you come near so there's room to dodge. 400 health (+50% per extra player nearby) with a boss bar. It charges a laser that breaks through your walls (not the monument's), dashes at you, calls 4 guardians at two thirds health, and below half fires a rainbow laser that bounces off walls (its path shows for a second first). Mining Fatigue is II instead of III. Drops an Elder Eye.
- **Warden:** 500 health (+40% per extra player), hits for 16, boss bar while it's hunting. Its sonic boom charges for 1.5 s with a visible line that follows you until it turns white half a second before firing (step out of it then), it slams the ground (jump the shockwave rings, which run up steps and down into dips), erupts sculk under you, and pulses darkness every 30 s. Dripstone, anvils, lava, fire, falling and suffocation don't hurt it; if it can't reach you it burrows and comes up next to you. Drops the Warden Catalyst.
- **Boss vault:** every trial chamber has a vault hall dug in beside it: a short corridor from the chamber ends at a copper portcullis with an ominous-vault lock above it. Use a **Boss Key** on the lock or the bars: the gate grinds up and the hall's copper bulbs light one by one. Step inside and a ritual starts: soul fire spirals into the summoning circle, soul sand rises out of the floor, three skulls sink onto it, the gate slams shut behind you and the Wither bursts out. It's a bullet-hell Wither (600 health, +300 per extra player): spirals, fans and rings of skulls fly at chest height (dodge sideways), and blue homing skulls can be shot down with arrows. At half health its armor comes on, it drops into sword range and calls wither skeletons; at 20% the floor withers away from the edges. Win to get the **Boss Core** and some loot, and the gate rises again. If everyone inside dies, the key is spent and the hall resets. The hall's blocks are warded: hitting one makes glowing runes flare across it and pushes you back, and nothing breaks, blasts or pushes them.

### Survival
- **Gear doesn't wear out from use.** Each death costs every damageable item one durability point instead. Wood has 1 point; stone, copper and gold 2; iron 3; diamond 4; netherite 5. Dying again within 20 minutes costs nothing.
- At 0 points an item is **broken**, not destroyed: no stats and can't be used until you fix it with its tier's **Repair Kit** at an anvil (1 level). Kits are 2 of the material + 1 string (netherite: 1 ingot + 1 string). Raw materials no longer repair gear in an anvil.
- **No hunger bar.** Food heals directly. Hearty food (steak, bread, cooked fish...) takes 1.5–5 s to eat and heals instantly (a steak heals just over 3 hearts); light food (berries, apples, carrots...) takes 0.5–2 s and gives Regeneration II.
- **Meals:** craft a **Cooking Pot** (iron, bowl, campfire). Put in 3–6 different foods (raw meat, fish and potatoes cook in the pot), one seasoning per food (sugar, cocoa beans, mushrooms, kelp or nether wart) and a **Platter** (3 smooth stone slabs). Place the meal and right-click a food to bite it: each food gives its own long effect (30 min to 3 h), shown in the meal's tooltip. The pot has its own screen: foods go on a wooden board, seasonings in a herb tray and the platter over the fire. A line under them says what's still missing; once the mix is right the fire lights, and the meal it will make appears to the right (hover it for its effects) until you press Cook.
- Wind charges have a 5 s cooldown. The mace's fall bonus is capped at +12. Potions stack to 6 and share a cooldown.
- **Elytra:** fireworks don't boost. Glide over a lit campfire (20 blocks), soul campfire (30) or erupting geyser (40) to rise; the plume is 3 blocks wide.
- **Cloud Boots** (leather boots, cloud blocks, feathers, phantom membrane): press jump again once you're in the air for a small air jet that throws you upward and stops your fall (6 s cooldown). Within 8 blocks of a **Cloud Block** you can walk on air, leaving puffs of cloud. Hold sneak to drop.

### Enchantments
Stat enchantments (Protection, Sharpness, Efficiency, Unbreaking, Mending, Fortune and the rest) are gone; they vanish from items you carry. Silk Touch, Loyalty, Riptide, Channeling, Frost Walker, Soul Speed and the curses stay. The new ones come from the enchanting table (from the Enchanting Age), loot and librarians:
- **Sword:** Parry (right-click to parry the next melee hit and stagger the attacker), Lunge (sneak and swing to dash forward), Cleave (hits chain to a second enemy).
- **Axe:** Timber (fell whole trees; sneak to cut one log).
- All the new enchantments show up at an enchanting table even without bookshelves (more bookshelves don't matter much: each has one level).
- **Pickaxe:** Echo-sense (nearby exposed ore chimes from where it is), Steady (less disturbance), Unearth (stone sometimes drops a small find).
- **Bow/crossbow:** Ricochet (arrows bounce once), Tether (reel yourself to where your arrow lands, even from the ground; sneak to let go), Pinning (bow hits root the target for a second).
- **Fishing rod:** Grapple (reel in a hook on a block to be reeled to it).
- **Armor:** Lanternheart (helmet, you glow), Bracing (chestplate, knockback and cave-in resistance), Stride (leggings, step up blocks), Wallkick (boots, jump off walls), Sure-foot (boots, no slipping on ice, no dripstone damage).

### Villagers
- Tool and armor trades cost part of the material plus fewer emeralds (diamond pickaxe = 1 diamond + 10 emeralds) and never come enchanted.
- Trades for things your server hasn't unlocked yet (e.g. diamond gear in the Iron Age, redstone before the Redstone Age) appear grayed out with "Unlocks in the … Age" and can't be used until then.
- Curing a zombie villager gives a one-time **Grateful Bundle** instead of discounts.
- Villagers kept in tiny spaces (checked every 5 minutes: room to walk, reachable bed and workstation, some sky) refuse to trade. They shake their head, outline their space in red, and show a thought bubble with a bed and their workstation.
- Iron golems have 150 health, regenerate slowly, and their swing hits nearby monsters too. Armorers walk over and repair hurt golems during the day.
- Villagers take 30% less damage from monsters.

### Duels
- `/duel <player>` – a fight where nobody loses hearts to each other. The loser drops to 1 HP instead of dying.
- `/duel <player> <hearts>` – wager hearts; `... items` – both players also stake items in a chest.
- `/duel accept`, `/duel deny`, `/duel forfeit`.
- Duels end on defeat, forfeit, logout (counts as a loss), 10 minutes, or moving 100+ blocks apart.

### Commands
| Command | Who | |
|---|---|---|
| `/hearts [player]` | everyone | Show max hearts and gift status |
| `/hearts accept\|deny` | everyone | Take or refuse the heart someone is offering you |
| `/minceraft statue` | ops | Build the statue just in front of you, facing you |
| `/minceraft hearts <player> <n>` | ops | Set someone's max hearts |
| `/minceraft resetgift <player>` | ops | Make someone's heart gift available |
| `/minceraft age` | ops | Show the current age |
| `/minceraft age set <age>` | ops | Jump to an age (clears progress, no payout) |
| `/minceraft age advance` | ops | Finish the current age now, with payouts |
| `/minceraft disturbance <player> [value]` | ops | Show or set disturbance |
| `/minceraft boons <player> [clear\|give <boon>]` | ops | Show, clear or give boons |
| `/minceraft boonpillar [player]` | ops | Raise a boon pillar next to you (or a player) with fresh choices |
| `/minceraft reload` | ops | Reload the config |

## Building

Custom textures are drawn by the scripts in `tools/` (`python3 tools/items_a.py` etc. rewrite the PNGs in `assets/minceraft/textures`).


```bash
./gradlew build          # jar in build/libs
./gradlew runGameTest    # headless server tests
```
Needs JDK 25.
