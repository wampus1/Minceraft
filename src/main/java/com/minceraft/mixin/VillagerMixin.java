package com.minceraft.mixin;

import com.minceraft.villager.VillagerLife;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.village.ReputationEventType;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Villager.class)
public abstract class VillagerMixin {
    /** Curing gives a one-time gift instead of the permanent discount gossip. */
    @Inject(method = "onReputationEventFrom", at = @At("HEAD"), cancellable = true)
    private void minceraft$cure(ReputationEventType type, Entity source, CallbackInfo ci) {
        if (type == ReputationEventType.ZOMBIE_VILLAGER_CURED) {
            VillagerLife.onCured((Villager) (Object) this, source);
            ci.cancel();
        }
    }

    @Inject(method = "customServerAiStep", at = @At("TAIL"))
    private void minceraft$tick(ServerLevel level, CallbackInfo ci) {
        VillagerLife.tick((Villager) (Object) this, level);
    }
}
