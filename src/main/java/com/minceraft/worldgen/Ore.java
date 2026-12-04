package com.minceraft.worldgen;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Overworld ore lookups, safe to call from worldgen threads. */
public final class Ore {
    private static final Map<Block, Boolean> IS_ORE = new ConcurrentHashMap<>();
    private static final Map<Block, Block> STONE = new ConcurrentHashMap<>(), DEEP = new ConcurrentHashMap<>();

    private Ore() {}

    /** Vanilla overworld ores (stone and deepslate variants). */
    public static boolean isOre(BlockState s) {
        return IS_ORE.computeIfAbsent(s.getBlock(), b -> {
            Identifier id = BuiltInRegistries.BLOCK.getKey(b);
            return id.getNamespace().equals("minecraft") && id.getPath().endsWith("_ore") && !id.getPath().startsWith("nether_");
        });
    }

    public static boolean isDeepslate(Block b) { return BuiltInRegistries.BLOCK.getKey(b).getPath().startsWith("deepslate_"); }

    /** The same ore in a stone or deepslate host. */
    public static Block variant(Block ore, boolean deepslate) {
        return (deepslate ? DEEP : STONE).computeIfAbsent(ore, b -> {
            String base = BuiltInRegistries.BLOCK.getKey(b).getPath().replace("deepslate_", "");
            Identifier want = Identifier.withDefaultNamespace(deepslate ? "deepslate_" + base : base);
            return BuiltInRegistries.BLOCK.getOptional(want).orElse(b);
        });
    }

    /** What a buried ore is replaced with. */
    public static BlockState host(Block ore) {
        return (isDeepslate(ore) ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState();
    }
}
