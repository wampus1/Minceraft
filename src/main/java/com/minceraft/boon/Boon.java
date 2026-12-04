package com.minceraft.boon;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.Locale;

/** Boons granted by a Delver's Shrine. Each has three levels; {@link #values} holds the per-level numbers. */
public enum Boon {
    STEADY_HANDS(Items.FEATHER, 0.15, 0.25, 0.35),
    GREED(Items.GOLD_NUGGET, 1.5, 2.0, 2.5),
    LANTERN_BEARER(Items.LANTERN, 8, 11, 14),
    SECOND_WIND(Items.TOTEM_OF_UNDYING, 2, 3, 4),
    PROSPECTOR(Items.SPYGLASS, 8, 12, 16),
    BULWARK(Items.SHIELD, 1, 2, 3),
    STONESKIN(Items.COBBLESTONE, 2, 4, 6),
    KEEN_EARS(Items.SCULK_SENSOR, 3, 6, 9),
    TOUGH_HIDE(Items.RABBIT_HIDE, 0.10, 0.15, 0.20),
    FLEET(Items.SUGAR, 0.05, 0.10, 0.15),
    SURE_GRIP(Items.IRON_PICKAXE, 0.10, 0.20, 0.30),
    IRON_STOMACH(Items.COOKED_BEEF, 0.15, 0.30, 0.45),
    SEASONED(Items.EXPERIENCE_BOTTLE, 0.25, 0.50, 0.75),
    DEEP_LUNGS(Items.NAUTILUS_SHELL, 10, 20, 30),
    BRACING(Items.SCAFFOLDING, 0.25, 0.40, 0.55);

    public static final int MAX_LEVEL = 3;

    public final Item icon;
    private final double[] values;

    Boon(Item icon, double... values) { this.icon = icon; this.values = values; }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    /** The number for {@code level} (1-3); 0 for level 0. */
    public double value(int level) { return level <= 0 ? 0 : values[Math.min(level, MAX_LEVEL) - 1]; }

    public static Boon byId(String id) {
        for (Boon b : values()) if (b.id().equals(id)) return b;
        return null;
    }

    public static String roman(int level) { return switch (level) { case 1 -> "I"; case 2 -> "II"; case 3 -> "III"; default -> ""; }; }
}
