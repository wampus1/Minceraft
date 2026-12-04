package com.minceraft.mixin;

import com.minceraft.boss.VaultFights;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The vault Wither shows its own bar (only to the fighters), not the vanilla one. */
@Mixin(WitherBoss.class)
public abstract class WitherBossMixin {
    @Redirect(method = "startSeenByPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerBossEvent;addPlayer(Lnet/minecraft/server/level/ServerPlayer;)V"))
    private void minceraft$vaultBar(ServerBossEvent bar, ServerPlayer player) {
        if (!((WitherBoss) (Object) this).entityTags().contains(VaultFights.BOSS_TAG)) bar.addPlayer(player);
    }
}
