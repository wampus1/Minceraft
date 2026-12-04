package com.minceraft.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVinesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.Fluids;

/** All the new cave shapes and set pieces, picked by {@code "shape"} in the feature JSON. */
public record CaveShapeFeature(Shape shape) implements Feature {
    public enum Shape implements StringRepresentable {
        LAVA_TUBE, SINKHOLE, HONEYCOMB, COLUMN_FOREST, NATURAL_BRIDGE, SPIRAL_SHAFT, CASCADES, COLLAPSED_CAVERN,
        GEODE_CHAMBER, WATERFALL_CAVERN, RIBCAGE_CAVE;

        public static final Codec<Shape> CODEC = StringRepresentable.fromEnum(Shape::values);

        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public static final MapCodec<CaveShapeFeature> CODEC = Shape.CODEC.fieldOf("shape").xmap(CaveShapeFeature::new, CaveShapeFeature::shape);

    @Override public MapCodec<CaveShapeFeature> codec() { return CODEC; }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
        Gen g = new Gen(level, random, origin);
        switch (shape) {
            case LAVA_TUBE -> lavaTube(g);
            case SINKHOLE -> { boolean ok = sinkhole(g); g.settle(); return ok; }
            case HONEYCOMB -> honeycomb(g);
            case COLUMN_FOREST -> columnForest(g);
            case NATURAL_BRIDGE -> naturalBridge(g);
            case SPIRAL_SHAFT -> spiralShaft(g);
            case CASCADES -> cascades(g);
            case COLLAPSED_CAVERN -> collapsedCavern(g);
            case GEODE_CHAMBER -> geodeChamber(g);
            case WATERFALL_CAVERN -> waterfallCavern(g);
            case RIBCAGE_CAVE -> ribcage(g);
        }
        if (!g.carved.isEmpty()) linkToNearbyCave(g);
        g.settle();
        return !g.carved.isEmpty();
    }

    private static final BlockState LAVA = Blocks.LAVA.defaultBlockState(), WATER = Blocks.WATER.defaultBlockState();

    /**
     * Shapes grow into the caves around them: if there's an existing cave nearby that this shape
     * didn't open into, a winding tunnel joins them (where {@link Links} allows it).
     */
    private static void linkToNearbyCave(Gen g) {
        BlockPos target = g.nearestForeignAir(g.origin, 12, 30);
        if (target == null || !Links.allowed(g.level.getSeed(), g.origin, target)) return;
        // start from the carved floor closest to the target so the tunnel leaves through a wall
        BlockPos start = null;
        double best = Double.MAX_VALUE;
        for (long l : g.carved) {
            BlockPos p = BlockPos.of(l);
            double d = p.distSqr(target);
            if (d < best && g.get(p).isAir()) { best = d; start = p; }
        }
        if (start == null || best < 9) return; // already open to it
        g.worm(start, target, 1.6 + g.random.nextDouble() * 0.8);
    }

    // ---------------- lava tube: a long round tunnel lined with basalt, a lava channel along its floor ----------------
    private static void lavaTube(Gen g) {
        RandomSource r = g.random;
        double angle = r.nextDouble() * Math.PI * 2;
        double x = g.origin.getX() + 0.5 - Math.cos(angle) * 18, z = g.origin.getZ() + 0.5 - Math.sin(angle) * 18, y = g.origin.getY();
        double rad = 2.6 + r.nextDouble();
        java.util.List<double[]> floor = new java.util.ArrayList<>();
        for (int i = 0; i < 36; i++) {
            g.ellipsoid(x, y, z, rad, rad * 0.8, rad);
            floor.add(new double[]{x, y - rad * 0.8 + 0.5, z});
            angle += (r.nextDouble() - 0.5) * 0.25;
            x += Math.cos(angle);
            z += Math.sin(angle);
            y += (r.nextDouble() - 0.5) * 0.3;
        }
        g.line(0.75, p -> r.nextInt(3) == 0 ? Blocks.SMOOTH_BASALT.defaultBlockState() : Blocks.BASALT.defaultBlockState());
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        // Lava settles in the low stretches of the tube floor; magma crusts the floor around it.
        for (int i = 0; i < floor.size(); i += 3) {
            double[] f = floor.get(i);
            BlockPos seed = Pools.floorBelow(g.level, BlockPos.containing(f[0], f[1] + 1, f[2]), 4);
            if (seed == null || !g.carved.contains(seed.asLong())) continue;
            Pools.fill(g.level, g.bounds(), seed, seed.getY(), LAVA, 40);
        }
        for (long l : g.carved) {
            m.set(l);
            if (r.nextInt(6) == 0 && g.get(m).isAir() && Gen.natural(g.get(m.below())) && g.get(m.below()).isSolidRender())
                g.set(m.move(Direction.DOWN), Blocks.MAGMA_BLOCK.defaultBlockState());
        }
    }

