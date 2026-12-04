package com.minceraft.mixin;

import com.minceraft.survival.CombatTweaks;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.MaceItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Caps the mace's fall-damage bonus. */
@Mixin(MaceItem.class)
public abstract class MaceItemMixin {
    @Inject(method = "getAttackDamageBonus", at = @At("RETURN"), cancellable = true)
    private void minceraft$cap(Entity victim, float damage, DamageSource source, CallbackInfoReturnable<Float> cir) {
        if (cir.getReturnValueF() > CombatTweaks.MACE_BONUS_CAP) cir.setReturnValue(CombatTweaks.MACE_BONUS_CAP);
    }
}
