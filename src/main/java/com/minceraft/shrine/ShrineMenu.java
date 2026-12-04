package com.minceraft.shrine;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The shrine's screen is a plain 3-row chest (no client code): two rows of shard slots, a status item, and a
 * modifier slot. Only Deep Shards (one per slot) and glowstone/redstone (modifier) can go in.
 */
public class ShrineMenu extends ChestMenu {
    public ShrineMenu(int id, Inventory inventory, ShrineBlockEntity shrine) {
        super(MenuType.GENERIC_9x3, id, inventory, shrine, 3);
        for (int i = 0; i < ShrineBlockEntity.SIZE; i++) {
            Slot old = slots.get(i);
            Slot replacement = new ShrineSlot(shrine, i, old.x, old.y);
            replacement.index = i;
            slots.set(i, replacement);
        }
    }

    /** Shift-clicking a stack of shards fills one slot per shard (vanilla would stop after the first). */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < ShrineBlockEntity.SIZE) return super.quickMoveStack(player, index);
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        while (!stack.isEmpty() && moveItemStackTo(stack, 0, ShrineBlockEntity.SIZE, false)) { }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return ItemStack.EMPTY;
    }

    private static final class ShrineSlot extends Slot {
        private final boolean real;

        ShrineSlot(ShrineBlockEntity shrine, int slot, int x, int y) {
            super(shrine, slot, x, y);
            this.real = ShrineBlockEntity.isShardSlot(slot) || slot == ShrineBlockEntity.MODIFIER_SLOT;
        }

        @Override
        public boolean mayPlace(ItemStack stack) { return real && container.canPlaceItem(getContainerSlot(), stack); }

        @Override
        public boolean mayPickup(Player player) { return real; }

        @Override
        public int getMaxStackSize() { return 1; }

        @Override
        public int getMaxStackSize(ItemStack stack) { return 1; }
    }
}
