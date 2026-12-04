package com.minceraft.client.screen;

import com.minceraft.shrine.ShrineBlockEntity;
import com.minceraft.shrine.ShrineMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Items;

import java.util.List;

/** The Delver's Shrine: sixteen shard sockets, a catalyst socket and a status panel with the time to the next boon. */
public class ShrineScreen extends AbstractContainerScreen<ShrineMenu> {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("minceraft", "textures/gui/container/delvers_shrine.png");
    private static final int BAR_X = 31, BAR_Y = 73, BAR_W = 138, BAR_H = 5, TEXT = 0xFF404040;

    public ShrineScreen(ShrineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 178);
        inventoryLabelY = 85;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        super.extractBackground(g, mouseX, mouseY, partial);
        int x = (width - imageWidth) / 2, y = (height - imageHeight) / 2;
        g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x, y, 0, 0, imageWidth, imageHeight, 256, 256);
        if (menu.state() != ShrineBlockEntity.STATE_EMPTY) {
            float done = 1f - (float) menu.secondsLeft() / menu.intervalSeconds();
            int w = Math.round(BAR_W * Math.max(0, Math.min(1, done)));
            if (w > 0) g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x + BAR_X, y + BAR_Y, 0, 180, w, BAR_H, 256, 256);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        super.extractLabels(g, mouseX, mouseY);
        Component status = switch (menu.state()) {
            case ShrineBlockEntity.STATE_EMPTY -> Component.translatable("minceraft.shrine.screen.empty").withStyle(ChatFormatting.DARK_RED);
            case ShrineBlockEntity.STATE_WAITING -> Component.translatable("minceraft.shrine.screen.waiting");
            default -> Component.translatable("minceraft.shrine.screen.next", clock(menu.secondsLeft()));
        };
        g.text(font, status, 30, 61, TEXT, false);
        String count = menu.shards() + " / " + ShrineBlockEntity.SHARD_SLOTS;
        g.text(font, count, imageWidth - 8 - font.width(count), titleLabelY, 0xFF2E6E70, false);
    }

    @Override
    protected void extractTooltip(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        super.extractTooltip(g, mouseX, mouseY);
        int x = (width - imageWidth) / 2, y = (height - imageHeight) / 2;
        // explain the catalyst socket while it's empty
        if (hoveredSlot != null && hoveredSlot.index == ShrineBlockEntity.MODIFIER_SLOT && !hoveredSlot.hasItem()) {
            g.setComponentTooltipForNextFrame(font, List.of(
                    Component.translatable("minceraft.shrine.modifier").withStyle(ChatFormatting.GOLD),
                    Component.translatable("minceraft.shrine.screen.glowstone", new net.minecraft.world.item.ItemStack(Items.GLOWSTONE_DUST).getHoverName()).withStyle(ChatFormatting.GRAY),
                    Component.translatable("minceraft.shrine.screen.redstone", new net.minecraft.world.item.ItemStack(Items.REDSTONE).getHoverName()).withStyle(ChatFormatting.GRAY)), mouseX, mouseY);
        } else if (mouseX >= x + BAR_X - 1 && mouseX < x + BAR_X + BAR_W + 1 && mouseY >= y + BAR_Y - 1 && mouseY < y + BAR_Y + BAR_H + 1) {
            g.setComponentTooltipForNextFrame(font, List.of(
                    Component.translatable("minceraft.shrine.screen.interval", menu.intervalSeconds() / 60).withStyle(ChatFormatting.AQUA),
                    Component.translatable("minceraft.shrine.screen.delvers", menu.delvers()).withStyle(ChatFormatting.GRAY),
                    Component.translatable("minceraft.shrine.screen.area_hint").withStyle(ChatFormatting.DARK_GRAY)), mouseX, mouseY);
        }
    }

    private static String clock(int seconds) { return seconds / 60 + ":" + String.format("%02d", seconds % 60); }
}
