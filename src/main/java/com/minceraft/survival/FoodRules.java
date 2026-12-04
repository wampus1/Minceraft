package com.minceraft.survival;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;

/**
 * No hunger: the food bar is pinned and hidden, and food heals directly.
 * Hearty food (nutrition 5+) heals instantly (0.8 half-hearts per nutrition) and takes 1.5-5 s to eat.
 * Light food takes 0.5-2 s and gives Regeneration II.
 */
public final class FoodRules {
    /** The pinned food level: low enough that eating is always allowed, high enough to sprint, too low for natural regen. */
    public static final int PINNED_FOOD = 17;

    private FoodRules() {}

    public static boolean isHearty(FoodProperties food) { return food.nutrition() >= 5; }

    private static boolean harmful(ItemStack stack) {
        return stack.is(Items.ROTTEN_FLESH) || stack.is(Items.SPIDER_EYE) || stack.is(Items.POISONOUS_POTATO) || stack.is(Items.PUFFERFISH);
    }

    /** Eating time in ticks, or -1 to keep vanilla's. */
    public static int eatTicks(ItemStack stack) {
        FoodProperties food = stack.get(DataComponents.FOOD);
        Consumable c = stack.get(DataComponents.CONSUMABLE);
        if (food == null || c == null || c.animation() != ItemUseAnimation.EAT) return -1;
        float seconds = isHearty(food)
                ? heartySeconds(food.nutrition())
                : Math.clamp(0.5f + food.nutrition() * 0.3f, 0.5f, 2.0f);
        return Math.round(seconds * 20);
    }

    private static float heartySeconds(int nutrition) {
        var f = com.minceraft.config.ModConfig.get().food;
        return Math.clamp(f.heartyEatSeconds + (nutrition - 5) * f.heartyEatPerNutrition, f.heartyEatSeconds, Math.max(f.heartyEatSeconds, f.heartyEatMaxSeconds));
    }

    public static void onEat(ServerPlayer player, ItemStack stack, FoodProperties food) {
        if (harmful(stack) || food.nutrition() <= 0) return;
        float mult = (player.hasEffect(com.minceraft.mobs.EnhancedMobs.MALNOURISHED) ? 0.5f : 1f) * com.minceraft.boon.Boons.foodMultiplier(player);
        if (isHearty(food)) {
            player.heal(food.nutrition() * com.minceraft.config.ModConfig.get().food.heartyHealPerNutrition * mult);
            ((ServerLevel) player.level()).sendParticles(ParticleTypes.HEART, player.getX(), player.getY() + 1.6, player.getZ(), 2, 0.3, 0.2, 0.3, 0);
        } else {
            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, (int) ((food.nutrition() * 25 + 5) * mult), 1));
        }
    }
}
