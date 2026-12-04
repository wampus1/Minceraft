package com.minceraft.mixin;

import com.minceraft.age.AgeRules;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Netherite upgrades are blocked until the Netherite Age. */
@Mixin(SmithingMenu.class)
public abstract class SmithingMenuMixin {
    @Inject(method = "createResult", at = @At("TAIL"))
    private void minceraft$blockLockedGear(CallbackInfo ci) {
        var results = ((ItemCombinerMenuAccessor) this).minceraft$resultSlots();
        if (AgeRules.isLockedResult(results.getItem(0))) results.setItem(0, ItemStack.EMPTY);
    }
}
