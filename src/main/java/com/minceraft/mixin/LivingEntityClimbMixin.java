package com.minceraft.mixin;

import com.minceraft.mobs.EnhancedMobs;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Enhanced mobs with Climber scale walls. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityClimbMixin {
    @Inject(method = "onClimbable", at = @At("HEAD"), cancellable = true)
    private void minceraft$climb(CallbackInfoReturnable<Boolean> cir) {
        if (EnhancedMobs.climbs((LivingEntity) (Object) this)) cir.setReturnValue(true);
    }
}
