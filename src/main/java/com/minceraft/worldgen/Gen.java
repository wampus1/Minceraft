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

    /** Carve an ellipsoid. */
    public void ellipsoid(double cx, double cy, double cz, double rx, double ry, double rz) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = (int) Math.floor(cx - rx); x <= cx + rx; x++)
            for (int y = (int) Math.floor(cy - ry); y <= cy + ry; y++)
                for (int z = (int) Math.floor(cz - rz); z <= cz + rz; z++) {
                    double dx = (x + 0.5 - cx) / rx, dy = (y + 0.5 - cy) / ry, dz = (z + 0.5 - cz) / rz;
                    if (dx * dx + dy * dy + dz * dz <= 1) carve(m.set(x, y, z));
                }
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
