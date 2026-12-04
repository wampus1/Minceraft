package com.minceraft;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;

/** Damage scaling shared by the mod's systems. Runs on the server only. */
public final class DamageHooks {
    private DamageHooks() {}

    public static float modify(LivingEntity target, DamageSource source, float damage) {
        if (damage <= 0) return damage;
        // Villagers are tougher against monsters (30% less damage).
        if (target instanceof AbstractVillager && source.getEntity() instanceof Enemy) damage *= 0.7f;
        if (target instanceof net.minecraft.server.level.ServerPlayer p) {
            // Tough Hide: less damage from enhanced mobs.
            if (source.getEntity() instanceof net.minecraft.world.entity.Mob m && m.hasAttached(com.minceraft.mobs.EnhancedData.TYPE)) {
                damage *= com.minceraft.boon.Boons.enhancedDamageMultiplier(p);
            }
            // Bracing: less damage from cave-in blocks.
            if (source.is(net.minecraft.world.damagesource.DamageTypes.FALLING_BLOCK)) damage *= com.minceraft.boon.Boons.collapseDamageMultiplier(p) * com.minceraft.enchant.Enchants.collapseMultiplier(p);
        }
        return damage;
    }
}
