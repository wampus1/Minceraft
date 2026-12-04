package com.minceraft.mixin;

import com.minceraft.survival.FoodRules;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No hunger: food level is pinned, there's no starving and no natural regeneration. */
@Mixin(FoodData.class)
public abstract class FoodDataMixin {
    @Shadow private int foodLevel;
    @Shadow private float saturationLevel;
    @Shadow private float exhaustionLevel;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void minceraft$pin(ServerPlayer player, CallbackInfo ci) {
        foodLevel = FoodRules.PINNED_FOOD;
        saturationLevel = 0;
        exhaustionLevel = 0;
        ci.cancel();
    }
}
