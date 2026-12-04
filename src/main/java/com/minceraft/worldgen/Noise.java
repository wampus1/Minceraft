package com.minceraft.worldgen;

import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

import java.util.concurrent.ConcurrentHashMap;

/** Per-world-seed simplex noise for organic cave walls. Thread-safe: chunks generate in parallel. */
final class Noise {
    private static final ConcurrentHashMap<Long, SimplexNoise> BY_SEED = new ConcurrentHashMap<>();

    private Noise() {}

    static SimplexNoise of(long seed) {
        if (BY_SEED.size() > 8) BY_SEED.clear();
        return BY_SEED.computeIfAbsent(seed, s -> new SimplexNoise(new LegacyRandomSource(s ^ 0x5EED_CA7EL)));
    }
}
