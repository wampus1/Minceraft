package com.minceraft.shrine;

import com.minceraft.registry.ModItems;
import com.minceraft.registry.ModMenus;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The shrine's screen: two rows of eight shard sockets, a catalyst socket, and a status panel (time to the next boon,
 * how many delvers it's serving). Status numbers are synced with {@link ContainerData}.
 */
public class ShrineMenu extends AbstractContainerMenu {
    public static final int SHARD_X = 8, SHARD_Y = 20, CATALYST_X = 8, CATALYST_Y = 62, INV_Y = 96;
    private final Container shrine;
    private final ContainerData data;

    /** Client side. */
    public ShrineMenu(int id, Inventory inventory) {
        this(id, inventory, new SimpleContainer(ShrineBlockEntity.SIZE), new SimpleContainerData(ShrineBlockEntity.DATA_COUNT));
    }

    public ShrineMenu(int id, Inventory inventory, Container shrine, ContainerData data) {
        super(ModMenus.SHRINE, id);
        checkContainerSize(shrine, ShrineBlockEntity.SIZE);
        checkContainerDataCount(data, ShrineBlockEntity.DATA_COUNT);
        this.shrine = shrine;
        this.data = data;
        shrine.startOpen(inventory.player);
        for (int i = 0; i < ShrineBlockEntity.SHARD_SLOTS; i++) {
            addSlot(new Socket(shrine, i, SHARD_X + (i % 8) * 18, SHARD_Y + (i / 8) * 18));
        }
        addSlot(new Socket(shrine, ShrineBlockEntity.MODIFIER_SLOT, CATALYST_X, CATALYST_Y));
        addStandardInventorySlots(inventory, 8, INV_Y);
        addDataSlots(data);
    }

    public int secondsLeft() { return data.get(ShrineBlockEntity.DATA_LEFT); }
    public int intervalSeconds() { return Math.max(1, data.get(ShrineBlockEntity.DATA_INTERVAL)); }
    public int state() { return data.get(ShrineBlockEntity.DATA_STATE); }
    public int delvers() { return data.get(ShrineBlockEntity.DATA_DELVERS); }

    public int shards() {
        int n = 0;
        for (int i = 0; i < ShrineBlockEntity.SHARD_SLOTS; i++) n += shrine.getItem(i).getCount();
        return n;
    }

    public ItemStack catalyst() { return shrine.getItem(ShrineBlockEntity.MODIFIER_SLOT); }

    @Override
    public boolean stillValid(Player player) { return shrine.stillValid(player); }

    @Override
    public void removed(Player player) {
        super.removed(player);
        shrine.stopOpen(player);
    }

    /** Shift-click moves shards into empty sockets one by one; catalysts into the catalyst socket. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        int own = ShrineBlockEntity.SIZE;
        if (index < own) {
            if (!moveItemStackTo(stack, own, slots.size(), true)) return ItemStack.EMPTY;
        } else if (stack.is(ModItems.DEEP_SHARD)) {
            while (!stack.isEmpty() && moveItemStackTo(stack, 0, ShrineBlockEntity.SHARD_SLOTS, false)) { }
        } else if (isCatalyst(stack)) {
            moveItemStackTo(stack, ShrineBlockEntity.MODIFIER_SLOT, own, false);
        } else {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return stack.getCount() == before.getCount() ? ItemStack.EMPTY : before;
    }

    public static boolean isCatalyst(ItemStack s) { return s.is(Items.GLOWSTONE_DUST) || s.is(Items.REDSTONE); }

    private static final class Socket extends Slot {
        Socket(Container c, int slot, int x, int y) { super(c, slot, x, y); }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return getContainerSlot() == ShrineBlockEntity.MODIFIER_SLOT ? isCatalyst(stack) : stack.is(ModItems.DEEP_SHARD);
        }

        @Override public int getMaxStackSize() { return 1; }
        @Override public int getMaxStackSize(ItemStack stack) { return 1; }
    }
}
