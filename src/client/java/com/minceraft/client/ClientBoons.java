package com.minceraft.client;

import com.minceraft.boon.Boon;
import com.minceraft.boon.BoonHud;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * The boon row in the top-left corner: one tile per boon, in the style of the vanilla effect
 * icons, with pips for its level. Tiles dim when you leave your shrine's area, a used Second Wind
 * goes dark, and a boon you just gained flashes.
 */
public final class ClientBoons {
    private static final Identifier TILE = Identifier.withDefaultNamespace("hud/effect_background");
    private static final Identifier TILE_STRONG = Identifier.withDefaultNamespace("hud/effect_background_ambient");
    private static final int SIZE = 24, GAP = 1, PER_ROW = 8;

    private static byte[] levels = new byte[0];
    private static boolean active;
    private static boolean secondWindUsed;
    private static final long[] flashAt = new long[Boon.values().length];

    private ClientBoons() {}

    public static void init() {
        ClientPlayNetworking.registerGlobalReceiver(BoonHud.Payload.TYPE, (payload, ctx) -> {
            byte[] next = payload.levels();
            long now = System.currentTimeMillis();
            for (int i = 0; i < next.length && i < flashAt.length; i++) {
                int before = i < levels.length ? levels[i] : 0;
                if (next[i] > before) flashAt[i] = now;
            }
            levels = next;
            active = payload.active();
            secondWindUsed = payload.secondWindUsed();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> levels = new byte[0]);
        HudElementRegistry.attachElementAfter(VanillaHudElements.MOB_EFFECTS,
                Identifier.fromNamespaceAndPath("minceraft", "boons"), (g, delta) -> draw(g));
    }

    private static void draw(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || levels.length == 0) return;
        long now = System.currentTimeMillis();
        int n = 0;
        Boon[] all = Boon.values();
        for (int i = 0; i < levels.length && i < all.length; i++) {
            int lvl = levels[i];
            if (lvl <= 0) continue;
            Boon b = all[i];
            int x = 2 + (n % PER_ROW) * (SIZE + GAP);
            int y = 2 + (n / PER_ROW) * (SIZE + GAP);
            n++;
            g.blitSprite(RenderPipelines.GUI_TEXTURED, lvl == Boon.MAX_LEVEL ? TILE_STRONG : TILE, x, y, SIZE, SIZE);
            g.item(new ItemStack(b.icon), x + 4, y + 3);
            // level pips along the bottom edge
            for (int p = 0; p < lvl; p++) {
                int px = x + SIZE / 2 - (lvl * 4 - 1) / 2 + p * 4;
                g.fill(px, y + SIZE - 4, px + 3, y + SIZE - 2, 0xFF1A1A1A);
                g.fill(px, y + SIZE - 4, px + 2, y + SIZE - 3, 0xFF7FE6FF);
            }
            boolean spent = b == Boon.SECOND_WIND && secondWindUsed;
            if (!active || spent) g.fill(x + 1, y + 1, x + SIZE - 1, y + SIZE - 1, spent ? 0xB0200808 : 0x99101018);
            float flash = 1f - (now - flashAt[i]) / 1200f;
            if (flash > 0 && active) {
                int a = (int) (flash * flash * 0xC0);
                g.fill(x + 1, y + 1, x + SIZE - 1, y + SIZE - 1, a << 24 | 0xBFF6FF);
            }
        }
    }
}
