package com.minceraft.survival;

import com.minceraft.Minceraft;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.UseCooldown;

import java.util.List;
import java.util.Optional;

/** Wind charges get a 5 s cooldown; potions stack to 6 and share a cooldown per kind. */
public final class CombatTweaks {
    public static final float MACE_BONUS_CAP = 12f;

    private CombatTweaks() {}

    public static void init() {
        DefaultItemComponentEvents.MODIFY.register(ctx -> {
            ctx.modify(Items.WIND_CHARGE, b -> b.set(DataComponents.USE_COOLDOWN, new UseCooldown(5f)));
            ctx.modify(Items.POTION, b -> {
                b.set(DataComponents.MAX_STACK_SIZE, 6);
                b.set(DataComponents.USE_COOLDOWN, new UseCooldown(2f, Optional.of(Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "drink_potion"))));
            });
            ctx.modify(List.of(Items.SPLASH_POTION, Items.LINGERING_POTION), (b, item) -> {
                b.set(DataComponents.MAX_STACK_SIZE, 6);
                b.set(DataComponents.USE_COOLDOWN, new UseCooldown(1f, Optional.of(Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "throw_potion"))));
            });
        });
    }
}
