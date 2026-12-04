package com.minceraft.worldgen;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * Very large cave rooms, up to ~80 blocks across and ~35 tall. The world is divided into
 * {@link #CELL}-block cells; about half hold one room, laid out from the world seed. Each chunk
 * carves only its own slice of a room, so rooms span many chunks seamlessly. Walls are
 * noise-warped, the floor rolls, and natural rock pillars are left standing where a second noise
 * peaks.
 */
public record GreatCavern() implements Feature {
    public static final MapCodec<GreatCavern> CODEC = MapCodec.unit(GreatCavern::new);
    public static final int CELL = 160;
    public static final double CHANCE = 0.5;

    @Override public MapCodec<GreatCavern> codec() { return CODEC; }

    /** A room: centre and radii. */
    public record Room(double x, double y, double z, double rx, double ry, double rz) {}

    /** The room in the cell containing (x, z), or null. Deterministic for the world seed. */
    public static Room roomAt(long seed, int x, int z) {
        int cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL);
        RandomSource r = new LegacyRandomSource(seed ^ (cx * 341873128712L) ^ (cz * 132897987541L) ^ 0x6CA7E4L);
        if (r.nextDouble() >= CHANCE) return null;
        double rx = 24 + r.nextDouble() * 16, rz = 24 + r.nextDouble() * 16, ry = 12 + r.nextDouble() * 6;
        double margin = Math.max(rx, rz) * 1.3 + 4;
        double px = cx * CELL + margin + r.nextDouble() * (CELL - 2 * margin);
        double pz = cz * CELL + margin + r.nextDouble() * (CELL - 2 * margin);
        double py = -32 + r.nextDouble() * 44;
        return new Room(px, py, pz, rx, ry, rz);
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
        int x0 = origin.getX() & ~15, z0 = origin.getZ() & ~15;
        Room room = roomAt(level.getSeed(), x0, z0);
        if (room == null) return false;
        return carve(level, random, new BlockPos(x0, 0, z0), room) > 0;
    }

    /** Carves the part of {@code room} inside the chunk at {@code chunk}. Returns blocks carved. */
    public static int carve(WorldGenLevel level, RandomSource random, BlockPos chunk, Room room) {
        int x0 = chunk.getX() & ~15, z0 = chunk.getZ() & ~15;
        double w = 1.3;
        if (x0 + 15 < room.x - room.rx * w || x0 > room.x + room.rx * w || z0 + 15 < room.z - room.rz * w || z0 > room.z + room.rz * w) return 0;
        Gen g = new Gen(level, random, new BlockPos(x0 + 8, (int) room.y, z0 + 8));
        g.warp = 0.3;
        g.surfaceMargin = 12;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int floorBase = (int) Math.round(room.y - room.ry * 0.45);
        for (int x = x0; x <= x0 + 15; x++) for (int z = z0; z <= z0 + 15; z++) {
            // natural pillars where the pillar noise peaks (thicker toward their base)
            double pillar = g.noise(x * 0.7 + 500, 0, z * 0.7 + 500);
            int floor = floorBase + (int) Math.round(g.noise(x * 0.35, 40, z * 0.35) * 2.5);
            for (int y = floor; y <= room.y + room.ry * w; y++) {
                double up = (y - floor) / (room.ry * 1.5);
                if (pillar > 0.7 + 0.1 * Math.min(1, up)) continue;
                if (g.insideBlob(x, y, z, room.x, room.y, room.z, room.rx, room.ry, room.rz)) g.carve(m.set(x, y, z));
            }
        }
        // the floor: patches of gravel, tuff and andesite instead of plain stone
        for (long l : g.carved) {
            m.set(l);
            m.move(0, -1, 0);
            BlockState below = g.get(m);
            if (!Gen.natural(below) || !below.isSolidRender()) continue;
            double n = g.noise(m.getX() * 0.8 + 900, m.getY(), m.getZ() * 0.8);
            BlockState s = n > 0.45 ? Blocks.GRAVEL.defaultBlockState() : n < -0.5 ? (m.getY() < 0 ? Blocks.TUFF : Blocks.ANDESITE).defaultBlockState() : null;
            if (s != null) g.set(m, s);
        }
        g.settle();
        return g.carved.size();
    }
}
