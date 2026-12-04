package com.minceraft.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The only way cave generation places still water or lava. Instead of painting fluid into a
 * pre-made shape, it floods the real basin: every air block connected to the seed at or below a
 * flat surface level. If that basin leaks (it runs out of the allowed area, opens into a drop, or
 * is too big) nothing is placed, so there is never a wall of water standing against air.
 */
public final class Pools {
    private Pools() {}

    /** The air blocks that would fill, or null if the basin leaks or exceeds {@code maxCells}. */
    public static List<BlockPos> basin(WorldGenLevel level, BoundingBox bounds, BlockPos seed, int surfaceY, BlockState fluid, int maxCells) {
        return basin(level, bounds, seed, surfaceY, fluid, maxCells, new HashSet<>());
    }

    /** As above; every air block looked at is added to {@code seen}, even when the basin leaks. */
    public static List<BlockPos> basin(WorldGenLevel level, BoundingBox bounds, BlockPos seed, int surfaceY, BlockState fluid, int maxCells, Set<Long> seen) {
        if (seed.getY() > surfaceY || !bounds.isInside(seed) || !level.getBlockState(seed).isAir()) return null;
        List<BlockPos> cells = new ArrayList<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(seed.immutable());
        seen.add(seed.asLong());
        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            cells.add(p);
            if (cells.size() > maxCells) return null;
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (d == Direction.UP && n.getY() > surfaceY) continue; // open surface is fine
                if (seen.contains(n.asLong())) continue;
                BlockState s = level.getBlockState(n);
                if (s.isAir()) {
                    if (!bounds.isInside(n)) return null; // runs out of the area we can see
                    seen.add(n.asLong());
                    queue.add(n);
                } else if (!s.getFluidState().isEmpty()) {
                    if (!s.getFluidState().is(fluid.getFluidState().getType())) return null; // water against lava
                } else if (!s.isSolid()) {
                    return null; // plants, vines: fluid would wash through them
                }
            }
        }
        return cells;
    }

    /** Fills the basin around {@code seed} up to {@code surfaceY}. Returns blocks placed (0 if it would leak). */
    public static int fill(WorldGenLevel level, BoundingBox bounds, BlockPos seed, int surfaceY, BlockState fluid, int maxCells) {
        List<BlockPos> cells = basin(level, bounds, seed, surfaceY, fluid, maxCells);
        if (cells == null) return 0;
        for (BlockPos p : cells) level.setBlock(p, fluid, Block.UPDATE_CLIENTS);
        return cells.size();
    }

    /** Lowest air block straight down from {@code p} (within {@code depth}), or null if there's none. */
    public static BlockPos floorBelow(WorldGenLevel level, BlockPos p, int depth) {
        BlockPos.MutableBlockPos m = p.mutable();
        if (!level.getBlockState(m).isAir()) return null;
        for (int i = 0; i < depth && level.getBlockState(m.move(Direction.DOWN)).isAir(); i++) { }
        return level.getBlockState(m).isAir() ? null : m.above().immutable();
    }

    /** True if no still fluid block touches air from the side or below anywhere in {@code box} (tests). */
    public static String leakIn(WorldGenLevel level, BoundingBox box) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(), n = new BlockPos.MutableBlockPos();
        for (int x = box.minX(); x <= box.maxX(); x++) for (int y = box.minY(); y <= box.maxY(); y++) for (int z = box.minZ(); z <= box.maxZ(); z++) {
            BlockState s = level.getBlockState(m.set(x, y, z));
            if (s.getFluidState().isEmpty() || !s.getFluidState().isSource()) continue;
            boolean joined = false; // springs (a lone source set in a wall) are meant to flow
            for (Direction d : Direction.values()) joined |= !level.getBlockState(n.setWithOffset(m, d)).getFluidState().isEmpty();
            if (!joined) continue;
            for (Direction d : Direction.values()) {
                if (d == Direction.UP) continue;
                if (level.getBlockState(n.setWithOffset(m, d)).isAir()) return m.toShortString() + " -> " + d;
            }
        }
        return null;
    }
}