    // ---------------- sinkhole: an open shaft from the surface down to a water pool ----------------
    private static boolean sinkhole(Gen g) {
        int x0 = g.origin.getX(), z0 = g.origin.getZ();
        int top = Gen.ignoreSurface ? g.origin.getY() + 12 : g.level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x0, z0);
        if (!Gen.ignoreSurface && (g.level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x0, z0) != top || top < 63)) return false; // no lakes/oceans
        g.surfaceMargin = -64; // this one breaks the surface on purpose
        int depth = 26 + g.random.nextInt(14), bottom = top - depth;
        double r0 = 3.5 + g.random.nextDouble() * 2;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = bottom; y <= top + 2; y++) {
            double t = (double) (top - y) / depth; // 0 at the top, 1 at the bottom: widens like a bell
            double r = r0 + t * t * 4;
            for (int x = (int) -r - 1; x <= r + 1; x++) for (int z = (int) -r - 1; z <= r + 1; z++) {
                if (x * x + z * z > r * r) continue;
                m.set(x0 + x, y, z0 + z);
                BlockState s = g.get(m);
                if (y > top - 3 && (s.canBeReplaced() || s.is(net.minecraft.tags.BlockTags.DIRT))) { if (g.canWrite(m)) g.level.setBlock(m, Gen.AIR, 2); g.carved.add(m.asLong()); }
                else g.carve(m);
            }
        }
        g.line(0.4, p -> p.getY() < bottom + 1 ? Blocks.CLAY.defaultBlockState() : p.getY() > top - 12 ? Blocks.MOSS_BLOCK.defaultBlockState() : null);
        // A cenote: water fills whatever the shaft's bottom actually holds, if it holds water at all.
        BlockPos seed = Pools.floorBelow(g.level, new BlockPos(x0, bottom + 4, z0), 10);
        if (seed != null) Pools.fill(g.level, g.bounds(), seed, bottom + 4, WATER, 1500);
        return true;
    }

    // ---------------- honeycomb: a cluster of small pockets separated by thin walls ----------------
    private static void honeycomb(Gen g) {
        RandomSource r = g.random;
        java.util.List<double[]> cells = new java.util.ArrayList<>();
        for (int i = -2; i <= 2; i++) for (int j = -1; j <= 1; j++) for (int k = -2; k <= 2; k++) {
            if (r.nextInt(4) == 0) continue;
            double cx = g.origin.getX() + i * 4.2 + (r.nextDouble() - 0.5) * 1.2, cy = g.origin.getY() + j * 3.8 + (r.nextDouble() - 0.5),
                    cz = g.origin.getZ() + k * 4.2 + (r.nextDouble() - 0.5) * 1.2 + (j & 1) * 2.1;
            double rad = 1.6 + r.nextDouble() * 0.6;
            g.ellipsoid(cx, cy, cz, rad, rad * 0.9, rad);
            cells.add(new double[]{cx, cy, cz});
        }
        for (int i = 0; i < cells.size(); i++) { // a few holes between neighbours
            double[] a = cells.get(i);
            for (int j = i + 1; j < cells.size(); j++) {
                double[] b = cells.get(j);
                double d2 = (a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]);
                if (d2 < 30 && r.nextInt(3) == 0) g.tube(a[0], a[1], a[2], b[0], b[1], b[2], 0.9);
            }
        }
        g.line(0.25, p -> r.nextBoolean() ? Blocks.TUFF.defaultBlockState() : Blocks.CALCITE.defaultBlockState());
    }

    // ---------------- column forest: a wide flat cavern full of floor-to-ceiling pillars ----------------
    private static void columnForest(Gen g) {
        RandomSource r = g.random;
        double rx = 11 + r.nextInt(4), ry = 6.5, rz = 11 + r.nextInt(4);
        int ox = g.origin.getX(), oy = g.origin.getY(), oz = g.origin.getZ();
        flatCavern(g, rx, ry, rz);
        BlockState pillar = oy < 0 ? Blocks.DEEPSLATE.defaultBlockState() : Blocks.STONE.defaultBlockState();
        int n = 12 + r.nextInt(9);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int i = 0; i < n; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * 0.85;
            int px = ox + (int) (Math.cos(a) * rx * d), pz = oz + (int) (Math.sin(a) * rz * d);
            double pr = 0.8 + r.nextDouble() * 1.2;
            for (int y = oy - 7; y <= oy + 7; y++) {
                double mid = Math.abs(y - oy) / 7.0;
                double rr = pr * (0.7 + 0.5 * mid);
                for (int x = (int) -rr - 1; x <= rr + 1; x++) for (int z = (int) -rr - 1; z <= rr + 1; z++) {
                    if (x * x + z * z > rr * rr) continue;
                    m.set(px + x, y, pz + z);
                    if (g.carved.contains(m.asLong())) g.fill(m, r.nextInt(6) == 0 ? Blocks.DRIPSTONE_BLOCK.defaultBlockState() : pillar);
                }
            }
        }
    }

    /** Ellipsoid cavern with its lower part cut flat. */
    private static void flatCavern(Gen g, double rx, double ry, double rz) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int ox = g.origin.getX(), oy = g.origin.getY(), oz = g.origin.getZ();
        int floor = (int) (oy - ry * 0.55);
        double w = 1 + g.warp;
        for (int x = (int) (-rx * w); x <= rx * w; x++) for (int y = floor - 1; y <= oy + ry * w; y++) for (int z = (int) (-rz * w); z <= rz * w; z++) {
            // an uneven floor: gentle mounds and dips around the cut line
            int ground = floor + (int) Math.round(g.noise((ox + x) * 0.5, 0, (oz + z) * 0.5) * 1.4);
            if (y < ground) continue;
            if (g.insideBlob(ox + x, y, oz + z, ox + 0.5, oy, oz + 0.5, rx, ry, rz)) g.carve(m.set(ox + x, y, oz + z));
        }
    }

    // ---------------- natural bridge: a deep chasm crossed by a stone arch ----------------
    private static void naturalBridge(Gen g) {
        RandomSource r = g.random;
        boolean alongX = r.nextBoolean();
        int ox = g.origin.getX(), oy = g.origin.getY(), oz = g.origin.getZ();
        int bridgeY = oy + 2 + r.nextInt(5);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int a = -17; a <= 17; a++) {
            double t = Math.abs(a) / 17.0;
            double halfW = (2 + r.nextDouble() * 0.6) * (1 - t * t * 0.6);
            int off = (int) Math.round(Math.sin(a * 0.2) * 2);
            for (int y = oy - 10; y <= oy + 12; y++) {
                double vy = (y - (oy - 10)) / 22.0; // narrower at the bottom
                double w = halfW * (0.45 + 0.55 * Math.min(1, vy * 1.6));
                for (int b = (int) -w - 1; b <= w + 1; b++) {
                    if (Math.abs(b) > w) continue;
                    if (Math.abs(a) <= 2 && y <= bridgeY && y >= bridgeY - 1 - Math.abs(a)) continue; // the arch, thicker where it meets the walls
                    if (alongX) m.set(ox + a, y, oz + b + off); else m.set(ox + b + off, y, oz + a);
                    g.carve(m);
                }
            }
        }
        g.line(0.15, p -> p.getY() < oy - 8 ? Blocks.GRAVEL.defaultBlockState() : null);
    }

    // ---------------- spiral shaft: a deep round shaft with a ledge winding down its walls ----------------
    private static void spiralShaft(Gen g) {
        int ox = g.origin.getX(), oy = g.origin.getY(), oz = g.origin.getZ();
        double R = 5.5, phase = g.random.nextDouble() * Math.PI * 2;
        boolean clockwise = g.random.nextBoolean();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = oy - 18; y <= oy + 18; y++) {
            double theta = phase + (clockwise ? 1 : -1) * (y - oy) * 0.35;
            for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > R) continue;
                if (d >= 2.8 && y > oy - 17) {
                    double a = Math.atan2(z, x);
                    double diff = Math.abs(Mth.wrapDegrees(Math.toDegrees(a - theta)));
                    if (diff < 30) continue; // ledge
                }
                m.set(ox + x, y, oz + z);
                g.carve(m);
            }
        }
        g.line(0.2, p -> p.getY() < oy - 16 ? Blocks.CLAY.defaultBlockState() : null);
        BlockPos seed = Pools.floorBelow(g.level, new BlockPos(ox, oy - 16, oz), 6);
        if (seed != null) Pools.fill(g.level, g.bounds(), seed, oy - 16, WATER, 400);
    }

    // ---------------- terraced cascades: pools stepping down, fed by a spring ----------------
    private static void cascades(Gen g) {
        RandomSource r = g.random;
        double angle = r.nextDouble() * Math.PI * 2;
        double dx = Math.cos(angle), dz = Math.sin(angle);
        int steps = 4 + r.nextInt(2);
        double sx = g.origin.getX() - dx * steps * 3, sz = g.origin.getZ() - dz * steps * 3;
        int y0 = g.origin.getY() + steps * 3 / 2;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        java.util.List<int[]> pools = new java.util.ArrayList<>();
        for (int i = 0; i < steps; i++) {
            double cx = sx + dx * i * 6, cz = sz + dz * i * 6;
            int fy = y0 - i * 3;
            for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > 4.6) continue;
                for (int y = fy; y <= fy + 4; y++) {
                    double dome = 4.6 * Math.sqrt(Math.max(0, 1 - (y - fy) / 5.0));
                    if (d > dome) continue;
                    m.set(Mth.floor(cx + x), y, Mth.floor(cz + z));
                    if (y == fy) {
                        if (d <= 3.1) g.carve(m);
                    } else g.carve(m);
                }
            }
            pools.add(new int[]{Mth.floor(cx), fy, Mth.floor(cz)});
        }
        g.line(0.5, p -> {
            for (int[] pl : pools) if (p.getY() == pl[1] - 1) return Blocks.CLAY.defaultBlockState();
            return r.nextInt(3) == 0 ? Blocks.MOSS_BLOCK.defaultBlockState() : null;
        });
        // Each terrace basin fills to its rim (if it holds).
        for (int[] pl : pools) Pools.fill(g.level, g.bounds(), new BlockPos(pl[0], pl[1], pl[2]), pl[1], WATER, 120);
        // spring in the back wall of the top pool
        BlockPos spring = BlockPos.containing(sx - dx * 4.5, y0 + 3, sz - dz * 4.5);
        if (g.canWrite(spring) && Gen.natural(g.get(spring))) {
            g.set(spring, WATER);
            g.scheduleFluid(spring, Fluids.WATER);
        }
    }

    // ---------------- collapsed cavern: a big cave with a rubble-strewn floor ----------------
    private static void collapsedCavern(Gen g) {
        RandomSource r = g.random;
        double rx = 10 + r.nextInt(4), ry = 7, rz = 10 + r.nextInt(4);
        flatCavern(g, rx, ry, rz);
        int ox = g.origin.getX(), oy = g.origin.getY(), oz = g.origin.getZ();
        boolean deep = oy < 0;
        BlockState[] rubble = deep
                ? new BlockState[]{Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Blocks.DEEPSLATE.defaultBlockState(), Blocks.TUFF.defaultBlockState(), Blocks.GRAVEL.defaultBlockState()}
                : new BlockState[]{Blocks.COBBLESTONE.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.ANDESITE.defaultBlockState(), Blocks.GRAVEL.defaultBlockState()};
        int floor = (int) (oy - ry * 0.55);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int boulders = 6 + r.nextInt(5);
        for (int i = 0; i < boulders; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * 0.8;
            double bx = ox + Math.cos(a) * rx * d, bz = oz + Math.sin(a) * rz * d, br = 1.4 + r.nextDouble() * 1.6;
            BlockState s = rubble[r.nextInt(rubble.length)];
            // Rest the boulder on the real floor under its centre, which dips toward the cavern's edge.
            int ground = floor;
            while (ground > floor - 6 && !g.solid(m.set(Mth.floor(bx), ground - 1, Mth.floor(bz)))) ground--;
            for (int x = (int) -br - 1; x <= br + 1; x++) for (int y = 0; y <= br + 1; y++) for (int z = (int) -br - 1; z <= br + 1; z++) {
                if (x * x + y * y * 1.4 + z * z > br * br) continue;
                m.set(Mth.floor(bx) + x, ground + y, Mth.floor(bz) + z);
                if (g.carved.contains(m.asLong())) g.fill(m, r.nextInt(4) == 0 ? rubble[r.nextInt(rubble.length)] : s);
            }
        }
        for (long l : g.carved) { // loose scree
            BlockPos p = BlockPos.of(l);
            if (p.getY() <= floor && r.nextInt(5) == 0 && g.get(p).isAir() && g.solid(p.below())) g.set(p, rubble[r.nextInt(rubble.length)]);
        }
    }

    // ---------------- giant geode chamber ----------------
    private static void geodeChamber(Gen g) {
        RandomSource r = g.random;
        double R = 9 + r.nextDouble() * 2;
        int ox = g.origin.getX(), oy = g.origin.getY(), oz = g.origin.getZ();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        java.util.List<BlockPos> buds = new java.util.ArrayList<>();
        for (int x = (int) -R - 1; x <= R + 1; x++) for (int y = (int) -R - 1; y <= R + 1; y++) for (int z = (int) -R - 1; z <= R + 1; z++) {
            double d = Math.sqrt(x * x + y * y * 1.15 + z * z);
            if (d > R) continue;
            m.set(ox + x, oy + y, oz + z);
            if (!g.canWrite(m) || !g.underground(m)) continue;
            BlockState cur = g.get(m);
            if (!Gen.natural(cur) && !cur.isAir()) continue;
            BlockState s;
            if (d > R - 1) s = Blocks.SMOOTH_BASALT.defaultBlockState();
            else if (d > R - 2) s = Blocks.CALCITE.defaultBlockState();
            else if (d > R - 3) {
                boolean budding = r.nextInt(10) == 0;
                s = (budding ? Blocks.BUDDING_AMETHYST : Blocks.AMETHYST_BLOCK).defaultBlockState();
                if (budding) buds.add(m.immutable());
            } else { g.carve(m); continue; }
            g.set(m, s);
        }
        for (BlockPos b : buds) {
            for (Direction d : Direction.values()) {
                BlockPos n = b.relative(d);
                if (!g.carved.contains(n.asLong()) || r.nextInt(3) != 0) continue;
                BlockState c = (r.nextInt(3) == 0 ? Blocks.AMETHYST_CLUSTER : r.nextBoolean() ? Blocks.LARGE_AMETHYST_BUD : Blocks.MEDIUM_AMETHYST_BUD)
                        .defaultBlockState().setValue(AmethystClusterBlock.FACING, d);
                g.set(n, c);
                break;
            }
        }
    }

    // ---------------- waterfall cavern: a tall mossy cave with falls into a pool ----------------
    private static void waterfallCavern(Gen g) {
        RandomSource r = g.random;
        double R = 10 + r.nextDouble() * 2, H = 12;
        int ox = g.origin.getX(), oy = g.origin.getY(), oz = g.origin.getZ();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int floor = oy - 8;
        double w = 1 + g.warp;
        for (int x = (int) (-R * w); x <= R * w; x++) for (int y = floor; y <= oy + H * w; y++) for (int z = (int) (-R * w); z <= R * w; z++) {
            if (!g.insideBlob(ox + x, y, oz + z, ox + 0.5, oy, oz + 0.5, R, H, R)) continue;
            m.set(ox + x, y, oz + z);
            g.carve(m);
        }
        g.line(0.5, p -> {
            if (p.getY() < floor) return Blocks.CLAY.defaultBlockState();
            return r.nextInt(3) == 0 ? Blocks.MOSS_BLOCK.defaultBlockState() : null;
        });
        // The pool fills the cavern floor wall to wall, up to three blocks deep.
        BlockPos pool = Pools.floorBelow(g.level, new BlockPos(ox, floor + 2, oz), 8);
        if (pool != null) Pools.fill(g.level, g.bounds(), pool, floor + 2, WATER, 2500);
        // glow berry vines from the ceiling
        for (long l : g.carved) {
            BlockPos p = BlockPos.of(l);
            if (r.nextInt(40) != 0 || !g.get(p).isAir() || !g.solid(p.above())) continue;
            int len = 2 + r.nextInt(5);
            for (int i = 0; i < len; i++) {
                BlockPos v = p.below(i);
                if (!g.get(v).isAir()) break;
                boolean end = i == len - 1 || !g.get(v.below()).isAir();
                g.set(v, (end ? Blocks.CAVE_VINES : Blocks.CAVE_VINES_PLANT).defaultBlockState().setValue(CaveVinesBlock.BERRIES, r.nextInt(3) == 0));
                if (end) break;
            }
        }
        int falls = 1 + r.nextInt(2);
        for (int i = 0; i < falls; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            BlockPos src = BlockPos.containing(ox + Math.cos(a) * (R * 0.75 + 1), oy + 5, oz + Math.sin(a) * (R * 0.75 + 1));
            if (g.canWrite(src) && Gen.natural(g.get(src))) { g.set(src, WATER); g.scheduleFluid(src, Fluids.WATER); }
        }
    }

    // ---------------- ribcage cave: a long cavern with a giant skeleton ----------------
    private static void ribcage(Gen g) {
        RandomSource r = g.random;
        boolean alongX = r.nextBoolean();
        int ox = g.origin.getX(), oy = g.origin.getY(), oz = g.origin.getZ();
        double ra = 17, ry = 8, rb = 8;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int floor = (int) (oy - ry * 0.55);
        double w = 1 + g.warp;
        for (int a = (int) (-ra * w); a <= ra * w; a++) for (int y = floor; y <= oy + ry * w; y++) for (int b = (int) (-rb * w); b <= rb * w; b++) {
            pos(m, alongX, ox, oz, a, y, b);
            if (alongX ? g.insideBlob(m.getX(), y, m.getZ(), ox + 0.5, oy, oz + 0.5, ra, ry, rb)
                       : g.insideBlob(m.getX(), y, m.getZ(), ox + 0.5, oy, oz + 0.5, rb, ry, ra)) g.carve(m);
        }
        BlockState spine = Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z);
        BlockState upright = Blocks.BONE_BLOCK.defaultBlockState();
        int spineY = floor + 6;
        for (int a = -11; a <= 11; a++) g.fill(pos(m, alongX, ox, oz, a, spineY, 0), spine);
        for (int a = -8; a <= 8; a += 3) {
            for (int side = -1; side <= 1; side += 2) {
                for (int t = 0; t <= 12; t++) {
                    double ang = t / 12.0 * Math.PI / 2;
                    int b = (int) Math.round(Math.sin(ang) * 5) * side;
                    int y = spineY - (int) Math.round((1 - Math.cos(ang)) * 5.5);
                    g.fill(pos(m, alongX, ox, oz, a, y, b), upright);
                }
            }
        }
        // skull
        int sa = 13;
        for (int a = 0; a < 4; a++) for (int y = 0; y < 4; y++) for (int b = -2; b <= 2; b++) {
            boolean shell = a == 0 || a == 3 || y == 0 || y == 3 || Math.abs(b) == 2;
            boolean eye = a == 3 && y == 2 && Math.abs(b) == 1;
            if (shell && !eye) g.fill(pos(m, alongX, ox, oz, sa + a - 2, floor + 1 + y, b), upright);
        }
    }

    private static BlockPos pos(BlockPos.MutableBlockPos m, boolean alongX, int ox, int oz, int a, int y, int b) {
        return alongX ? m.set(ox + a, y, oz + b) : m.set(ox + b, y, oz + a);
    }
}
