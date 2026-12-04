package com.minceraft.mixin;

import com.minceraft.villager.Golems;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(IronGolem.class)
public abstract class IronGolemMixin {
    @Inject(method = "doHurtTarget", at = @At("RETURN"))
    private void minceraft$sweep(ServerLevel level, Entity target, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) Golems.sweep((IronGolem) (Object) this, level, target);
    }

    @Inject(method = "aiStep", at = @At("TAIL"))
    private void minceraft$regen(CallbackInfo ci) {
        Golems.tick((IronGolem) (Object) this);
    }
}
