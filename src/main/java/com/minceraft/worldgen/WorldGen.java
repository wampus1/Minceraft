package com.minceraft.worldgen;

import com.minceraft.Minceraft;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.GenerationStep;

/** Registers the cave features (big rooms, shapes, links, the per-chunk pass) and adds them to every Overworld biome (except the deep dark, which keeps its cities). */
public final class WorldGen {
    public static final String[] SHAPES = {"lava_tube", "sinkhole", "honeycomb", "column_forest", "natural_bridge", "spiral_shaft",
            "cascades", "collapsed_cavern", "geode_chamber", "waterfall_cavern", "ribcage_cave"};

    private WorldGen() {}

    public static void init() {
        Registry.register(BuiltInRegistries.FEATURE_TYPE, id("cave_shape"), CaveShapeFeature.CODEC);
        Registry.register(BuiltInRegistries.FEATURE_TYPE, id("cave_pass"), CavePass.CODEC);
        Registry.register(BuiltInRegistries.FEATURE_TYPE, id("great_cavern"), GreatCavern.CODEC);
        Registry.register(BuiltInRegistries.FEATURE_TYPE, id("cave_link"), CaveLink.CODEC);
        var overworld = BiomeSelectors.foundInOverworld().and(BiomeSelectors.excludeByKey(Biomes.DEEP_DARK));
        // Big rooms first, then the set-piece shapes, then tunnels joining whatever is there.
        BiomeModifications.addFeature(overworld, GenerationStep.Decoration.LOCAL_MODIFICATIONS, placed("great_cavern"));
        for (String s : SHAPES) BiomeModifications.addFeature(overworld, GenerationStep.Decoration.LOCAL_MODIFICATIONS, placed(s));
        BiomeModifications.addFeature(overworld, GenerationStep.Decoration.LOCAL_MODIFICATIONS, placed("cave_link"));
        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.UNDERGROUND_DECORATION, placed("cave_pass"));
    }

    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, path); }

    private static ResourceKey<net.minecraft.world.level.levelgen.placement.PlacedFeature> placed(String name) {
        return ResourceKey.create(Registries.PLACED_FEATURE, id(name));
    }
}
