package com.minceraft.mixin;

import com.minceraft.age.AgeRules;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A trade whose result belongs to a later age counts as sold out, so it can't be used. */
@Mixin(MerchantOffer.class)
public abstract class MerchantOfferMixin {
    @Shadow public abstract ItemStack getResult();

    @Inject(method = "isOutOfStock", at = @At("HEAD"), cancellable = true)
    private void minceraft$ageLock(CallbackInfoReturnable<Boolean> cir) {
        if (AgeRules.isTradeLocked(getResult())) cir.setReturnValue(true);
    }
}
