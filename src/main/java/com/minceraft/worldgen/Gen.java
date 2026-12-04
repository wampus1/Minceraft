package com.minceraft.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluid;

import java.util.HashSet;
import java.util.Set;

/**
 * Carving helper for the cave-shape features. Writes are clamped to the 3x3 chunks a feature may touch, only natural
 * stone/dirt/ore is ever replaced, and (unless a feature asks otherwise) nothing within 6 blocks of the surface.
 */
public final class Gen {
    /** GameTests run in a flat world with no real surface. */
    public static boolean ignoreSurface = false;

    public static final BlockState AIR = Blocks.CAVE_AIR.defaultBlockState();

    final WorldGenLevel level;
    final RandomSource random;
    final BlockPos origin;
    private final int minX, maxX, minZ, maxZ;
    final Set<Long> carved = new HashSet<>();
    int surfaceMargin = 6;

    public Gen(WorldGenLevel level, RandomSource random, BlockPos origin) {
        this.level = level;
        this.random = random;
        this.origin = origin;
        int cx = origin.getX() >> 4, cz = origin.getZ() >> 4;
        minX = (cx - 1) << 4; maxX = ((cx + 2) << 4) - 1;
        minZ = (cz - 1) << 4; maxZ = ((cz + 2) << 4) - 1;
    }

    public boolean canWrite(BlockPos p) {
        return p.getX() >= minX && p.getX() <= maxX && p.getZ() >= minZ && p.getZ() <= maxZ
                && p.getY() > level.getMinY() + 4 && p.getY() < level.getMaxY();
    }

    public BlockState get(BlockPos p) { return level.getBlockState(p); }

    public void set(BlockPos p, BlockState s) {
        if (canWrite(p)) level.setBlock(p, s, Block.UPDATE_CLIENTS);
    }

