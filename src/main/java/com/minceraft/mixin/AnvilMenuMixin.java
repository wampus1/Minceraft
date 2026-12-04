package com.minceraft.mixin;

import com.minceraft.age.AgeRules;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Enchanted books (and enchanted items) can't be combined onto gear until the Enchanting Age. */
@Mixin(AnvilMenu.class)
public abstract class AnvilMenuMixin {
    @Inject(method = "createResult", at = @At("TAIL"))
    private void minceraft$blockEnchanting(CallbackInfo ci) {
        var acc = (ItemCombinerMenuAccessor) this;
        if (AgeRules.blocksAnvilEnchanting(acc.minceraft$inputSlots().getItem(1))) {
            acc.minceraft$resultSlots().setItem(0, ItemStack.EMPTY);
        }
    }
}
