package com.minceraft.mixin;

import com.minceraft.cave.Disturbance;
import com.minceraft.config.ModConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Blasting ore is louder than mining it. */
@Mixin(ServerExplosion.class)
public abstract class ServerExplosionMixin {
    @Shadow @Final private ServerLevel level;

    @Inject(method = "interactWithBlocks", at = @At("HEAD"))
    private void minceraft$disturb(List<BlockPos> blocks, CallbackInfo ci) {
        for (BlockPos pos : blocks) {
            var state = level.getBlockState(pos);
            if (com.minceraft.cave.Ores.baseValue(state) > 0) {
                Disturbance.onOreBroken(level, pos, state, ModConfig.get().caving.tntMultiplier);
            }
        }
    }
}
