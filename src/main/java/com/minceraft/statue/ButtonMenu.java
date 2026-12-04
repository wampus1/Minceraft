package com.minceraft.statue;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

/**
 * A chest-style menu whose slots act as buttons. Uses the vanilla chest screen, so it needs
 * no client code and stays in sync in multiplayer. Items can't be moved in or out.
 */
public abstract class ButtonMenu extends ChestMenu {
    protected final SimpleContainer buttons;
    protected final ServerPlayer viewer;

    protected ButtonMenu(int id, Inventory inventory, ServerPlayer viewer, int rows) {
        this(id, inventory, viewer, rows, new SimpleContainer(rows * 9));
    }

    private ButtonMenu(int id, Inventory inventory, ServerPlayer viewer, int rows, SimpleContainer container) {
        super(switch (rows) { case 1 -> MenuType.GENERIC_9x1; case 2 -> MenuType.GENERIC_9x2; case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5; case 6 -> MenuType.GENERIC_9x6; default -> MenuType.GENERIC_9x3; }, id, inventory, container, rows);
        this.buttons = container;
        this.viewer = viewer;
    }

    /** Fill the button slots. Called once the menu is created and again after each click. */
    protected abstract void draw();

    /** Handle a click on button slot {@code slot}. {@code right} is true for a right click. */
    protected abstract void onButton(int slot, boolean right, boolean shift);

    protected void set(int slot, ItemStack stack) { buttons.setItem(slot, stack); }

    @Override
    public void clicked(int slotIndex, int buttonNum, ContainerInput input, Player player) {
        if (slotIndex >= 0 && slotIndex < buttons.getContainerSize() && (input == ContainerInput.PICKUP || input == ContainerInput.QUICK_MOVE)) {
            onButton(slotIndex, buttonNum == 1, input == ContainerInput.QUICK_MOVE);
            if (player.containerMenu == this) draw();
        }
        sendAllDataToRemote();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) { return ItemStack.EMPTY; }

    @Override
    public boolean stillValid(Player player) { return true; }

    @Override
    public void removed(Player player) {
        buttons.clearContent();
        super.removed(player);
    }
}
