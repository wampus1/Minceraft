package com.minceraft.mixin;

import com.minceraft.age.AgeRules;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Diamond and netherite gear can't be crafted until its age. */
@Mixin(CraftingMenu.class)
public abstract class CraftingMenuMixin {
    @ModifyVariable(method = "slotChangedCraftingGrid", ordinal = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/ResultContainer;setItem(ILnet/minecraft/world/item/ItemStack;)V"))
    private static ItemStack minceraft$blockLockedGear(ItemStack result) {
        return AgeRules.isLockedResult(result) ? ItemStack.EMPTY : result;
    }
}
