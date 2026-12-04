package com.minceraft.mixin;

import com.minceraft.enchant.Enchants;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Sure-foot: no sliding on ice. Runs on the client (where players move) and the server. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityFrictionMixin {
    @Redirect(method = "travelInAir", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/Block;getFriction()F"))
    private float minceraft$friction(Block block) {
        return Enchants.friction((LivingEntity) (Object) this, block.getFriction());
    }
}
