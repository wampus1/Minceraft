package com.minceraft.mixin;

import com.minceraft.survival.FoodRules;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Food eating times (runs on both sides so the eating animation matches). */
@Mixin(Item.class)
public abstract class ItemUseDurationMixin {
    @Inject(method = "getUseDuration", at = @At("HEAD"), cancellable = true)
    private void minceraft$eatTime(ItemStack stack, LivingEntity user, CallbackInfoReturnable<Integer> cir) {
        int t = FoodRules.eatTicks(stack);
        if (t > 0) cir.setReturnValue(t);
    }
}
