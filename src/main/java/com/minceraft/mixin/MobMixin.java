package com.minceraft.mixin;

import com.minceraft.mobs.EnhancedMobs;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Mob.class)
public abstract class MobMixin {
    @Inject(method = "finalizeSpawn", at = @At("RETURN"))
    private void minceraft$spawned(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
                                   SpawnGroupData data, CallbackInfoReturnable<SpawnGroupData> cir) {
        EnhancedMobs.onSpawn((Mob) (Object) this, reason);
    }

    @Inject(method = "aiStep", at = @At("TAIL"))
    private void minceraft$tick(CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        if (!self.level().isClientSide()) EnhancedMobs.tick(self);
    }
}
