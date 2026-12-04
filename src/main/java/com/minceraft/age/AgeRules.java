package com.minceraft.age;

import com.minceraft.util.Msg;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** What each age forbids, and the checks that enforce it. */
public final class AgeRules {
    /** Redstone components that can't be placed before the Redstone Age. Power sources (levers, buttons, plates) still work on doors. */
    private static final Set<Block> REDSTONE_COMPONENTS = Set.of(
            Blocks.REDSTONE_WIRE, Blocks.REDSTONE_TORCH, Blocks.REDSTONE_WALL_TORCH, Blocks.REPEATER, Blocks.COMPARATOR,
            Blocks.OBSERVER, Blocks.PISTON, Blocks.STICKY_PISTON, Blocks.POWERED_RAIL, Blocks.DETECTOR_RAIL, Blocks.ACTIVATOR_RAIL,
            Blocks.DISPENSER, Blocks.DROPPER, Blocks.HOPPER, Blocks.CRAFTER);

    private static final Map<UUID, Long> LAST_HINT = new HashMap<>();

    private AgeRules() {}

    public static void init() {
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide() || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
            Age age = AgeManager.current();
            BlockState target = level.getBlockState(hit.getBlockPos());
            ItemStack held = player.getItemInHand(hand);

            if (!age.enchanting() && target.is(Blocks.ENCHANTING_TABLE)) {
                hint(sp, "age.locked.enchanting", Age.ENCHANTING);
                return InteractionResult.FAIL;
            }
            if (!age.dimensions() && target.is(Blocks.END_PORTAL_FRAME) && held.is(Items.ENDER_EYE)) {
                hint(sp, "age.locked.dimensions", Age.DIMENSIONAL);
                return InteractionResult.FAIL;
            }
            if (!age.redstone() && held.getItem() instanceof BlockItem bi && REDSTONE_COMPONENTS.contains(bi.getBlock())) {
                hint(sp, "age.locked.redstone", Age.REDSTONE);
                return InteractionResult.FAIL;
            }
            if (!age.redstone() && held.is(Items.REDSTONE)) {
                hint(sp, "age.locked.redstone", Age.REDSTONE);
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });
    }

    /** Diamond and netherite tools, weapons and armor are uncraftable until their age. Found gear works normally. */
    public static boolean isLockedResult(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Age age = AgeManager.current();
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        boolean gear = stack.has(DataComponents.TOOL) || stack.has(DataComponents.WEAPON) || stack.has(DataComponents.EQUIPPABLE);
        if (!gear) return false;
        if (path.startsWith("netherite_")) return !age.netheriteCrafting();
        if (path.startsWith("diamond_")) return !age.diamondCrafting();
        return false;
    }

    /**
     * The age a villager trade result needs, or null if it needs none. Diamond and netherite gear,
     * redstone components and enchanted gear (not books) wait for their ages.
     */
    public static Age requiredAgeForTrade(ItemStack stack) {
        if (stack.isEmpty()) return null;
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        boolean gear = stack.has(DataComponents.TOOL) || stack.has(DataComponents.WEAPON) || stack.has(DataComponents.EQUIPPABLE);
        if (gear && path.startsWith("netherite_")) return Age.NETHERITE;
        if (stack.isEnchanted() && !stack.is(Items.ENCHANTED_BOOK)) return Age.ENCHANTING;
        if (gear && path.startsWith("diamond_")) return Age.DIAMOND;
        if (stack.is(Items.REDSTONE) || (stack.getItem() instanceof BlockItem bi && REDSTONE_COMPONENTS.contains(bi.getBlock()))) return Age.REDSTONE;
        return null;
    }

    public static boolean isTradeLocked(ItemStack result) {
        Age need = requiredAgeForTrade(result);
        return need != null && !AgeManager.current().atLeast(need);
    }

    /** Before the Enchanting Age, enchantments can't be added with an anvil. */
    public static boolean blocksAnvilEnchanting(ItemStack addition) {
        if (AgeManager.current().enchanting() || addition.isEmpty()) return false;
        return addition.has(DataComponents.STORED_ENCHANTMENTS) || addition.isEnchanted();
    }

    /** Shows a short "locked until ..." message, at most once every 3 seconds. */
    public static void hint(ServerPlayer player, String key, Age unlockedBy) {
        long now = player.level().getGameTime();
        Long last = LAST_HINT.get(player.getUUID());
        if (last != null && now - last < 60) return;
        LAST_HINT.put(player.getUUID(), now);
        player.sendOverlayMessage(Msg.tr(key, AgeManager.name(unlockedBy)).withStyle(ChatFormatting.RED));
    }
}
