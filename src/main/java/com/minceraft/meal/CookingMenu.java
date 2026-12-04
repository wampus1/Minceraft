package com.minceraft.meal;

import com.minceraft.registry.ModItems;
import com.minceraft.statue.Icons;
import com.minceraft.util.Msg;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Cooking Pot's screen (a vanilla 3-row chest, so no client code is needed):
 * top row foods, middle row seasonings, a platter slot, and a Cook button. Inputs go back to the player on close.
 */
public final class CookingMenu extends ChestMenu {
    public static final int[] FOOD = {0, 1, 2, 3, 4, 5};
    public static final int[] SEASON = {9, 10, 11, 12, 13, 14};
    public static final int PLATTER = 16, INFO = 7, COOK = 22;
    /** Test access to the pot's slots. */
    public SimpleContainer box() { return box; }

    private final SimpleContainer box;
    private final ServerPlayer player;
    private final BlockPos pot;
    /** The Cook button is showing why the last try failed (until the next click). */
    private boolean failed;

    public CookingMenu(int id, Inventory inv, ServerPlayer player, BlockPos pot) {
        this(id, inv, player, pot, new SimpleContainer(27));
    }

    private CookingMenu(int id, Inventory inv, ServerPlayer player, BlockPos pot, SimpleContainer box) {
        super(MenuType.GENERIC_9x3, id, inv, box, 3);
        this.box = box;
        this.player = player;
        this.pot = pot;
        drawButtons();
    }

    private static boolean isInput(int slot) {
        if (slot == PLATTER) return true;
        for (int i : FOOD) if (i == slot) return true;
        for (int i : SEASON) if (i == slot) return true;
        return false;
    }

    private void drawButtons() {
        ItemStack pane = Icons.filler();
        for (int i = 0; i < 27; i++) if (!isInput(i)) box.setItem(i, pane.copy());
        box.setItem(INFO, Icons.of(Items.PAPER, Msg.tr("pot.info.title").withStyle(ChatFormatting.GOLD),
                Msg.tr("pot.info.1"), Msg.tr("pot.info.2"), Msg.tr("pot.info.3")));
        box.setItem(COOK, Icons.of(Items.CAMPFIRE, Msg.tr("pot.cook").withStyle(ChatFormatting.GREEN)));
    }

    @Override
    public void clicked(int slotIndex, int button, ContainerInput input, Player who) {
        if (input == ContainerInput.PICKUP_ALL) { sendAllDataToRemote(); return; }
        if (failed) { failed = false; drawButtons(); }
        if (slotIndex >= 0 && slotIndex < 27 && !isInput(slotIndex)) {
            if (slotIndex == COOK && input == ContainerInput.PICKUP) cook();
            sendAllDataToRemote();
            return;
        }
        super.clicked(slotIndex, button, input, who);
    }

    @Override
    public ItemStack quickMoveStack(Player who, int slotIndex) {
        if (slotIndex < 27) return super.quickMoveStack(who, slotIndex); // input slot -> player inventory
        return ItemStack.EMPTY;
    }

    /** Why the pot's contents won't cook, or null if they will. Also fills {@code foods} with what's cooked. */
    public String problem(List<Item> foods) {
        Set<Item> seen = new HashSet<>();
        for (int s : FOOD) {
            ItemStack st = box.getItem(s);
            if (st.isEmpty()) continue;
            if (!Meals.isIngredient(st)) return "not_food";
            Item food = Meals.cooked(st.getItem());
            if (!seen.add(food)) return "twice";
            foods.add(food);
        }
        if (foods.size() < Meals.MIN) return "few";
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

    private void cook() {
        List<Item> foods = new ArrayList<>();
        String why = problem(foods);
        if (why != null) { fizzle(why, foods.size()); return; }

        for (int s : FOOD) if (!box.getItem(s).isEmpty()) box.getItem(s).shrink(1);
        int left = foods.size();
        for (int s : SEASON) {
            ItemStack st = box.getItem(s);
            int take = Math.min(left, st.getCount());
            st.shrink(take);
            left -= take;
        }
        box.getItem(PLATTER).shrink(1);
        Msg.give(player, Meals.create(foods));
        ServerLevel level = (ServerLevel) player.level();
        level.playSound(null, pot, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.BLOCKS, 1f, 0.8f);
        level.playSound(null, pot, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, 1f, 1f);
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, pot.getX() + 0.5, pot.getY() + 1, pot.getZ() + 0.5, 3, 0.15, 0.1, 0.15, 0.01);
    }

    /** The mix is wrong: the pot hisses and belches smoke. Players work out recipes by trying. */
    private void fizzle(String why, int foods) {
        // the Cook button turns to a barrier naming what's wrong, until the next click
        box.setItem(COOK, Icons.of(Items.BARRIER, Msg.tr("pot.why." + why, Math.max(Meals.MIN, foods)).withStyle(ChatFormatting.RED)));
        failed = true;
        ServerLevel level = (ServerLevel) player.level();
        level.playSound(null, pot, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.6f, 1.4f);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, pot.getX() + 0.5, pot.getY() + 1, pot.getZ() + 0.5, 5, 0.15, 0.1, 0.15, 0.01);
        com.minceraft.util.Fx.deny(player, net.minecraft.world.phys.Vec3.atCenterOf(pot).add(0, 0.6, 0));
    }

    @Override
    public boolean stillValid(Player who) {
        return who.distanceToSqr(pot.getX() + 0.5, pot.getY() + 0.5, pot.getZ() + 0.5) <= 64;
    }

    @Override
    public void removed(Player who) {
        super.removed(who);
        if (who instanceof ServerPlayer sp) {
            for (int i = 0; i < 27; i++) {
                if (isInput(i) && !box.getItem(i).isEmpty()) Msg.give(sp, box.getItem(i));
                box.setItem(i, ItemStack.EMPTY);
            }
        }
    }
}
