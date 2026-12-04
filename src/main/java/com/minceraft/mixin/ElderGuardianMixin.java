package com.minceraft.mixin;

import net.minecraft.world.entity.monster.ElderGuardian;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Elder Guardian mining fatigue is level II instead of III, so the monument can still be dug through slowly. */
@Mixin(ElderGuardian.class)
public abstract class ElderGuardianMixin {
    @ModifyArg(method = "customServerAiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/effect/MobEffectInstance;<init>(Lnet/minecraft/core/Holder;II)V"), index = 2)
    private int minceraft$milderFatigue(int amplifier) { return 1; }
}
