package com.minceraft.mobs;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/** Food heals half as much. Applied by Effective enhanced mobs. */
public class MalnourishedEffect extends MobEffect {
    public MalnourishedEffect() { super(MobEffectCategory.HARMFUL, 0x7A6A2A); }
}
