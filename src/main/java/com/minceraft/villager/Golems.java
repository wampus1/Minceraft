package com.minceraft.villager;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.Enemy;

/** Iron golems: 150 health, slow regeneration, and a wide swing that only hits monsters. */
public final class Golems {
    public static final double MAX_HEALTH = 150;
    private static final String TAG_BUFFED = "minceraft.buffed";

    private Golems() {}

    /** Called when a golem is added to a world (spawned or loaded). */
    public static void onLoad(IronGolem golem) {
        AttributeInstance hp = golem.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null && hp.getBaseValue() != MAX_HEALTH) hp.setBaseValue(MAX_HEALTH);
        if (!golem.entityTags().contains(TAG_BUFFED)) {
            golem.addTag(TAG_BUFFED);
            golem.setHealth(golem.getMaxHealth());
        }
    }

    public static void tick(IronGolem golem) {
        if (golem.level().isClientSide() || !golem.isAlive()) return;
        if (golem.tickCount % 100 == 0 && golem.getHealth() < golem.getMaxHealth()) golem.heal(1f);
    }

    public static void sweep(IronGolem golem, ServerLevel level, Entity target) {
        float damage = (float) golem.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.5f;
        var victims = level.getEntitiesOfClass(Mob.class, target.getBoundingBox().inflate(2.0, 0.5, 2.0),
                m -> m != target && m.isAlive() && m instanceof Enemy);
        if (victims.isEmpty()) return;
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), 1, 0, 0, 0, 0);
        for (Mob m : victims) {
            var src = golem.damageSources().mobAttack(golem);
            if (m.hurtServer(level, src, damage)) m.knockback(0.6, golem.getX() - m.getX(), golem.getZ() - m.getZ(), src, damage);
        }
    }
}
