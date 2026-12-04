package com.minceraft.worldgen;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Joins two separate caves with a winding tunnel. Starts from cave air near the placement point,
 * looks for a different cave 16-36 blocks away (one it can't already reach), and digs toward it.
 * Restrictions keep systems from sprawling: links stay inside one {@link Links} region, and a
 * cave that is already huge (more than {@link #MAX_SYSTEM} air blocks reachable nearby) gets no
 * more links.
 */
public record CaveLink() implements Feature {
    public static final MapCodec<CaveLink> CODEC = MapCodec.unit(CaveLink::new);
    public static final int MAX_SYSTEM = 6000;

    @Override public MapCodec<CaveLink> codec() { return CODEC; }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
        Gen g = new Gen(level, random, origin);
        BlockPos a = g.nearestForeignAir(origin, 0, 12);
        if (a == null) return false;
        Set<Long> system = reach(g, a);
        if (system == null) return false; // already a big system
        List<BlockPos> candidates = new ArrayList<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = -36; x <= 36; x += 4) for (int y = -14; y <= 14; y += 3) for (int z = -36; z <= 36; z += 4) {
            double d2 = x * x + y * y * 2.0 + z * z;
            if (d2 < 16 * 16 || d2 > 36 * 36) continue;
            m.set(a.getX() + x, a.getY() + y, a.getZ() + z);
            if (!g.canWrite(m) || !g.underground(m) || system.contains(m.asLong()) || !level.getBlockState(m).isAir()) continue;
            int drop = 0;
            while (drop < 6 && level.getBlockState(m.below()).isAir()) { m.move(net.minecraft.core.Direction.DOWN); drop++; }
            if (g.solid(m.below()) && !system.contains(m.asLong())) candidates.add(m.immutable());
        }
        Collections.shuffle(candidates, new java.util.Random(random.nextLong()));
        int tries = 0;
        for (BlockPos b : candidates) {
            if (!Links.allowed(level.getSeed(), a, b)) continue;
            if (tries++ >= 4) break; // each check walks a whole cave: keep generation fast
            Set<Long> other = reach(g, b);
            if (other == null || !Collections.disjoint(other, system)) continue; // too big, or the same cave
            g.worm(a, b, 1.5 + random.nextDouble() * 0.9);
            g.settle();
            return true;
        }
        return false;
    }

    /** Air reachable from {@code start} inside our bounds, or null if it's more than {@link #MAX_SYSTEM}. */
    private static Set<Long> reach(Gen g, BlockPos start) {
        Set<Long> seen = new HashSet<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        q.add(start);
        seen.add(start.asLong());
        while (!q.isEmpty()) {
            BlockPos p = q.poll();
            if (seen.size() > MAX_SYSTEM) return null;
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (!g.canWrite(n) || seen.contains(n.asLong()) || !g.get(n).isAir()) continue;
                seen.add(n.asLong());
                q.add(n);
            }
        }
        return seen;
    }
}
