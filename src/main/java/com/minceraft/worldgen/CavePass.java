package com.minceraft.worldgen;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntBinaryOperator;

/**
 * Runs once per chunk after ores and structures:
 * <ol>
 *     <li><b>Ore redistribution</b>: 60% of ore that touches no air/water/lava turns back into stone, and every ore type
 *     gets a fifth as many extra blocks again on cave walls, floors and ceilings (in small clusters, at the same depths it
 *     already generated at). Ore you can see from a cave is about 1.2x; ore you'd have to strip-mine for is rare.</li>
 *     <li><b>Cave zones</b>: large themed regions (Root Tangles, Flooded Grottos, Fossil Hollows, Fungal Depths, Magma
 *     Tubes, Crystal Caverns) that redecorate cave surfaces in their depth band. Lush caves, dripstone caves and the
 *     deep dark are left alone.</li>
 * </ol>
 */
public record CavePass() implements Feature {
    public static final MapCodec<CavePass> CODEC = MapCodec.unit(CavePass::new);
    public static final double BURIED_REMOVAL = 0.6;
    /** Extra exposed ore, as a fraction of what's already exposed: 0.2 makes visible ore 1.2x. */
    public static final double EXTRA_EXPOSED = 0.2;

    @Override public MapCodec<CavePass> codec() { return CODEC; }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
        int x0 = origin.getX() & ~15, z0 = origin.getZ() & ~15;
        BoundingBox box = new BoundingBox(x0, level.getMinY() + 1, z0, x0 + 15, level.getMaxY() - 1, z0 + 15);
        ChunkAccess chunk = level.getChunk(x0 >> 4, z0 >> 4);
        IntBinaryOperator surface = (x, z) -> chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x & 15, z & 15);
        redistributeOres(level, random, box, surface);
        // Clear debris floating in this chunk's caves before decorating them.
        settleChunk(level, box, surface);
        decorateZones(level, random, box, surface, null);
        return true;
    }

    /** Removes floaters in {@code box}; clumps may be traced into the neighbouring chunks. Returns blocks removed. */
    public static int settleChunk(WorldGenLevel level, BoundingBox box, IntBinaryOperator surface) {
        BoundingBox around = new BoundingBox(box.minX() - 16, level.getMinY() + 5, box.minZ() - 16, box.maxX() + 16, level.getMaxY() - 1, box.maxZ() + 16);
        Settle s = new Settle(level, around);
        s.scan(new BoundingBox(box.minX(), level.getMinY() + 6, box.minZ(), box.maxX(), box.maxY(), box.maxZ()), (x, z) -> surface.applyAsInt(x, z) - 6);
        return s.removed();
    }

    private static boolean exposed(WorldGenLevel level, BlockPos p) {
        BlockPos.MutableBlockPos n = new BlockPos.MutableBlockPos();
        for (Direction d : Direction.values()) {
            BlockState s = level.getBlockState(n.setWithOffset(p, d));
            if (s.isAir() || !s.getFluidState().isEmpty()) return true;
        }
        return false;
    }

    private static boolean hostRock(BlockState s) {
        return s.is(Blocks.STONE) || s.is(Blocks.DEEPSLATE) || s.is(Blocks.TUFF) || s.is(Blocks.GRANITE) || s.is(Blocks.DIORITE) || s.is(Blocks.ANDESITE);
    }

    // ------------------------------------------------------------------ ores

    /** @return {removed, added} */
    public static int[] redistributeOres(WorldGenLevel level, RandomSource random, BoundingBox box, IntBinaryOperator surface) {
        Map<Block, List<Integer>> exposedYs = new HashMap<>();
        Map<Integer, List<BlockPos>> wallsByBand = new HashMap<>();
        int removed = 0, added = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = box.minX(); x <= box.maxX(); x++) for (int z = box.minZ(); z <= box.maxZ(); z++) {
            int top = Math.min(box.maxY(), surface.applyAsInt(x, z) - 4);
            for (int y = box.minY(); y <= top; y++) {
                m.set(x, y, z);
                if (sectionSkippable(level, m)) { y |= 15; continue; }
                BlockState s = level.getBlockState(m);
                if (Ore.isOre(s)) {
                    if (exposed(level, m)) exposedYs.computeIfAbsent(s.getBlock(), b -> new ArrayList<>()).add(y);
                    else if (random.nextDouble() < BURIED_REMOVAL) { level.setBlock(m, Ore.host(s.getBlock()), Block.UPDATE_CLIENTS); removed++; }
                } else if (hostRock(s) && exposed(level, m)) {
                    wallsByBand.computeIfAbsent(y >> 3, k -> new ArrayList<>()).add(m.immutable());
                }
            }
        }
        // a fifth as many exposed blocks again (1.2x the ore you can see), in clusters of 2-4 at depths this ore already appears at
        for (Map.Entry<Block, List<Integer>> e : exposedYs.entrySet()) {
            List<Integer> ys = e.getValue();
            int budget = (int) Math.round(ys.size() * EXTRA_EXPOSED);
            if (budget == 0 && random.nextDouble() < ys.size() * EXTRA_EXPOSED) budget = 1;
            int tries = budget * 4;
            while (budget > 0 && tries-- > 0) {
                int y = ys.get(random.nextInt(ys.size())) + random.nextInt(9) - 4;
                List<BlockPos> walls = wallsByBand.get(y >> 3);
                if (walls == null || walls.isEmpty()) continue;
                BlockPos start = walls.get(random.nextInt(walls.size()));
                int size = Math.min(budget, 2 + random.nextInt(3));
                BlockPos p = start;
                for (int i = 0; i < size; i++) {
                    BlockState host = level.getBlockState(p);
                    if (!hostRock(host)) break;
                    level.setBlock(p, Ore.variant(e.getKey(), host.is(Blocks.DEEPSLATE) || host.is(Blocks.TUFF)).defaultBlockState(), Block.UPDATE_CLIENTS);
                    budget--; added++;
                    BlockPos next = null;
                    for (int k = 0; k < 6 && next == null; k++) {
                        BlockPos c = p.relative(Direction.values()[random.nextInt(6)]);
                        if (box.isInside(c) && hostRock(level.getBlockState(c))) next = c;
                    }
                    if (next == null) break;
                    p = next;
                }
            }
        }
        return new int[]{removed, added};
    }

    /** Whole section is air (nothing to do) - lets the scan skip empty sky/caves fast. */
    private static boolean sectionSkippable(WorldGenLevel level, BlockPos p) {
        if ((p.getY() & 15) != 0 && p.getY() != level.getMinY() + 1) return false;
        ChunkAccess c = level.getChunk(p.getX() >> 4, p.getZ() >> 4);
        int idx = c.getSectionIndex(p.getY());
        if (idx < 0 || idx >= c.getSectionsCount()) return true;
        LevelChunkSection sec = c.getSection(idx);
        return sec.hasOnlyAir();
    }

    // ------------------------------------------------------------------ zones

    public enum Zone {
        ROOT_TANGLES(0, 60), FLOODED_GROTTOS(-30, 30), FOSSIL_HOLLOWS(-40, 20), FUNGAL_DEPTHS(-20, 50), MAGMA_TUBES(-60, -10), CRYSTAL_CAVERNS(-50, 10);
        final int minY, maxY;
        Zone(int minY, int maxY) { this.minY = minY; this.maxY = maxY; }
    }

    private static volatile long noiseSeed = Long.MIN_VALUE;
    private static volatile SimplexNoise[] noises;

    private static SimplexNoise[] noises(long seed) {
        SimplexNoise[] n = noises;
        if (n == null || noiseSeed != seed) {
            RandomSource r = new LegacyRandomSource(seed ^ 0x5DEECE66DL ^ 0xCA7E5L);
            n = new SimplexNoise[]{new SimplexNoise(r), new SimplexNoise(r), new SimplexNoise(r)};
            noises = n;
            noiseSeed = seed;
        }
        return n;
    }

    /** Zone at a column (ignoring depth), with its strength 0..1 (fades at the edges). */
    public static Zone zoneAt(long seed, int x, int z, float[] strength) {
        SimplexNoise[] n = noises(seed);
        double a = n[0].get(x / 120.0, z / 120.0);
        double s = (a - 0.1) / 0.2;
        strength[0] = (float) Math.max(0, Math.min(1, s));
        if (strength[0] <= 0) return null;
        double b = (n[1].get(x / 260.0, z / 260.0) + 1) / 2;
        return Zone.values()[Math.min(5, (int) (b * 6))];
    }

    private static boolean vanillaCaveBiome(Holder<Biome> b) {
        return b.is(Biomes.LUSH_CAVES) || b.is(Biomes.DRIPSTONE_CAVES) || b.is(Biomes.DEEP_DARK);
    }

    /** Decorate cave surfaces in {@code box}. {@code forced} (tests) uses that zone everywhere at full strength. */
    public static int decorateZones(WorldGenLevel level, RandomSource random, BoundingBox box, IntBinaryOperator surface, Zone forced) {
        long seed = level.getSeed();
        float[] str = new float[1];
        int changed = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        SimplexNoise water = noises(seed)[2];
        List<BlockPos> grotto = new ArrayList<>();
        for (int x = box.minX(); x <= box.maxX(); x++) for (int z = box.minZ(); z <= box.maxZ(); z++) {
            Zone zone = forced != null ? forced : zoneAt(seed, x, z, str);
            if (forced != null) str[0] = 1;
            if (zone == null) continue;
            int top = Math.min(box.maxY(), Math.min(zone.maxY + 4, surface.applyAsInt(x, z) - 10));
            int bottom = Math.max(box.minY(), zone.minY - 4);
            int waterLine = waterLine(water, x, z);
            for (int y = bottom; y <= top; y++) {
                m.set(x, y, z);
                BlockState s = level.getBlockState(m);
                if (!s.isAir()) continue;
                // fade out over 4 blocks at the ends of the band
                float f = str[0] * Math.min(1, Math.min(y - zone.minY + 4, zone.maxY + 4 - y) / 4f);
                if (f <= 0) continue;
                if (forced == null && vanillaCaveBiome(level.getChunk(x >> 4, z >> 4).getNoiseBiome(x >> 2, y >> 2, z >> 2))) continue;
                changed += decorateAir(level, random, m.immutable(), zone, f, waterLine, box);
                if (zone == Zone.FLOODED_GROTTOS && f > 0.5f && y <= waterLine && rocky(level.getBlockState(m.below()))) grotto.add(m.immutable());
            }
        }
        changed += grottoPools(level, random, box, water, grotto);
        return changed;
    }

    /** Grotto water stands at one flat level per 48x48 area, so a pool's surface is always level. */
    private static int waterLine(SimplexNoise water, int x, int z) {
        int cx = Math.floorDiv(x, 48) * 48 + 24, cz = Math.floorDiv(z, 48) * 48 + 24;
        return (int) Math.round(-4 + 14 * water.get(cx / 70.0, cz / 70.0));
    }

    /**
     * Floods the grotto basins that hold water. Each basin is filled by exactly one chunk, the one
     * holding its lowest block, so neighbouring chunks never disagree about a pool and leave a
     * wall of water. A basin that leaks or is too big stays dry.
     */
    private static int grottoPools(WorldGenLevel level, RandomSource random, BoundingBox box, SimplexNoise water, List<BlockPos> seeds) {
        if (seeds.isEmpty()) return 0;
        BoundingBox around = new BoundingBox(box.minX() - 16, level.getMinY() + 5, box.minZ() - 16, box.maxX() + 16, level.getMaxY() - 1, box.maxZ() + 16);
        java.util.Set<Long> seen = new java.util.HashSet<>();
        int n = 0;
        net.minecraft.world.level.block.state.BlockState w = Blocks.WATER.defaultBlockState();
        for (BlockPos s : seeds) {
            if (seen.contains(s.asLong()) || !level.getBlockState(s).isAir()) continue;
            int line = waterLine(water, s.getX(), s.getZ());
            List<BlockPos> cells = Pools.basin(level, around, s, line, w, 3000, seen);
            if (cells == null) continue;
            BlockPos low = cells.get(0);
            for (BlockPos c : cells) if (c.getY() < low.getY() || (c.getY() == low.getY() && (c.getX() < low.getX() || (c.getX() == low.getX() && c.getZ() < low.getZ())))) low = c;
            if (!box.isInside(low) || waterLine(water, low.getX(), low.getZ()) != line) continue;
            for (BlockPos c : cells) level.setBlock(c, w, Block.UPDATE_CLIENTS);
            n += cells.size();
            for (BlockPos c : cells) {
                if (!level.getBlockState(c.below()).isSolidRender() || random.nextFloat() >= 0.2f) continue;
                boolean deep = level.getBlockState(c.above()).is(Blocks.WATER);
                level.setBlock(c, (deep && random.nextInt(3) == 0 ? Blocks.TALL_SEAGRASS : Blocks.SEAGRASS).defaultBlockState(), Block.UPDATE_CLIENTS);
                if (deep && level.getBlockState(c).is(Blocks.TALL_SEAGRASS))
                    level.setBlock(c.above(), Blocks.TALL_SEAGRASS.defaultBlockState().setValue(net.minecraft.world.level.block.TallSeagrassBlock.HALF,
                            net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
            }
        }
        return n;
    }

    private static boolean rocky(BlockState s) { return Gen.natural(s) && !s.is(Blocks.GRAVEL) && !s.is(Blocks.SAND); }

    private static int decorateAir(WorldGenLevel level, RandomSource r, BlockPos p, Zone zone, float f, int waterLine, BoundingBox box) {
        int n = 0;
        BlockPos below = p.below(), above = p.above();
        BlockState floor = level.getBlockState(below), ceil = level.getBlockState(above);
        boolean onFloor = rocky(floor), underCeil = rocky(ceil);
        switch (zone) {
            case ROOT_TANGLES -> {
                if (onFloor && r.nextFloat() < 0.6f * f) n += set(level, below, r.nextInt(3) == 0 ? Blocks.MOSS_BLOCK : Blocks.ROOTED_DIRT, box);
                if (underCeil && r.nextFloat() < 0.45f * f) n += set(level, above, Blocks.ROOTED_DIRT, box);
                if (underCeil && r.nextFloat() < 0.35f * f) {
                    int len = r.nextInt(12) == 0 ? 2 + r.nextInt(3) : 0; // some long mangrove-root strands
                    BlockPos q = p;
                    for (int i = 0; i < len && level.getBlockState(q.below()).isAir(); i++, q = q.below()) n += set(level, q, Blocks.MANGROVE_ROOTS, box);
                    if (level.getBlockState(q).isAir()) n += set(level, q, Blocks.HANGING_ROOTS, box);
                } else if (level.getBlockState(below).is(Blocks.MOSS_BLOCK) && r.nextFloat() < 0.3f) n += set(level, p, Blocks.MOSS_CARPET, box);
                for (Direction d : Direction.Plane.HORIZONTAL) if (rocky(level.getBlockState(p.relative(d))) && r.nextFloat() < 0.2f * f) n += set(level, p.relative(d), Blocks.ROOTED_DIRT, box);
            }
            case FLOODED_GROTTOS -> {
                if (onFloor && r.nextFloat() < 0.5f * f) n += set(level, below, r.nextInt(3) == 0 ? Blocks.SAND : Blocks.CLAY, box);
                if (p.getY() > waterLine) {
                    for (Direction d : Direction.Plane.HORIZONTAL) if (rocky(level.getBlockState(p.relative(d))) && r.nextFloat() < 0.15f * f) n += set(level, p.relative(d), Blocks.MOSS_BLOCK, box);
                }
            }
            case FOSSIL_HOLLOWS -> {
                if (onFloor && r.nextFloat() < 0.35f * f) n += set(level, below, r.nextInt(5) == 0 ? Blocks.BONE_BLOCK : Blocks.CALCITE, box);
                if (underCeil && r.nextFloat() < 0.25f * f) n += set(level, above, Blocks.CALCITE, box);
                for (Direction d : Direction.Plane.HORIZONTAL) if (rocky(level.getBlockState(p.relative(d))) && r.nextFloat() < 0.2f * f) n += set(level, p.relative(d), r.nextInt(6) == 0 ? Blocks.BONE_BLOCK : Blocks.CALCITE, box);
                if (onFloor && r.nextFloat() < 0.004f * f) n += rib(level, r, p, box);
            }
            case FUNGAL_DEPTHS -> {
                if (onFloor && r.nextFloat() < 0.75f * f) n += set(level, below, Blocks.MYCELIUM, box);
                if (onFloor && r.nextFloat() < 0.006f * f) n += hugeMushroom(level, r, p, box);
                else if (onFloor && r.nextFloat() < 0.12f * f) n += set(level, p, r.nextBoolean() ? Blocks.RED_MUSHROOM : Blocks.BROWN_MUSHROOM, box);
                if (underCeil && r.nextFloat() < 0.03f * f) n += set(level, above, Blocks.SHROOMLIGHT, box);
                for (Direction d : Direction.Plane.HORIZONTAL) if (rocky(level.getBlockState(p.relative(d))) && r.nextFloat() < 0.06f * f) n += set(level, p.relative(d), Blocks.BROWN_MUSHROOM_BLOCK, box);
            }
            case MAGMA_TUBES -> {
                if (onFloor && r.nextFloat() < 0.6f * f) n += set(level, below, r.nextInt(3) == 0 ? Blocks.BASALT : Blocks.MAGMA_BLOCK, box);
                if (underCeil && r.nextFloat() < 0.4f * f) n += set(level, above, r.nextBoolean() ? Blocks.BASALT : Blocks.BLACKSTONE, box);
                for (Direction d : Direction.Plane.HORIZONTAL) if (rocky(level.getBlockState(p.relative(d))) && r.nextFloat() < 0.5f * f)
                    n += set(level, p.relative(d), switch (r.nextInt(3)) { case 0 -> Blocks.SMOOTH_BASALT; case 1 -> Blocks.BLACKSTONE; default -> Blocks.BASALT; }, box);
                if (onFloor && f > 0.6f && r.nextFloat() < 0.25f) { // lava in floor dips
                    boolean dip = true;
                    for (Direction d : Direction.Plane.HORIZONTAL) dip &= !level.getBlockState(p.relative(d)).isAir() && level.getBlockState(p.relative(d)).getFluidState().isEmpty();
                    if (dip) n += set(level, p, Blocks.LAVA, box);
                }
            }
            case CRYSTAL_CAVERNS -> {
                for (Direction d : Direction.values()) {
                    BlockPos q = p.relative(d);
                    BlockState qs = level.getBlockState(q);
                    if (!rocky(qs)) continue;
                    float roll = r.nextFloat();
                    if (roll < 0.25f * f) n += set(level, q, Blocks.CALCITE, box);
                    else if (roll < 0.37f * f) n += set(level, q, r.nextInt(12) == 0 ? Blocks.BUDDING_AMETHYST : Blocks.AMETHYST_BLOCK, box);
                }
                if (r.nextFloat() < 0.07f * f) {
                    for (Direction d : Direction.values()) {
                        BlockState back = level.getBlockState(p.relative(d.getOpposite()));
                        if (!back.isSolidRender()) continue;
                        Block bud = switch (r.nextInt(4)) { case 0 -> Blocks.AMETHYST_CLUSTER; case 1 -> Blocks.LARGE_AMETHYST_BUD; case 2 -> Blocks.MEDIUM_AMETHYST_BUD; default -> Blocks.SMALL_AMETHYST_BUD; };
                        if (box.isInside(p)) { level.setBlock(p, bud.defaultBlockState().setValue(AmethystClusterBlock.FACING, d), Block.UPDATE_CLIENTS); n++; }
                        break;
                    }
                }
            }
        }
        return n;
    }

    private static int set(WorldGenLevel level, BlockPos p, Block b, BoundingBox box) {
        if (!box.isInside(p)) return 0;
        level.setBlock(p, b.defaultBlockState(), Block.UPDATE_CLIENTS);
        return 1;
    }

    /** A small bone arch rising from the floor. */
    private static int rib(WorldGenLevel level, RandomSource r, BlockPos base, BoundingBox box) {
        boolean x = r.nextBoolean();
        int span = 2 + r.nextInt(2), n = 0;
        for (int t = 0; t <= 10; t++) {
            double a = Math.PI * t / 10;
            int off = (int) Math.round(-Math.cos(a) * span), h = (int) Math.round(Math.sin(a) * (span + 1));
            BlockPos q = x ? base.offset(off, h, 0) : base.offset(0, h, off);
            if (level.getBlockState(q).isAir()) n += set(level, q, Blocks.BONE_BLOCK, box);
        }
        return n;
    }

    private static int hugeMushroom(WorldGenLevel level, RandomSource r, BlockPos base, BoundingBox box) {
        int h = 3 + r.nextInt(2);
        for (int i = 0; i <= h + 1; i++) {
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                if (i <= h - 1 && (dx != 0 || dz != 0)) continue;
                BlockPos q = base.offset(dx, i, dz);
                if (!box.isInside(q) || !level.getBlockState(q).isAir()) return 0;
            }
        }
        int n = 0;
        for (int i = 0; i < h; i++) n += set(level, base.above(i), Blocks.MUSHROOM_STEM, box);
        Block cap = r.nextBoolean() ? Blocks.RED_MUSHROOM_BLOCK : Blocks.BROWN_MUSHROOM_BLOCK;
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            if (Math.abs(dx) == 2 && Math.abs(dz) == 2) continue;
            n += set(level, base.offset(dx, h, dz), cap, box);
            if (cap == Blocks.RED_MUSHROOM_BLOCK && Math.abs(dx) <= 1 && Math.abs(dz) <= 1) n += set(level, base.offset(dx, h + 1, dz), cap, box);
        }
        return n;
    }
}
