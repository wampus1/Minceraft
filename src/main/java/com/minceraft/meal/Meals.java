package com.minceraft.meal;

import com.minceraft.registry.ModItems;
import com.minceraft.util.Msg;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Meals: 3-6 different foods cooked in a Cooking Pot with one seasoning per food and a platter.
 * Each food in a meal gives its own long, gentle effect when that part is eaten.
 */
public final class Meals {
    public static final int MIN = 3, MAX = 6;

    public record Effect(Holder<MobEffect> effect, int minutes) {
        public MobEffectInstance instance() { return new MobEffectInstance(effect, minutes * 60 * 20, 0, true, true, true); }
    }

    public static final Map<Item, Effect> INGREDIENTS = new LinkedHashMap<>();
    static {
        INGREDIENTS.put(Items.COOKED_BEEF, new Effect(MobEffects.STRENGTH, 30));
        INGREDIENTS.put(Items.COOKED_PORKCHOP, new Effect(MobEffects.ABSORPTION, 30));
        INGREDIENTS.put(Items.COOKED_MUTTON, new Effect(MobEffects.RESISTANCE, 30));
        INGREDIENTS.put(Items.COOKED_CHICKEN, new Effect(MobEffects.SPEED, 60));
        INGREDIENTS.put(Items.COOKED_RABBIT, new Effect(MobEffects.JUMP_BOOST, 60));
        INGREDIENTS.put(Items.COOKED_COD, new Effect(MobEffects.WATER_BREATHING, 120));
        INGREDIENTS.put(Items.COOKED_SALMON, new Effect(MobEffects.DOLPHINS_GRACE, 60));
        INGREDIENTS.put(Items.BAKED_POTATO, new Effect(MobEffects.HASTE, 60));
        INGREDIENTS.put(Items.BREAD, new Effect(MobEffects.HEALTH_BOOST, 60));
        INGREDIENTS.put(Items.PUMPKIN_PIE, new Effect(MobEffects.HEALTH_BOOST, 120));
        INGREDIENTS.put(Items.GOLDEN_CARROT, new Effect(MobEffects.NIGHT_VISION, 180));
        INGREDIENTS.put(Items.CARROT, new Effect(MobEffects.LUCK, 60));
        INGREDIENTS.put(Items.APPLE, new Effect(MobEffects.LUCK, 180));
        INGREDIENTS.put(Items.BEETROOT, new Effect(MobEffects.FIRE_RESISTANCE, 30));
        INGREDIENTS.put(Items.MELON_SLICE, new Effect(MobEffects.SLOW_FALLING, 30));
        INGREDIENTS.put(Items.SWEET_BERRIES, new Effect(MobEffects.SPEED, 30));
        INGREDIENTS.put(Items.GLOW_BERRIES, new Effect(MobEffects.NIGHT_VISION, 60));
        INGREDIENTS.put(Items.COOKIE, new Effect(MobEffects.HASTE, 30));
        INGREDIENTS.put(Items.DRIED_KELP, new Effect(MobEffects.WATER_BREATHING, 60));
        INGREDIENTS.put(Items.CHORUS_FRUIT, new Effect(MobEffects.SLOW_FALLING, 60));
    }

    public static final Set<Item> SEASONINGS = Set.of(Items.SUGAR, Items.COCOA_BEANS, Items.BROWN_MUSHROOM,
            Items.RED_MUSHROOM, Items.KELP, Items.NETHER_WART);

    private Meals() {}

    /** Raw foods go in as their cooked selves: it's a pot over a fire. */
    public static final Map<Item, Item> RAW = Map.of(Items.BEEF, Items.COOKED_BEEF, Items.PORKCHOP, Items.COOKED_PORKCHOP,
            Items.MUTTON, Items.COOKED_MUTTON, Items.CHICKEN, Items.COOKED_CHICKEN, Items.RABBIT, Items.COOKED_RABBIT,
            Items.COD, Items.COOKED_COD, Items.SALMON, Items.COOKED_SALMON, Items.POTATO, Items.BAKED_POTATO);

    public static Item cooked(Item i) { return RAW.getOrDefault(i, i); }

    public static boolean isIngredient(ItemStack s) { return INGREDIENTS.containsKey(cooked(s.getItem())); }
    public static boolean isSeasoning(ItemStack s) { return SEASONINGS.contains(s.getItem()); }

    public static ItemStack create(List<Item> foods) {
        ItemStack meal = new ItemStack(ModItems.MEAL);
        write(meal, foods);
        return meal;
    }

    public static void write(ItemStack meal, List<Item> foods) {
        List<String> ids = new ArrayList<>();
        for (Item i : foods) ids.add(BuiltInRegistries.ITEM.getKey(i).toString());
        CompoundTag tag = new CompoundTag();
        tag.putString("meal", String.join(",", ids));
        meal.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        List<Component> lore = new ArrayList<>();
        for (Item i : foods) {
            Effect e = INGREDIENTS.get(i);
            Component name = i.getName(new ItemStack(i));
            lore.add(e == null ? name.copy().withStyle(ChatFormatting.GRAY) : Msg.tr("meal.lore_line", name,
                    Component.translatable(e.effect().value().getDescriptionId()), e.minutes())
                    .withStyle(s -> s.withColor(ChatFormatting.GRAY).withItalic(false)));
        }
        meal.set(DataComponents.LORE, new ItemLore(lore));
    }

    public static List<Item> read(ItemStack meal) {
        CustomData data = meal.get(DataComponents.CUSTOM_DATA);
        return parse(data == null ? "" : data.copyTag().getStringOr("meal", ""));
    }

    public static List<Item> parse(String s) {
        List<Item> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        for (String id : s.split(",")) {
            Identifier rl = Identifier.tryParse(id);
            if (rl == null) continue;
            Item i = BuiltInRegistries.ITEM.getValue(rl);
            if (i != Items.AIR) out.add(i);
        }
        return out;
    }

    public static String join(List<Item> foods) {
        List<String> ids = new ArrayList<>();
        for (Item i : foods) ids.add(BuiltInRegistries.ITEM.getKey(i).toString());
        return String.join(",", ids);
    }
}
