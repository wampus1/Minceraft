package com.minceraft.client.screen;

import com.minceraft.age.AgeMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * The statue's Ages page: the age you're in and the next, your share of the work against the payout line, and a row
 * per requirement with its delivered trough (your part in gold) and a Give button.
 */
public class AgeScreen extends AbstractContainerScreen<AgeMenu> {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("minceraft", "textures/gui/container/ages.png");
    private static final int TEXT = 0xFF404040, ROW_Y = 51, ROW_H = 18, BAR_W = 100;

    private final List<Button> give = new ArrayList<>();

    public AgeScreen(AgeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 216, 210);
    }

    private static MutableComponent tr(String key, Object... args) { return Component.translatable("minceraft." + key, args); }

    private void press(int id) {
        if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    @Override
    protected void init() {
        super.init();
        give.clear();
        var rows = menu.opening().rows();
        for (int i = 0; i < rows.size(); i++) {
            int idx = i;
            give.add(addRenderableWidget(Button.builder(tr("age.give"), b -> press(AgeMenu.GIVE + idx))
                    .bounds(leftPos + 168, topPos + ROW_Y + i * ROW_H + 1, 38, 16).build()));
        }
        addRenderableWidget(Button.builder(tr("statue.back"), b -> press(AgeMenu.BACK)).bounds(leftPos + 7, topPos + 184, 99, 20).build());
        refresh();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        refresh();
    }

    private boolean done(int i) { return menu.delivered(i) >= menu.opening().rows().get(i).count(); }

    private void refresh() {
        var rows = menu.opening().rows();
        for (int i = 0; i < give.size(); i++) {
            boolean full = !rows.get(i).adventure() && menu.yours(i) >= menu.limit(i);
            give.get(i).active = !done(i) && !full;
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        super.extractBackground(g, mouseX, mouseY, partial);
        int x = leftPos, y = topPos;
        g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x, y, 0, 0, imageWidth, imageHeight, 256, 256);
        var o = menu.opening();
        g.item(new ItemStack(Items.CLOCK), x + 11, y + 23);
        if (!o.last()) {
            // your share, with a notch where a payout starts
            int w = Math.round(64 * Math.min(1f, menu.share()));
            if (w > 0) g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x + 140, y + 38, 0, 226, w, 3, 256, 256);
            int notch = x + 140 + Math.round(64 * o.minSharePercent() / 100f);
            g.fill(notch, y + 37, notch + 1, y + 42, 0xFFFFFFFF);
        }
        for (int i = 0; i < o.rows().size(); i++) {
            var r = o.rows().get(i);
            int ry = y + ROW_Y + i * ROW_H;
            g.item(r.icon(), x + 9, ry + 1);
            int count = Math.max(1, r.count());
            if (done(i)) {
                g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x + 30, ry + 12, 0, 232, BAR_W, 3, 256, 256);
                continue;
            }
            int all = Math.round(BAR_W * Math.min(1f, menu.delivered(i) / (float) count));
            int mine = Math.min(all, Math.round(BAR_W * Math.min(1f, menu.yours(i) / (float) count)));
            if (all > 0) g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x + 30, ry + 12, 0, 220, all, 3, 256, 256);
            if (mine > 0) g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x + 30, ry + 12, 0, 226, mine, 3, 256, 256);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        g.text(font, title, titleLabelX, titleLabelY, TEXT, false);
        var o = menu.opening();
        g.text(font, o.current().copy().withStyle(ChatFormatting.BOLD), 32, 21, 0xFF5A3A10, false);
        g.text(font, o.last() ? tr("age.final") : tr("age.next", o.next()), 32, 35, TEXT, false);
        if (!o.last()) {
            String pct = Math.round(menu.share() * 100) + "%";
            Component share = tr("age.screen.share");
            g.text(font, share, 139, 22, TEXT, false);
            g.text(font, pct, 205 - font.width(pct), 22, TEXT, false);
        }
        if (o.rows().isEmpty()) {
            Component none = o.last() ? tr("age.screen.done") : tr("age.undecided");
            g.text(font, none, (imageWidth - font.width(none)) / 2, ROW_Y + 58, 0xFF303030, false);
        }
        for (int i = 0; i < o.rows().size(); i++) {
            var r = o.rows().get(i);
            int ry = ROW_Y + i * ROW_H;
            String n = menu.delivered(i) + "/" + r.count();
            int nx = 164 - font.width(n);
            Component name = r.icon().getHoverName();
            String shown = font.plainSubstrByWidth(name.getString(), nx - 32);
            g.text(font, shown, 29, ry + 2, done(i) ? 0xFFB8FFB0 : 0xFFFFFFFF, true);
            g.text(font, n, nx, ry + 2, done(i) ? 0xFFB8FFB0 : 0xFFE0E0E0, true);
        }
    }

    @Override
    protected void extractTooltip(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        super.extractTooltip(g, mouseX, mouseY);
        var o = menu.opening();
        int x = mouseX - leftPos, y = mouseY - topPos;
        if (!o.last() && x >= 136 && x < 208 && y >= 18 && y < 46) {
            g.setComponentTooltipForNextFrame(font, List.of(
                    tr("age.your_share", Math.round(menu.share() * 1000) / 10f, o.minSharePercent()).withStyle(ChatFormatting.GOLD),
                    tr("age.cap", o.capPercent()).withStyle(ChatFormatting.GRAY)), mouseX, mouseY);
            return;
        }
        if (x < 8 || x >= 166 || y < ROW_Y) return;
        int i = (y - ROW_Y) / ROW_H;
        if (i >= o.rows().size()) return;
        var r = o.rows().get(i);
        List<Component> lines = new ArrayList<>();
        lines.add(r.icon().getHoverName().copy().withStyle(done(i) ? ChatFormatting.GREEN : ChatFormatting.AQUA));
        lines.add(tr("age.req.progress", menu.delivered(i), r.count()).withStyle(done(i) ? ChatFormatting.GREEN : ChatFormatting.WHITE));
        if (r.adventure()) lines.add(tr("age.req.adventure").withStyle(ChatFormatting.LIGHT_PURPLE));
        else lines.add(tr("age.req.yours", menu.yours(i), menu.limit(i)).withStyle(ChatFormatting.GOLD));
        if (r.maxPerItem() > 0) lines.add(tr("age.req.per_item", r.maxPerItem()).withStyle(ChatFormatting.GRAY));
        if (!r.accepts().getString().isEmpty()) lines.add(r.accepts().copy().withStyle(ChatFormatting.GRAY));
        g.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
    }
}
