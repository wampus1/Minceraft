package com.minceraft.mixin;

import com.minceraft.survival.Durability;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gear doesn't wear from use, and broken gear (0 points) can't be used. */
@Mixin(ItemStack.class)
public abstract class ItemStackMixin {
    @Inject(method = "processDurabilityChange", at = @At("HEAD"), cancellable = true)
    private void minceraft$noWear(int amount, ServerLevel level, ServerPlayer player, CallbackInfoReturnable<Integer> cir) {
        if (amount > 0) cir.setReturnValue(0);
    }

    @Inject(method = "getDestroySpeed", at = @At("HEAD"), cancellable = true)
    private void minceraft$brokenSpeed(BlockState state, CallbackInfoReturnable<Float> cir) {
        if (Durability.isBroken((ItemStack) (Object) this)) cir.setReturnValue(1.0f);
    }

    @Inject(method = "isCorrectToolForDrops", at = @At("HEAD"), cancellable = true)
    private void minceraft$brokenDrops(BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (Durability.isBroken((ItemStack) (Object) this) && state.requiresCorrectToolForDrops()) cir.setReturnValue(false);
    }

    @Inject(method = "use", at = @At("HEAD"), cancellable = true)
    private void minceraft$brokenUse(Level level, Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (Durability.isBroken((ItemStack) (Object) this)) cir.setReturnValue(InteractionResult.FAIL);
    }

    @Inject(method = "useOn", at = @At("HEAD"), cancellable = true)
    private void minceraft$brokenUseOn(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (Durability.isBroken((ItemStack) (Object) this)) cir.setReturnValue(InteractionResult.FAIL);
    }
}
