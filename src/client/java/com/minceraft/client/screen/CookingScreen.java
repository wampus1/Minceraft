package com.minceraft.client.screen;

import com.minceraft.meal.CookingMenu;
import com.minceraft.meal.Meals;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * The Cooking Pot: foods on a wooden board, seasonings in a herb tray, a platter over the fire, and the meal it would
 * make. Whether the mix cooks is worked out live from the slots, so the status line says what's missing before you
 * press Cook, and the fire and arrow come alive once it's ready.
 */
public class CookingScreen extends AbstractContainerScreen<CookingMenu> {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("minceraft", "textures/gui/container/cooking_pot.png");
    private static final Identifier ARROW = Identifier.withDefaultNamespace("container/furnace/burn_progress");
    private static final Identifier FLAME = Identifier.withDefaultNamespace("container/furnace/lit_progress");
    private static final int TEXT = 0xFF404040, ARROW_X = 156, ARROW_Y = 29, FLAME_X = 137, FLAME_Y = 48, MEAL_X = 187, MEAL_Y = 28,
            STATUS_Y = 62, STATUS_W = 126;

    private Button cook;
    private String problem = "empty";
    private List<Item> foods = List.of();
    private ItemStack meal = ItemStack.EMPTY;
    private int ticks;

    public CookingScreen(CookingMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 212, 176);
        inventoryLabelX = CookingMenu.INV_X;
        inventoryLabelY = 82;
    }

    private static MutableComponent tr(String key, Object... args) { return Component.translatable("minceraft." + key, args); }

    @Override
    protected void init() {
        super.init();
        cook = addRenderableWidget(Button.builder(tr("pot.cook"), b -> {
            if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, CookingMenu.COOK);
        }).bounds(leftPos + 152, topPos + 56, 54, 18).build());
        update();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        ticks++;
        update();
    }

    /** Re-check the mix: the same rules the server cooks by. */
    private void update() {
        List<Item> now = new ArrayList<>();
        problem = CookingMenu.problem(menu.box(), now);
        if (problem != null) meal = ItemStack.EMPTY;
        else if (meal.isEmpty() || !now.equals(foods)) meal = Meals.create(now);
        foods = now;
        if (cook != null) cook.active = problem == null;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        super.extractBackground(g, mouseX, mouseY, partial);
        int x = leftPos, y = topPos;
        g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x, y, 0, 0, imageWidth, imageHeight, 256, 256);
        if (problem != null) return;
        // ready: the fire is lit and flickers, the arrow keeps filling toward the meal
        int flame = 11 + (int) Math.round(Math.sin((ticks + partial) * 0.7) * 1.5 + Math.sin((ticks + partial) * 1.9));
        flame = Math.max(8, Math.min(14, flame));
        g.blitSprite(RenderPipelines.GUI_TEXTURED, FLAME, 14, 14, 0, 14 - flame, x + FLAME_X, y + FLAME_Y + 14 - flame, 14, flame);
        int fill = Math.round(((ticks + partial) % 30) / 30f * 24);
        if (fill > 0) g.blitSprite(RenderPipelines.GUI_TEXTURED, ARROW, 24, 16, 0, 0, x + ARROW_X, y + ARROW_Y, fill, 16);
        g.item(meal, x + MEAL_X, y + MEAL_Y);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        super.extractLabels(g, mouseX, mouseY);
        Component status = problem == null ? tr("pot.ready", foods.size()).withStyle(ChatFormatting.DARK_GREEN)
                : "empty".equals(problem) ? tr("pot.why.empty")
                : tr("pot.why." + problem, Math.max(Meals.MIN, foods.size())).withStyle(ChatFormatting.DARK_RED);
        List<FormattedCharSequence> lines = font.split(status, STATUS_W);
        for (int i = 0; i < lines.size() && i < 2; i++) g.text(font, lines.get(i), 8, STATUS_Y + i * 9, TEXT, false);
    }

    @Override
    protected void extractTooltip(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        super.extractTooltip(g, mouseX, mouseY);
        int x = mouseX - leftPos, y = mouseY - topPos;
        if (!meal.isEmpty() && x >= MEAL_X - 4 && x < MEAL_X + 20 && y >= MEAL_Y - 4 && y < MEAL_Y + 20) {
            g.setTooltipForNextFrame(font, meal, mouseX, mouseY);
            return;
        }
        if (hoveredSlot == null || hoveredSlot.hasItem() || hoveredSlot.index > CookingMenu.PLATTER) return;
        String key = hoveredSlot.index == CookingMenu.PLATTER ? "pot.info.3" : hoveredSlot.index < CookingMenu.SEASON[0] ? "pot.info.1" : "pot.info.2";
        g.setComponentTooltipForNextFrame(font, List.of(tr(key).withStyle(ChatFormatting.GRAY)), mouseX, mouseY);
    }
}
