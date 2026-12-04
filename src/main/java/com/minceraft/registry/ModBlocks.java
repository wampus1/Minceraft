package com.minceraft.registry;

import com.minceraft.Minceraft;
import com.minceraft.statue.StatueBlock;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.function.Function;

public final class ModBlocks {
    /** Unbreakable in survival; placed by operators at spawn. */
    public static final Block STATUE = register("statue", StatueBlock::new, BlockBehaviour.Properties.of()
            .mapColor(MapColor.STONE).strength(-1.0f, 3600000.0f).sound(SoundType.STONE).noOcclusion().lightLevel(s -> 6));

    private ModBlocks() {}

    private static Block register(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties props) {
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, name));
        return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(props.setId(key)));
    }

    public static void init() {}
}
