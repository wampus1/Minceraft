package com.minceraft.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Clears floating debris left by cave carving: small clumps of rock or cave decoration that touch
 * nothing but air. Carving from a neighbouring chunk can cut the stone away from around blocks
 * that were already decorated (mushroom blocks, rooted dirt) or leave thin slivers where two
 * shapes meet; this finds those and removes them.
 *
 * <p>A clump survives if it's bigger than {@link #MAX_FLOATER} blocks, has a block buried on all six
 * sides (a solid core means it's really part of the rock), touches water or lava,
 * reaches the edge of the area we may look at, or contains anything that isn't natural rock or
 * cave decoration (mineshaft wood, chests, spawners).
 */
public final class Settle {
    public static final int MAX_FLOATER = 48;

    private final WorldGenLevel level;
    private final BoundingBox bounds;
    private final Set<Long> anchored = new HashSet<>();
    private int removed;

    /** {@code bounds}: the area we may read and write (anything past it counts as solid ground). */
    public Settle(WorldGenLevel level, BoundingBox bounds) {
        this.level = level;
        this.bounds = bounds;
    }

    public int removed() { return removed; }

    /** Checks the clump containing {@code start} (if it's a block) and clears it if it floats. */
    public void check(BlockPos start) {
        long key = start.asLong();
        if (anchored.contains(key) || !bounds.isInside(start)) return;
        BlockState s0 = level.getBlockState(start);
        if (empty(s0) || fluid(s0)) return;
        List<BlockPos> clump = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start.immutable());
        seen.add(key);
        boolean anchor = false;
        BlockPos.MutableBlockPos n = new BlockPos.MutableBlockPos();
        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            clump.add(p);
            if (clump.size() > MAX_FLOATER || !removable(level.getBlockState(p))) { anchor = true; break; }
            int open = 0;
            for (Direction d : Direction.values()) {
                n.setWithOffset(p, d);
                long nk = n.asLong();
                if (seen.contains(nk)) continue;
                if (anchored.contains(nk) || !bounds.isInside(n)) { anchor = true; break; }
                BlockState s = level.getBlockState(n);
                if (fluid(s)) { anchor = true; break; }
                if (empty(s)) { open++; continue; }
                seen.add(nk);
                queue.add(n.immutable());
            }
            // Buried on all sides: we've reached solid rock, not a loose chunk. (Keeps big
            // floaters with a solid core, but makes the common case, a cave ceiling, cheap.)
            if (open == 0) anchor = true;
            if (anchor) break;
        }
        if (anchor) {
            // Everything we walked through is joined to solid ground: never check it again.
            anchored.addAll(seen);
            return;
        }
        for (BlockPos p : clump) {
            level.setBlock(p, Gen.AIR, Block.UPDATE_CLIENTS);
            removed++;
        }
    }

    /** Checks every block next to the given air positions. */
    public void around(Iterable<Long> air) {
        BlockPos.MutableBlockPos n = new BlockPos.MutableBlockPos();
        for (long l : air) {
            BlockPos p = BlockPos.of(l);
            for (Direction d : Direction.values()) check(n.setWithOffset(p, d));
        }
    }

    /** Checks every block in {@code box}, below {@code topY(x, z)}, that has air under it (every floater has one). */
    public void scan(BoundingBox box, java.util.function.IntBinaryOperator topY) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = box.minX(); x <= box.maxX(); x++) for (int z = box.minZ(); z <= box.maxZ(); z++) {
            int top = Math.min(box.maxY(), topY.applyAsInt(x, z));
            boolean airBelow = empty(level.getBlockState(m.set(x, box.minY(), z)));
            for (int y = box.minY() + 1; y <= top; y++) {
                boolean air = empty(level.getBlockState(m.set(x, y, z)));
                if (!air && airBelow) check(m);
                airBelow = air;
            }
        }
    }

    private static boolean empty(BlockState s) { return s.isAir(); }

    private static boolean fluid(BlockState s) { return !s.getFluidState().isEmpty(); }

    /** Natural rock and the cave decoration we place; anything else (structures) anchors its clump. */
    static boolean removable(BlockState s) {
        if (s.is(BlockTags.FEATURES_CANNOT_REPLACE)) return false;
        if (Gen.natural(s)) return true;
        return s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.RED_MUSHROOM_BLOCK) || s.is(Blocks.MUSHROOM_STEM) || s.is(Blocks.SHROOMLIGHT)
                || s.is(Blocks.BROWN_MUSHROOM) || s.is(Blocks.RED_MUSHROOM) || s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.MOSS_CARPET)
                || s.is(Blocks.MANGROVE_ROOTS) || s.is(Blocks.HANGING_ROOTS) || s.is(Blocks.BONE_BLOCK) || s.is(Blocks.BASALT)
                || s.is(Blocks.BLACKSTONE) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.AMETHYST_BLOCK) || s.is(Blocks.BUDDING_AMETHYST)
                || s.is(Blocks.AMETHYST_CLUSTER) || s.is(Blocks.LARGE_AMETHYST_BUD) || s.is(Blocks.MEDIUM_AMETHYST_BUD)
                || s.is(Blocks.SMALL_AMETHYST_BUD) || s.is(Blocks.SMALL_DRIPLEAF) || s.is(Blocks.GLOW_LICHEN)
                || s.is(Blocks.POINTED_DRIPSTONE) || s.is(Blocks.MOSSY_COBBLESTONE) || s.is(Blocks.OBSIDIAN);
    }
}
