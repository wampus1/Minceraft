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

### Hearts
- Everyone starts with **10 max hearts**; the cap is 10 and the floor is 3.
- **You keep your inventory when you die**, but lose 1 max heart (nothing happens at the floor).
- **A PvP kill costs the killer a max heart too**, and gives them Resistance II for 90 seconds.
- Killing a 3-heart player who attacked you first is free (self-defense).
- Logging out within 15 seconds of being hit by a player counts as a death.

### The Statue of the Ages
An operator places it at spawn with `/minceraft statue` (or from the Operator Utilities creative tab). Right-click it to:
- **Make a Heart Gift** once every 3 *active days* (a day you play 5+ minutes). The gift gives another player +2 max hearts. You can't use your own, and it fades when your next gift is ready.
- **Give hearts** to a player standing at the statue (they must accept).
- **Collect items** waiting for you (returned duel stakes and similar).

### Duels
- `/duel <player>` – a fight where nobody loses hearts to each other. The loser drops to 1 HP instead of dying.
- `/duel <player> <hearts>` – wager hearts; `... items` – both players also stake items in a chest.
- `/duel accept`, `/duel deny`, `/duel forfeit`.
- Duels end on defeat, forfeit, logout (counts as a loss), 10 minutes, or moving 100+ blocks apart.

### Commands
| Command | Who | |
|---|---|---|
| `/hearts [player]` | everyone | Show max hearts and gift status |
| `/hearts accept\|deny` | everyone | Answer a heart transfer |
| `/minceraft statue` | ops | Place a statue where you stand |
| `/minceraft hearts <player> <n>` | ops | Set someone's max hearts |
| `/minceraft resetgift <player>` | ops | Make someone's heart gift available |
| `/minceraft reload` | ops | Reload the config |

## Building

```bash
./gradlew build          # jar in build/libs
./gradlew runGameTest    # headless server tests
```
Needs JDK 25.
