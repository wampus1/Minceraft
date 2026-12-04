package com.minceraft.mixin;

import com.minceraft.age.AgeRules;
import com.minceraft.survival.Durability;
import com.minceraft.survival.RepairKitItem;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Anvil rules: enchanting waits for the Enchanting Age; gear is repaired only with its tier's repair kit
 * (1 level, 1 kit), not with raw materials.
 */
@Mixin(AnvilMenu.class)
public abstract class AnvilMenuMixin {
    @Inject(method = "createResult", at = @At("TAIL"))
    private void minceraft$rules(CallbackInfo ci) {
        var acc = (ItemCombinerMenuAccessor) this;
        ItemStack left = acc.minceraft$inputSlots().getItem(0);
        ItemStack right = acc.minceraft$inputSlots().getItem(1);
        if (AgeRules.blocksAnvilEnchanting(right)) {
            acc.minceraft$resultSlots().setItem(0, ItemStack.EMPTY);
            return;
        }
        if (right.getItem() instanceof RepairKitItem) {
            ItemStack out = Durability.repaired(left, right);
            acc.minceraft$resultSlots().setItem(0, out);
            var anvil = (AnvilMenuAccessor) this;
            anvil.minceraft$cost().set(out.isEmpty() ? 0 : 1);
            anvil.minceraft$setRepairItemCountCost(out.isEmpty() ? 0 : 1);
            return;
        }
        if (!left.isEmpty() && left.isDamageableItem() && left.isValidRepairItem(right)) {
            acc.minceraft$resultSlots().setItem(0, ItemStack.EMPTY); // material repair is replaced by repair kits
        }
    }
}
