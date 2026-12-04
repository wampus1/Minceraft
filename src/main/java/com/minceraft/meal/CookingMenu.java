package com.minceraft.meal;

import com.minceraft.registry.ModItems;
import com.minceraft.registry.ModMenus;
import com.minceraft.util.Msg;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Cooking Pot's screen (client: {@code CookingScreen}): a tray of foods, a tray of seasonings and a platter slot.
 * The screen works out live whether the mix will cook (the same {@link #problem} the server checks) and shows the
 * meal it would make; the Cook button is a menu-button click. The pot keeps nothing: inputs go back on close.
 */
public final class CookingMenu extends AbstractContainerMenu {
    public static final int[] FOOD = {0, 1, 2, 3, 4, 5};
    public static final int[] SEASON = {6, 7, 8, 9, 10, 11};
    public static final int PLATTER = 12, SIZE = 13, COOK = 0;
    /** Slot positions on the screen (item corners). */
    public static final int FOOD_X = 8, SEASON_X = 72, TRAY_Y = 19, PLATTER_X = 136, PLATTER_Y = 28, INV_X = 26, INV_Y = 94;

    private final SimpleContainer box = new SimpleContainer(SIZE);
    private final ServerPlayer player; // null on the client
    private final BlockPos pot;

    /** Client side. */
    public CookingMenu(int id, Inventory inv) { this(id, inv, null, BlockPos.ZERO); }

    public CookingMenu(int id, Inventory inv, ServerPlayer player, BlockPos pot) {
        super(ModMenus.COOKING_POT, id);
        this.player = player;
        this.pot = pot;
        for (int i = 0; i < 6; i++) addSlot(new Input(box, FOOD[i], FOOD_X + (i % 3) * 18, TRAY_Y + (i / 3) * 18));
        for (int i = 0; i < 6; i++) addSlot(new Input(box, SEASON[i], SEASON_X + (i % 3) * 18, TRAY_Y + (i / 3) * 18));
        addSlot(new Input(box, PLATTER, PLATTER_X, PLATTER_Y));
        addStandardInventorySlots(inv, INV_X, INV_Y);
    }

    /** Test access to the pot's slots. */
    public SimpleContainer box() { return box; }

    /** What each input slot takes. */
    public static boolean fits(int slot, ItemStack s) {
        if (slot == PLATTER) return s.is(ModItems.PLATTER);
        return slot < SEASON[0] ? Meals.isIngredient(s) : Meals.isSeasoning(s);
    }

    private static final class Input extends Slot {
        Input(Container c, int slot, int x, int y) { super(c, slot, x, y); }
        @Override public boolean mayPlace(ItemStack stack) { return fits(getContainerSlot(), stack); }
    }

    /** Why the pot's contents won't cook, or null if they will. Also fills {@code foods} with what's cooked. */
    public static String problem(Container box, List<Item> foods) {
        Set<Item> seen = new HashSet<>();
        for (int s : FOOD) {
            ItemStack st = box.getItem(s);
            if (st.isEmpty()) continue;
            if (!Meals.isIngredient(st)) return "not_food";
            Item food = Meals.cooked(st.getItem());
            if (!seen.add(food)) return "twice";
            foods.add(food);
        }
        if (foods.size() < Meals.MIN) return foods.isEmpty() ? "empty" : "few";
        int seasonings = 0;
        for (int s : SEASON) {
            ItemStack st = box.getItem(s);
            if (st.isEmpty()) continue;
            if (!Meals.isSeasoning(st)) return "not_seasoning";
            seasonings += st.getCount();
        }
        if (seasonings < foods.size()) return "seasoning";
        if (!box.getItem(PLATTER).is(ModItems.PLATTER)) return "platter";
        return null;
    }

    public String problem(List<Item> foods) { return problem(box, foods); }

    @Override
    public boolean clickMenuButton(Player who, int id) {
        if (id != COOK || player == null || who != player) return false;
        cook();
        return true;
    }

    private void cook() {
        List<Item> foods = new ArrayList<>();
        if (problem(foods) != null) { fizzle(); return; }
        for (int s : FOOD) if (!box.getItem(s).isEmpty()) box.getItem(s).shrink(1);
        int left = foods.size();
        for (int s : SEASON) {
            ItemStack st = box.getItem(s);
            int take = Math.min(left, st.getCount());
            st.shrink(take);
            left -= take;
        }
        box.getItem(PLATTER).shrink(1);
        box.setChanged();
        Msg.give(player, Meals.create(foods));
        ServerLevel level = (ServerLevel) player.level();
        level.playSound(null, pot, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.BLOCKS, 1f, 0.8f);
        level.playSound(null, pot, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, 1f, 1f);
        level.playSound(null, pot, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6f, 0.7f);
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, pot.getX() + 0.5, pot.getY() + 1, pot.getZ() + 0.5, 3, 0.15, 0.1, 0.15, 0.01);
        level.sendParticles(ParticleTypes.BUBBLE_POP, pot.getX() + 0.5, pot.getY() + 0.9, pot.getZ() + 0.5, 12, 0.2, 0.05, 0.2, 0.02);
    }

    /** The screen already greys the button out; this is for a stale click. The pot hisses and belches smoke. */
    private void fizzle() {
        ServerLevel level = (ServerLevel) player.level();
        level.playSound(null, pot, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.6f, 1.4f);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, pot.getX() + 0.5, pot.getY() + 1, pot.getZ() + 0.5, 5, 0.15, 0.1, 0.15, 0.01);
        com.minceraft.util.Fx.deny(player, net.minecraft.world.phys.Vec3.atCenterOf(pot).add(0, 0.6, 0));
    }

    /** Shift-click: foods to the food tray, seasonings to theirs, platters to the platter slot; pot slots back out. */
    @Override
    public ItemStack quickMoveStack(Player who, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        if (index < SIZE) {
            if (!moveItemStackTo(stack, SIZE, slots.size(), true)) return ItemStack.EMPTY;
        } else if (fits(PLATTER, stack)) {
            if (!moveItemStackTo(stack, PLATTER, PLATTER + 1, false)) return ItemStack.EMPTY;
        } else if (fits(FOOD[0], stack)) {
            if (!moveItemStackTo(stack, FOOD[0], FOOD[5] + 1, false)) return ItemStack.EMPTY;
        } else if (fits(SEASON[0], stack)) {
            if (!moveItemStackTo(stack, SEASON[0], SEASON[5] + 1, false)) return ItemStack.EMPTY;
        } else {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return before;
    }

    @Override
    public boolean stillValid(Player who) {
        return player == null || who.distanceToSqr(pot.getX() + 0.5, pot.getY() + 0.5, pot.getZ() + 0.5) <= 64;
    }

    @Override
    public void removed(Player who) {
        super.removed(who);
        if (player != null) clearContainer(who, box); // the server hands the inputs back
    }
}
