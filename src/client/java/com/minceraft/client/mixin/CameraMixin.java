package com.minceraft.client.mixin;

import com.minceraft.client.ClientDisturbance;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A small camera shake during waves and cave-ins (can be turned off in minceraft-client.json). */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow private float xRot;
    @Shadow private float yRot;
    @Shadow protected abstract void setRotation(float yRot, float xRot);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void minceraft$shake(float partialTicks, CallbackInfo ci) {
        float s = ClientDisturbance.currentShake();
        if (s <= 0) return;
        double t = System.nanoTime() / 1e9;
        float dy = (float) (Math.sin(t * 41) + Math.sin(t * 23.7) * 0.6) * s * 1.2f;
        float dx = (float) (Math.sin(t * 37.3 + 1.3) + Math.sin(t * 19.1) * 0.6) * s * 1.2f;
        setRotation(yRot + dy, xRot + dx);
    }
}
