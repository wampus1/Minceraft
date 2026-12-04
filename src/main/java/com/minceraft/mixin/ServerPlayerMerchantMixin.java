package com.minceraft.mixin;

import com.minceraft.villager.TradeDisplay;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Sends players a copy of the trade list where age-locked trades are grayed out and labeled. */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMerchantMixin {
    @ModifyVariable(method = "sendMerchantOffers", at = @At("HEAD"), argsOnly = true)
    private MerchantOffers minceraft$grayLocked(MerchantOffers offers) {
        return TradeDisplay.forClient(offers);
    }
}
