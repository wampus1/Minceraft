package com.minceraft.registry;

import com.minceraft.Minceraft;
import com.minceraft.hearts.HeartTokenItem;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;

import java.util.function.Function;

public final class ModItems {
    public static final Item HEART_TOKEN = register("heart_token", HeartTokenItem::new,
            new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    public static final Item STATUE = registerBlock(ModBlocks.STATUE, new Item.Properties().rarity(Rarity.EPIC));
    /** Dropped by Elder Guardians; needed to leave the Iron Age. */
    public static final Item ELDER_EYE = register("elder_eye", Item::new, new Item.Properties().rarity(Rarity.RARE).fireResistant());
    /** Dropped by the Warden; needed to leave the Redstone Age. */
    public static final Item WARDEN_CATALYST = register("warden_catalyst", Item::new, new Item.Properties().rarity(Rarity.EPIC).fireResistant());
    /** Dropped by the boss vault's Wither; needed to leave the Diamond Age. */
    public static final Item BOSS_CORE = register("boss_core", Item::new, new Item.Properties().rarity(Rarity.EPIC).fireResistant());
    /** Opens a trial chamber's boss vault. */
    public static final Item BOSS_KEY = register("boss_key", Item::new, new Item.Properties().rarity(Rarity.RARE));

    public static final java.util.Map<com.minceraft.survival.Durability.Tier, Item> REPAIR_KITS = new java.util.EnumMap<>(com.minceraft.survival.Durability.Tier.class);
    static {
        for (var tier : com.minceraft.survival.Durability.Tier.values()) {
            REPAIR_KITS.put(tier, register(tier.name().toLowerCase(java.util.Locale.ROOT) + "_repair_kit",
                    p -> new com.minceraft.survival.RepairKitItem(tier, p), new Item.Properties().stacksTo(16)
                            .rarity(tier == com.minceraft.survival.Durability.Tier.NETHERITE ? Rarity.RARE : Rarity.COMMON)));
        }
    }
    /** Earned by clearing disturbance waves; fuels the Delver's Shrine. */
    public static final Item DEEP_SHARD = register("deep_shard", Item::new, new Item.Properties().rarity(Rarity.UNCOMMON));
    public static final Item PLATTER = register("platter", Item::new, new Item.Properties().stacksTo(16));
    public static final Item COOKING_POT = registerBlock(ModBlocks.COOKING_POT, new Item.Properties());
    public static final Item MEAL = registerBlock(ModBlocks.MEAL, new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    public static final Item CLOUD_BLOCK = registerBlock(ModBlocks.CLOUD_BLOCK, new Item.Properties());
    public static final Item CLOUD_BOOTS = register("cloud_boots", Item::new, new Item.Properties()
            .humanoidArmor(com.minceraft.cloud.CloudArmor.MATERIAL, net.minecraft.world.item.equipment.ArmorType.BOOTS).rarity(Rarity.RARE));

    public static final Item DELVERS_SHRINE = registerBlock(ModBlocks.SHRINE, new Item.Properties().rarity(Rarity.RARE));

    public static final Item BOSS_VAULT_GATE = registerBlock(ModBlocks.BOSS_VAULT_GATE, new Item.Properties().rarity(Rarity.EPIC));

    private ModItems() {}

    private static ResourceKey<Item> key(String name) {
        return ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, name));
    }

    private static Item register(String name, Function<Item.Properties, Item> factory, Item.Properties props) {
        ResourceKey<Item> key = key(name);
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.setId(key)));
    }

    private static Item registerBlock(Block block, Item.Properties props) {
        ResourceKey<Item> key = key(BuiltInRegistries.BLOCK.getKey(block).getPath());
        BlockItem item = new BlockItem(block, props.setId(key).useBlockDescriptionPrefix());
        item.registerBlocks(Item.BY_BLOCK, item);
        return Registry.register(BuiltInRegistries.ITEM, key, item);
    }

    public static void init() {
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.OP_BLOCKS).register(out -> { out.accept(STATUE); out.accept(BOSS_VAULT_GATE); });
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(out -> {
            out.accept(ELDER_EYE);
            out.accept(WARDEN_CATALYST);
            out.accept(BOSS_CORE);
            out.accept(BOSS_KEY);
            REPAIR_KITS.values().forEach(out::accept);
            out.accept(PLATTER);
            out.accept(DEEP_SHARD);
        });
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(out -> { out.accept(COOKING_POT); out.accept(DELVERS_SHRINE); });
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(out -> out.accept(CLOUD_BLOCK));
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(out -> out.accept(CLOUD_BOOTS));
    }
}
