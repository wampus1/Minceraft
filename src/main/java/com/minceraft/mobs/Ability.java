package com.minceraft.mobs;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.entity.monster.spider.CaveSpider;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;

/** Enhanced mob abilities. */
public enum Ability {
    DASH, LEAPER, RIDE, POISON, BUDDIES, RECRUITER, PREPARED, EFFECTIVE, CLIMBER, EXPLODY, SHELL, REGENERATIVE, LIGHTSNUFFER, SPLITTER;

    public boolean allowedFor(Mob mob) {
        return switch (this) {
            case DASH -> !(mob instanceof Slime);
            case POISON -> !(mob instanceof CaveSpider);
            case PREPARED -> mob instanceof Zombie || mob instanceof AbstractSkeleton || mob instanceof AbstractPiglin;
            case CLIMBER -> !(mob instanceof Spider);
            case SPLITTER -> !(mob instanceof Slime);
            default -> true;
        };
    }
}
