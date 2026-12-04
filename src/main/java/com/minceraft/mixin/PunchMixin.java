package com.minceraft.mixin;

import com.minceraft.enchant.Enchants;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A swing of the main hand (Lunge). */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class PunchMixin {
    @Inject(method = "handlePunch", at = @At("TAIL"))
    private void minceraft$punch(ServerboundPunchPacket packet, CallbackInfo ci) {
        Enchants.onSwing(((ServerGamePacketListenerImpl) (Object) this).player);
    }
}
