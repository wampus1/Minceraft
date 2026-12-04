package com.minceraft.client;

import com.minceraft.cave.DisturbancePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/** Draws the disturbance gauge where the hunger bar used to be, and drives camera shake. */
public final class ClientDisturbance {
    /** Gauge marks. Matches the server defaults; the gauge is full at the collapse threshold. */
    private static final float[] MARKS = {30, 70, 120};
    private static final float MAX = 180;

    private static float value;
    private static boolean visible;
    private static float shake;
    private static long shakeAt;

    private ClientDisturbance() {}

    public static void init() {
        ClientPlayNetworking.registerGlobalReceiver(DisturbancePayload.TYPE, (payload, ctx) -> {
            value = payload.value();
            visible = payload.underground();
            if (payload.shake() > 0) {
                shake = Math.max(payload.shake(), currentShake());
                shakeAt = System.currentTimeMillis();
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> { value = 0; visible = false; shake = 0; });
        HudElementRegistry.attachElementAfter(VanillaHudElements.ARMOR_BAR,
                Identifier.fromNamespaceAndPath("minceraft", "disturbance"), (g, delta) -> draw(g));
    }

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
        int y = g.guiHeight() - 39 + 2;
        float frac = Math.min(1f, value / MAX);
        // frame and background
        g.fill(left - 1, y - 1, right + 1, y + 6, 0xFF1A1A1A);
        g.fill(left, y, right, y + 5, 0xFF3A3A3A);
        int filled = (int) (81 * frac);
        int color = frac < 30 / MAX ? 0xFF6FA34A : frac < 70 / MAX ? 0xFFD8C039 : frac < 120 / MAX ? 0xFFE0802A : frac < 1 ? 0xFFC83A2A : 0xFF8A1010;
        int dark = (color & 0xFEFEFE) >> 1 | 0xFF000000;
        if (filled > 0) {
            g.fill(left, y, left + filled, y + 5, dark);
            g.fill(left, y, left + filled, y + 3, color);
        }
        if (frac >= 1 && (System.currentTimeMillis() / 300) % 2 == 0) g.fill(left, y, right, y + 5, 0x40FF2020);
        for (float m : MARKS) {
            int x = left + (int) (81 * m / MAX);
            g.fill(x, y - 1, x + 1, y + 6, value >= m ? 0xFF201010 : 0xFFE8E8E8);
        }
    }
}
