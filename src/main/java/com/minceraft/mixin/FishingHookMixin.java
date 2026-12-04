package com.minceraft.mixin;

import com.minceraft.enchant.Enchants;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Grapple. */
@Mixin(FishingHook.class)
public abstract class FishingHookMixin {
    @Inject(method = "retrieve", at = @At("HEAD"))
    private void minceraft$retrieve(ItemStack rod, CallbackInfoReturnable<Integer> cir) {
        Enchants.grapple((FishingHook) (Object) this, rod);
    }
}
