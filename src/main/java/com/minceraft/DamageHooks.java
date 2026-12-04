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
        return damage;
    }
}
