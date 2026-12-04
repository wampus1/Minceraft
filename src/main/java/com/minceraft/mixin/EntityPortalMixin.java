package com.minceraft.mixin;

import com.minceraft.age.Age;
import com.minceraft.age.AgeManager;
import com.minceraft.age.AgeRules;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Nobody (and nothing) travels through portals before the Dimensional Age. */
@Mixin(Entity.class)
public abstract class EntityPortalMixin {
    @Inject(method = "canUsePortal", at = @At("HEAD"), cancellable = true)
    private void minceraft$lockDimensions(boolean ignorePassenger, CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (self.level().isClientSide() || AgeManager.current().dimensions()) return;
        if (self instanceof ServerPlayer player) AgeRules.hint(player, "age.locked.dimensions", Age.DIMENSIONAL);
        cir.setReturnValue(false);
    }
}
