# Minceraft – notes for Claude

- Fabric mod for Minecraft **26.3** (unobfuscated; Mojang names). Loom plugin `net.fabricmc.fabric-loom` (no remapping, no mappings line). Needs **JDK 25** and Gradle 9.8+ (wrapper pins 9.9.3).
- Design source of truth: `DESIGN.md`.
- Server logic in `src/main`, client-only code in `src/client`. GameTests in `src/gametest` (`./gradlew runGameTest`).
- Prefer server-driven UI (vanilla chest menus via `statue/ButtonMenu`) and vanilla sounds/particles/textures so visuals match Minecraft.
- All tunable numbers live in `config/ModConfig.java` (written to `config/minceraft.json`).
- Player state that must work while players are offline lives in `data/MinceraftState` (world SavedData), not entity attachments.
- 26.x API gotchas: `Identifier` (not ResourceLocation), blocks have no `codec()`, `Items.DYE.pick(DyeColor.X)`, `ServerPlayer.drop(stack, bool, Prediction)`, mock players in tests need `markClientLoaded` via reflection.
