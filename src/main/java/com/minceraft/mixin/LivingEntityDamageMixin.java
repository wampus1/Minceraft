package com.minceraft.mixin;

import com.minceraft.DamageHooks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** One place where the mod scales incoming damage. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityDamageMixin {
    @ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
    private float minceraft$scale(float damage, ServerLevel level, DamageSource source) {
        return DamageHooks.modify((LivingEntity) (Object) this, source, damage);
    }
}
