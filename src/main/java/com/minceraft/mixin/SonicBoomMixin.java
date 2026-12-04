package com.minceraft.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.warden.SonicBoom;
import net.minecraft.world.entity.monster.warden.Warden;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The reworked Warden fires its own telegraphed sonic boom; the instant vanilla one is off. */
@Mixin(SonicBoom.class)
public abstract class SonicBoomMixin {
    @Inject(method = "checkExtraStartConditions(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/monster/warden/Warden;)Z", at = @At("HEAD"), cancellable = true)
    private void minceraft$noVanillaBoom(ServerLevel level, Warden body, CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(false);
    }
}
