package com.minceraft.mixin;

import com.minceraft.age.Age;
import com.minceraft.age.AgeRules;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Diamond and netherite gear can't be crafted until its age (crafting table and the 2x2 grid both use this). */
@Mixin(CraftingMenu.class)
public abstract class CraftingMenuMixin {
    @Inject(method = "slotChangedCraftingGrid", at = @At("TAIL"))
    private static void minceraft$blockLockedGear(AbstractContainerMenu menu, ServerLevel level, Player player, CraftingContainer container,
                                                  ResultContainer resultSlots, RecipeHolder<CraftingRecipe> recipeHint, CallbackInfo ci) {
        ItemStack result = resultSlots.getItem(0);
        if (!AgeRules.isLockedResult(result)) return;
        resultSlots.setItem(0, ItemStack.EMPTY);
        menu.setRemoteSlot(0, ItemStack.EMPTY);
        if (player instanceof ServerPlayer sp) {
            sp.connection.send(new ClientboundContainerSetSlotPacket(menu.containerId, menu.incrementStateId(), 0, ItemStack.EMPTY));
            AgeRules.hint(sp, "age.locked.craft", AgeRules.requiredAgeForTrade(result) == null ? Age.DIAMOND : AgeRules.requiredAgeForTrade(result));
        }
    }
}