    /** Natural rock, dirt and ore. */
    public static boolean natural(BlockState s) {
        if (s.isAir() || s.is(Blocks.BEDROCK) || s.is(BlockTags.FEATURES_CANNOT_REPLACE)) return false;
        return s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.DIRT) || s.is(Blocks.GRAVEL) || s.is(Blocks.SAND)
                || s.is(Blocks.CLAY) || s.is(Blocks.CALCITE) || s.is(Blocks.DRIPSTONE_BLOCK) || s.is(Blocks.SMOOTH_BASALT)
                || s.is(Blocks.COBBLESTONE) || s.is(Blocks.COBBLED_DEEPSLATE) || Ore.isOre(s);
    }

    /** Below the surface margin (always true in tests). */
    public boolean underground(BlockPos p) {
        if (ignoreSurface) return true;
        return p.getY() < level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, p.getX(), p.getZ()) - surfaceMargin;
    }

    /** Replace natural rock at {@code p} with air (or a fluid). */
    public boolean carve(BlockPos p) { return carve(p, AIR); }

    public boolean carve(BlockPos p, BlockState with) {
        if (!canWrite(p) || !underground(p)) return false;
        BlockState s = get(p);
        if (!natural(s) && !s.isAir()) return false;
        // Never open up the side or underside of existing water or lava: it would stand as a wall.
        if (natural(s) && besideFluid(p)) return false;
        if (s.isAir() && with.isAir()) { carved.add(p.asLong()); return true; }
        level.setBlock(p, with, Block.UPDATE_CLIENTS);
        carved.add(p.asLong());
        return true;
    }

    /** Fill with a solid block only where there is air we carved or natural rock. */
    public void fill(BlockPos p, BlockState s) {
        if (!canWrite(p)) return;
        BlockState cur = get(p);
        if (cur.isAir() || natural(cur)) level.setBlock(p, s, Block.UPDATE_CLIENTS);
    }

    private boolean besideFluid(BlockPos p) {
        BlockPos.MutableBlockPos n = new BlockPos.MutableBlockPos();
        for (Direction d : Direction.values()) {
            if (d == Direction.DOWN) continue; // a pool's surface below open air is fine
            if (!get(n.setWithOffset(p, d)).getFluidState().isEmpty()) return true;
        }
        return false;
    }

    /** How much walls bulge in and out (fraction of the radius). Tests may set 0 for exact shapes. */
    public double warp = 0.22;

    /** Smooth 3D noise in -1..1 for organic walls. */
    public double noise(double x, double y, double z) {
        return Noise.of(level.getSeed()).get(x / 7.0, y / 5.0, z / 7.0);
    }

    /** Inside test for a warped ellipsoid: the wall wanders by {@link #warp}. */
    public boolean insideBlob(int x, int y, int z, double cx, double cy, double cz, double rx, double ry, double rz) {
        double dx = (x + 0.5 - cx) / rx, dy = (y + 0.5 - cy) / ry, dz = (z + 0.5 - cz) / rz;
        double d = dx * dx + dy * dy + dz * dz;
        if (d > (1 + warp) * (1 + warp)) return false;
        return d <= Math.pow(1 + warp * noise(x, y, z), 2);
    }

    /** Carve an ellipsoid with organic, noise-warped walls. */
    public void ellipsoid(double cx, double cy, double cz, double rx, double ry, double rz) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        double w = 1 + warp;
        for (int x = (int) Math.floor(cx - rx * w); x <= cx + rx * w; x++)
            for (int y = (int) Math.floor(cy - ry * w); y <= cy + ry * w; y++)
                for (int z = (int) Math.floor(cz - rz * w); z <= cz + rz * w; z++)
                    if (insideBlob(x, y, z, cx, cy, cz, rx, ry, rz)) carve(m.set(x, y, z));
    }

    /**
     * A winding tunnel from {@code a} toward {@code b}, wandering with noise and narrowing and
     * widening as it goes. Stops early if it breaks into a cave that isn't ours.
     */
    public void worm(BlockPos a, BlockPos b, double radius) {
        double x = a.getX() + 0.5, y = a.getY() + 0.5, z = a.getZ() + 0.5;
        double len = Math.sqrt(a.distSqr(b));
        int steps = (int) Math.ceil(len / 1.2) + 4;
        for (int i = 0; i < steps; i++) {
            double tx = b.getX() + 0.5 - x, ty = b.getY() + 0.5 - y, tz = b.getZ() + 0.5 - z;
            double d = Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (d < 1.5) break;
            // wander sideways, less as we close in
            double wob = Math.min(1, d / 12);
            double nx = noise(x * 0.6, y, z * 0.6 + 100) * wob, nz = noise(x * 0.6 + 100, y, z * 0.6) * wob;
            x += tx / d * 1.2 + nx * 0.8;
            y += ty / d * 1.2 * 0.8;
            z += tz / d * 1.2 + nz * 0.8;
            double r = radius * (0.8 + 0.35 * noise(x, y * 2, z));
            double save = warp;
            warp = 0.12;
            ellipsoid(x, y, z, r, r * 0.85, r);
            warp = save;
        }
    }

    /**
     * Existing cave air (not carved by us) nearest to {@code from}, between {@code minD} and
     * {@code maxD} away and inside our bounds, sampled on a coarse grid. Null if there is none.
     */
    public BlockPos nearestForeignAir(BlockPos from, int minD, int maxD) {
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = -maxD; x <= maxD; x += 3) for (int y = -maxD / 2; y <= maxD / 2; y += 3) for (int z = -maxD; z <= maxD; z += 3) {
            double d2 = x * x + y * y * 2.0 + z * z;
            if (d2 < minD * minD || d2 > maxD * maxD || d2 >= bestD) continue;
            m.set(from.getX() + x, from.getY() + y, from.getZ() + z);
            if (!canWrite(m) || carved.contains(m.asLong()) || !underground(m) || !get(m).isAir()) continue;
            // drop to the floor under this sample: somewhere we could walk out onto
            int drop = 0;
            while (drop < 8 && get(m.below()).isAir()) { m.move(Direction.DOWN); drop++; }
            if (!solid(m.below()) || carved.contains(m.asLong())) continue;
            best = m.immutable();
            bestD = d2;
        }
        return best;
    }

    /** Carve a tube of radius {@code r} between two points. */
    public void tube(double ax, double ay, double az, double bx, double by, double bz, double r) {
        double len = Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az));
        int n = Math.max(1, (int) Math.ceil(len));
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n;
            ellipsoid(ax + (bx - ax) * t, ay + (by - ay) * t, az + (bz - az) * t, r, r, r);
        }
    }

    /** Line every natural block touching carved space with {@code pick}, at {@code chance}. */
    public void line(double chance, java.util.function.Function<BlockPos, BlockState> pick) {
        BlockPos.MutableBlockPos n = new BlockPos.MutableBlockPos();
        Set<Long> done = new HashSet<>();
        for (long l : carved) {
            BlockPos p = BlockPos.of(l);
            for (Direction d : Direction.values()) {
                n.setWithOffset(p, d);
                long nl = n.asLong();
                if (carved.contains(nl) || !done.add(nl)) continue;
                if (!canWrite(n) || !natural(get(n)) || random.nextDouble() >= chance) continue;
                BlockState s = pick.apply(n);
                if (s != null) level.setBlock(n, s, Block.UPDATE_CLIENTS);
            }
        }
    }

    /** Area this feature may touch, as a box. */
    public net.minecraft.world.level.levelgen.structure.BoundingBox bounds() {
        return new net.minecraft.world.level.levelgen.structure.BoundingBox(minX, level.getMinY() + 5, minZ, maxX, level.getMaxY() - 1, maxZ);
    }

    /** Clears anything left floating next to the space this feature carved. Returns blocks removed. */
    public int settle() {
        Settle s = new Settle(level, bounds());
        s.around(new java.util.ArrayList<>(carved));
        return s.removed();
    }

    /** Solid enough to stand on / hold fluid. */
    public boolean solid(BlockPos p) {
        BlockState s = get(p);
        return !s.isAir() && s.getFluidState().isEmpty() && s.isSolidRender();
    }

    public void scheduleFluid(BlockPos p, Fluid f) {
        if (canWrite(p)) level.scheduleTick(p, f, 0);
    }

    /** Stone or deepslate for the depth (deepslate below y 0). */
    public BlockState rock(int y) { return (y < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState(); }
}
