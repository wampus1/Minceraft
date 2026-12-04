package com.minceraft.client.screen;

import com.minceraft.registry.ModItems;
import com.minceraft.statue.StatueMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * The Statue of the Ages: your hearts drawn as HUD hearts, the heart gift with its active-day trough, the players
 * at the statue you can give hearts to, and buttons for the ages and items waiting for you.
 */
public class StatueScreen extends AbstractContainerScreen<StatueMenu> {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("minceraft", "textures/gui/container/statue.png");
    private static final Identifier HEART = Identifier.withDefaultNamespace("hud/heart/full");
    private static final Identifier HEART_EMPTY = Identifier.withDefaultNamespace("hud/heart/container");
    private static final int TEXT = 0xFF404040, LIGHT_TEXT = 0xFFE8D8D8, ROW_Y = 96, ROW_H = 15;

    private Button gift, claim;
    private final List<Button> give = new ArrayList<>();

    public StatueScreen(StatueMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 216, 174);
    }

    private static net.minecraft.network.chat.MutableComponent tr(String key, Object... args) { return Component.translatable("minceraft." + key, args); }

    private void press(int id) {
        if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    @Override
    protected void init() {
        super.init();
        var o = menu.opening();
        gift = addRenderableWidget(Button.builder(tr("statue.screen.make"), b -> press(StatueMenu.GIFT))
                .bounds(leftPos + 146, topPos + 56, 58, 18).build());
        give.clear();
        for (int i = 0; i < o.nearby().size(); i++) {
            int y = topPos + ROW_Y + i * ROW_H;
            int idx = i;
            give.add(addRenderableWidget(Button.builder(Component.literal("+1"), b -> press(StatueMenu.GIVE_ONE + idx))
                    .bounds(leftPos + 156, y, 24, 13).tooltip(Tooltip.create(tr("statue.transfer.left"))).build()));
            give.add(addRenderableWidget(Button.builder(Component.literal("+2"), b -> press(StatueMenu.GIVE_TWO + idx))
                    .bounds(leftPos + 182, y, 24, 13).tooltip(Tooltip.create(tr("statue.transfer.right"))).build()));
        }
        addRenderableWidget(Button.builder(tr("statue.age"), b -> press(StatueMenu.AGES))
                .bounds(leftPos + 7, topPos + 148, 99, 20).tooltip(Tooltip.create(tr("age.current", o.age()))).build());
        claim = addRenderableWidget(Button.builder(tr("statue.claim"), b -> press(StatueMenu.CLAIM))
                .bounds(leftPos + 110, topPos + 148, 99, 20).build());
        refresh();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        refresh();
    }

    private void refresh() {
        if (gift == null) return;
        gift.active = menu.giftReady();
        gift.setMessage(menu.giftReady() ? tr("statue.screen.make") : tr("statue.screen.days", menu.giftDaysLeft()));
        gift.setTooltip(menu.giftReady() ? null : Tooltip.create(tr("statue.gift.wait", menu.giftDaysLeft())));
        int n = menu.claims();
        claim.active = n > 0;
        claim.setMessage(n > 0 ? tr("statue.screen.collect", n) : tr("statue.claim"));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        super.extractBackground(g, mouseX, mouseY, partial);
        int x = leftPos, y = topPos;
        g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x, y, 0, 0, imageWidth, imageHeight, 256, 256);
        var o = menu.opening();
        // hearts, ten to a row like the HUD; empty containers up to the cap
        int shown = Math.min(20, Math.max(o.cap(), menu.hearts()));
        for (int i = 0; i < shown; i++) {
            int hx = x + 11 + (i % 10) * 9, hy = y + 21 + (i / 10) * 10;
            g.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_EMPTY, hx, hy, 9, 9);
            if (i < menu.hearts()) g.blitSprite(RenderPipelines.GUI_TEXTURED, HEART, hx, hy, 9, 9);
        }
        // the gift: its token, and the trough filling over the active days
        g.item(new ItemStack(ModItems.HEART_TOKEN), x + 11, y + 56);
        float done = menu.giftReady() ? 1f : 1f - (float) menu.giftDaysLeft() / Math.max(1, o.giftDays());
        int w = Math.round(106 * Math.max(0, Math.min(1, done)));
        if (w > 0) g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x + 32, y + 70, 0, 180, w, 4, 256, 256);
        // faces of the players who can take your hearts
        for (int i = 0; i < o.nearby().size(); i++) {
            PlayerFaceExtractor.extractRenderState(g, o.nearby().get(i).profile(), x + 11, y + ROW_Y + 2 + i * ROW_H, 9);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        g.text(font, title, titleLabelX, titleLabelY, TEXT, false);
        var o = menu.opening();
        // hearts tray: count and floor on the right
        String count = menu.hearts() + " / " + o.cap();
        g.text(font, count, 205 - font.width(count), 22, LIGHT_TEXT, false);
        Component floor = tr("statue.screen.floor", o.floor()).withStyle(ChatFormatting.GRAY);
        g.text(font, floor, 205 - font.width(floor), 34, 0xFFB8A8A8, false);
        // gift tray
        g.text(font, tr("statue.gift"), 32, 56, TEXT, false);
        // the list
        g.text(font, tr("statue.transfer"), 8, 83, TEXT, false);
        if (o.nearby().isEmpty()) {
            Component none = tr("statue.screen.nobody", o.radius());
            g.text(font, none, (imageWidth - font.width(none)) / 2, ROW_Y + 18, 0xFF303030, false);
        }
        for (int i = 0; i < o.nearby().size(); i++) {
            var n = o.nearby().get(i);
            int ry = ROW_Y + 3 + i * ROW_H;
            g.text(font, n.name(), 24, ry, 0xFFFFFFFF, true);
            String h = String.valueOf(n.hearts());
            g.text(font, h, 140 - font.width(h), ry, 0xFFFFFFFF, true);
            g.blitSprite(RenderPipelines.GUI_TEXTURED, HEART, 142, ry - 1, 9, 9);
        }
    }

    @Override
    protected void extractTooltip(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        super.extractTooltip(g, mouseX, mouseY);
        var o = menu.opening();
        int x = mouseX - leftPos, y = mouseY - topPos;
        if (x >= 8 && x < 208 && y >= 52 && y < 78 && !(x >= 146 && x < 204 && y >= 56 && y < 74)) {
            g.setComponentTooltipForNextFrame(font, List.of(
                    tr("statue.gift").withStyle(ChatFormatting.RED),
                    tr("statue.gift.desc", o.giftHearts()).withStyle(ChatFormatting.GRAY),
                    tr("statue.gift.active_day", o.activeDayMinutes()).withStyle(ChatFormatting.DARK_GRAY)), mouseX, mouseY);
        } else if (x >= 8 && x < 208 && y >= 18 && y < 46) {
            g.setComponentTooltipForNextFrame(font, List.of(
                    tr("statue.info").withStyle(ChatFormatting.GOLD),
                    tr("statue.info.floor", o.floor()).withStyle(ChatFormatting.GRAY)), mouseX, mouseY);
        } else if (x >= 8 && x < 150 && y >= 92 && y < 142 && !o.nearby().isEmpty()) {
            g.setComponentTooltipForNextFrame(font, List.of(tr("statue.transfer.desc").withStyle(ChatFormatting.GRAY)), mouseX, mouseY);
        }
    }
}
