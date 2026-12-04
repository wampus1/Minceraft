package com.minceraft.worldgen;

import net.minecraft.core.BlockPos;

/**
 * Rules for joining caves together. The world is split into 112-block link regions; tunnels only
 * join caves inside one region, and a quarter of regions get no extra tunnels at all. Caves link
 * up far more often than in vanilla, but one cave system can't sprawl across the whole map.
 */
public final class Links {
    public static final int REGION = 112;
    public static final double LINKED_REGIONS = 0.75;

    private Links() {}

    public static boolean allowed(long seed, BlockPos a, BlockPos b) {
        int ax = Math.floorDiv(a.getX(), REGION), az = Math.floorDiv(a.getZ(), REGION);
        if (ax != Math.floorDiv(b.getX(), REGION) || az != Math.floorDiv(b.getZ(), REGION)) return false;
        return linked(seed, ax, az);
    }

    static boolean linked(long seed, int rx, int rz) {
        long h = seed ^ (rx * 0x9E3779B97F4A7C15L) ^ (rz * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 31; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 27;
        return (h >>> 11) / (double) (1L << 53) < LINKED_REGIONS;
    }
}
