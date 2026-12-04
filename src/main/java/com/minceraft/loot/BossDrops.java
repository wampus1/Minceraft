package com.minceraft.loot;

import com.minceraft.registry.ModItems;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Adds the age-progression items to vanilla loot: Elder Guardians, the Warden and ominous trial vaults. */
public final class BossDrops {
    private static final Identifier ELDER_GUARDIAN = Identifier.withDefaultNamespace("entities/elder_guardian");
    private static final Identifier WARDEN = Identifier.withDefaultNamespace("entities/warden");
    private static final Identifier OMINOUS_VAULT = Identifier.withDefaultNamespace("chests/trial_chambers/reward_ominous");
    public static final float BOSS_KEY_CHANCE = 0.05f;

    private BossDrops() {}

    public static void init() {
        LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> table.unwrapKey().ifPresent(key -> {
            Identifier id = key.identifier();
            if (id.equals(ELDER_GUARDIAN)) drops.add(new ItemStack(ModItems.ELDER_EYE));
            else if (id.equals(WARDEN)) drops.add(new ItemStack(ModItems.WARDEN_CATALYST));
            else if (id.equals(OMINOUS_VAULT) && context.getRandom().nextFloat() < BOSS_KEY_CHANCE) drops.add(new ItemStack(ModItems.BOSS_KEY));
        }));
    }
}
