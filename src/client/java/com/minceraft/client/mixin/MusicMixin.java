package com.minceraft.client.mixin;

import com.minceraft.client.ClientDisturbance;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.Musics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While a wave is coming or the cave is collapsing, the dragon fight music takes over. */
@Mixin(Minecraft.class)
public class MusicMixin {
    @Inject(method = "getSituationalMusic", at = @At("HEAD"), cancellable = true)
    private void minceraft$battleMusic(CallbackInfoReturnable<Music> cir) {
        if (ClientDisturbance.intense()) cir.setReturnValue(Musics.END_BOSS);
    }
}
