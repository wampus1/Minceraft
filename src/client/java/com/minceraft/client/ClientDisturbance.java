package com.minceraft.client;

import com.minceraft.cave.DisturbancePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** Draws the disturbance gauge where the hunger bar used to be, and drives camera shake. */
public final class ClientDisturbance {
    /** Gauge marks. Matches the server defaults; the gauge is full at the collapse threshold. */
    private static final float[] MARKS = {30, 70, 120};
    private static final float MAX = 180;

    private static final Identifier TEX = Identifier.fromNamespaceAndPath("minceraft", "textures/gui/disturbance.png");

    private static float value;
    private static boolean visible;
    private static float shake;
    private static long shakeAt;
    private static boolean intense;

    private ClientDisturbance() {}

    public static void init() {
        ClientPlayNetworking.registerGlobalReceiver(DisturbancePayload.TYPE, (payload, ctx) -> {
            value = payload.value();
            visible = payload.underground();
            if (intense && !payload.intense()) {
                // the fight is over: let the battle music fade out instead of playing to the end
                Minecraft.getInstance().getMusicManager().stopPlaying(net.minecraft.sounds.Musics.END_BOSS);
            }
            intense = payload.intense();
            if (payload.shake() > 0) {
                shake = Math.max(payload.shake(), currentShake());
                shakeAt = System.currentTimeMillis();
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> { value = 0; visible = false; shake = 0; intense = false; });
        HudElementRegistry.attachElementAfter(VanillaHudElements.ARMOR_BAR,
                Identifier.fromNamespaceAndPath("minceraft", "disturbance"), (g, delta) -> draw(g));
    }

    /** A wave is on or the cave is coming down: {@code MusicMixin} plays battle music. */
    public static boolean intense() { return intense && ClientConfig.get().battleMusic; }

    /** Shake strength now, fading out over a second. */
    public static float currentShake() {
        if (!ClientConfig.get().cameraShake || shake <= 0) return 0;
        float t = (System.currentTimeMillis() - shakeAt) / 1000f;
        return Math.max(0, shake * (1 - t));
    }

    private static void draw(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (!visible || mc.player == null || mc.player.isSpectator()
                || mc.gameMode == null || !mc.gameMode.canHurtPlayer()) return;
        int right = g.guiWidth() / 2 + 91;
        int left = right - 81;
        int y = g.guiHeight() - 39;
        float frac = Math.min(1f, value / MAX);
        // Stone trough, then the moss-to-ember fill revealed up to the current level.
        g.blit(RenderPipelines.GUI_TEXTURED, TEX, left, y, 0, 0, 81, 9, 128, 32);
        int filled = Math.round(77 * frac);
        if (filled > 0) g.blit(RenderPipelines.GUI_TEXTURED, TEX, left + 2, y + 3, 2, 13, filled, 4, 128, 32);
        // At the collapse threshold the channel throbs red.
        if (frac >= 1) {
            int a = (int) (0x50 + 0x40 * Math.sin(System.currentTimeMillis() / 160.0));
            g.fill(left + 2, y + 2, left + 79, y + 7, a << 24 | 0xFF2010);
        }
        for (float m : MARKS) {
            int x = left + 2 + Math.round(77 * m / MAX) - 1;
            g.blit(RenderPipelines.GUI_TEXTURED, TEX, x, y, value >= m ? 4 : 0, 20, 3, 9, 128, 32);
        }
    }
}
