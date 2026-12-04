package com.minceraft.mixin;

import com.minceraft.enchant.Enchants;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ricochet and Tether. */
@Mixin(AbstractArrow.class)
public abstract class AbstractArrowMixin {
    @Inject(method = "onHitBlock", at = @At("HEAD"), cancellable = true)
    private void minceraft$hitBlock(BlockHitResult hit, CallbackInfo ci) {
        if (Enchants.arrowHitBlock((AbstractArrow) (Object) this, hit)) ci.cancel();
    }
}
