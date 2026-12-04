package com.minceraft.duel;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.SimpleContainer;

/** A one-row chest where a duelist puts their item stakes. Closing it locks the stakes in. */
public final class StakeMenu extends ChestMenu {
    private final Runnable onClose;
    private boolean closed;

    public StakeMenu(int id, Inventory inventory, SimpleContainer stakes, Runnable onClose) {
        super(MenuType.GENERIC_9x1, id, inventory, stakes, 1);
        this.onClose = onClose;
    }

    @Override
    public boolean stillValid(Player player) { return true; }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!closed && !player.level().isClientSide()) {
            closed = true;
            onClose.run();
        }
    }
}
