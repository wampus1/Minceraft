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
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.OP_BLOCKS).register(out -> out.accept(STATUE));
    }
}
