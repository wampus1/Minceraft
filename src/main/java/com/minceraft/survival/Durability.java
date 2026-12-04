package com.minceraft.survival;

import com.minceraft.data.MinceraftState;
import com.minceraft.data.PlayerRecord;
import com.minceraft.registry.ModItems;
import com.minceraft.util.Msg;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Gear doesn't wear from use. Instead every death costs each damageable item one "point". Items have
 * 1-5 points by tier; at 0 they're broken (no stats, can't be used) until fixed with a repair kit at an anvil.
 * Points are shown with the vanilla durability bar: damage = maxDamage * lost / points.
 */
public final class Durability {
    /** No wear if the last wearing death was less than 20 minutes ago. */
    public static final long GRACE_TICKS = 20 * 60 * 20;

    public enum Tier {
        WOOD(1), STONE(2), COPPER(2), GOLD(2), IRON(3), DIAMOND(4), NETHERITE(5);
        public final int points;
        Tier(int points) { this.points = points; }
        public Item kit() { return ModItems.REPAIR_KITS.get(this); }
    }

    private Durability() {}

    public static Tier tier(ItemStack stack) {
        String p = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        if (p.startsWith("netherite_")) return Tier.NETHERITE;
        if (p.startsWith("diamond_") || p.equals("elytra") || p.equals("trident") || p.equals("mace")) return Tier.DIAMOND;
        if (p.startsWith("iron_") || p.startsWith("chainmail_") || p.equals("shears") || p.equals("flint_and_steel")
                || p.equals("shield") || p.equals("crossbow") || p.equals("turtle_helmet")) return Tier.IRON;
        if (p.startsWith("golden_")) return Tier.GOLD;
        if (p.startsWith("copper_") || p.equals("brush")) return Tier.COPPER;
        if (p.startsWith("stone_")) return Tier.STONE;
        if (p.startsWith("wooden_") || p.startsWith("leather_") || p.equals("bow") || p.equals("fishing_rod")
                || p.endsWith("_on_a_stick")) return Tier.WOOD;
        return Tier.IRON;
    }

    public static int pointsLeft(ItemStack stack) {
        if (!stack.isDamageableItem()) return 0;
        int total = tier(stack).points;
        int lost = Math.round((float) stack.getDamageValue() * total / stack.getMaxDamage());
        return Math.max(0, total - lost);
    }

    public static void setPointsLeft(ItemStack stack, int left) {
        int total = tier(stack).points;
        left = Math.max(0, Math.min(total, left));
        int lost = total - left;
        stack.setDamageValue(left == 0 ? stack.getMaxDamage() : (int) Math.ceil((double) stack.getMaxDamage() * lost / total));
    }

    /** True when the item has no points left: it keeps its enchantments but does nothing until repaired. */
    public static boolean isBroken(ItemStack stack) {
        return stack.isDamageableItem() && stack.getDamageValue() >= stack.getMaxDamage();
    }

    /** Called when a player dies. Returns how many items wore down. */
    public static int onDeath(ServerPlayer player) {
        PlayerRecord rec = MinceraftState.get(player.level().getServer()).player(player);
        long now = player.level().getServer().overworld().getGameTime();
        if (rec.lastWearDeath > 0 && now - rec.lastWearDeath < GRACE_TICKS && now >= rec.lastWearDeath) {
            return 0;
        }
        rec.lastWearDeath = now;
        MinceraftState.get(player.level().getServer()).setDirty();
        int worn = 0, broke = 0;
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isDamageableItem() || isBroken(s)) continue;
            int left = pointsLeft(s) - 1;
            setPointsLeft(s, left);
            worn++;
            if (left <= 0) broke++;
        }
        // Gear grinding down: a scrape for the wear, a snap for each item that gave out.
        if (worn > 0) com.minceraft.util.Fx.hear(player, net.minecraft.sounds.SoundEvents.GRINDSTONE_USE, 0.8f, 0.7f);
        for (int i = 0; i < Math.min(3, broke); i++)
            com.minceraft.util.Fx.hear(player, net.minecraft.sounds.SoundEvents.ITEM_BREAK, player.getEyePosition(), 0.8f, 0.8f + i * 0.1f);
        return worn;
    }

    /** The anvil result when repairing {@code item} with {@code kit}, or empty if the kit doesn't fit. */
    public static ItemStack repaired(ItemStack item, ItemStack kit) {
        if (item.isEmpty() || !item.isDamageableItem() || item.getDamageValue() == 0) return ItemStack.EMPTY;
        if (!kit.is(tier(item).kit())) return ItemStack.EMPTY;
        ItemStack out = item.copy();
        out.setDamageValue(0);
        return out;
    }
}
