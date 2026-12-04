package com.minceraft.boss;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.structures.OceanMonumentPieces;

/**
 * The monument's penthouse, where the boss elder lives, is a 14x14 room four blocks tall: too cramped to dodge a
 * dash or a laser in. The first time a player comes near, it is hollowed into a hall {@link #GROW} blocks wider on
 * every side and up to {@link #RAISE} blocks taller (kept under the sea surface), walled in prismarine with
 * sea-lantern bands, and flooded. The penthouse floor and its way in from below are kept.
 */
public final class ElderArena {
    static final int GROW = 5, RAISE = 5;
    private static final String DONE = "minceraft.arena_built";

    private ElderArena() {}

    /** Grow the elder's room once; the elder carries a tag so it never happens twice. */
    static void ensure(ServerLevel level, ElderGuardian g) {
        if (g.entityTags().contains(DONE)) return;
        g.addTag(DONE);
        BoundingBox room = penthouse(level, g.blockPosition());
        if (room != null) build(level, room, level.getSeaLevel() - 3);
    }

    /** The penthouse piece of the monument at {@code pos}, or null. */
    static BoundingBox penthouse(ServerLevel level, BlockPos pos) {
        StructureStart start = level.structureManager().getStructureWithPieceAt(pos, h -> h.is(BuiltinStructures.OCEAN_MONUMENT));
        if (start == null || !start.isValid()) return null;
        for (StructurePiece piece : start.getPieces()) {
            if (piece instanceof OceanMonumentPieces.OceanMonumentPenthouse) return piece.getBoundingBox();
        }
        return null;
    }

    /** The hall that {@code room} grows into: the inside volume (water), its top at most {@code maxTop}. */
    public static BoundingBox hall(BoundingBox room, int maxTop) {
        int top = Math.min(room.maxY() + RAISE, maxTop);
        return new BoundingBox(room.minX() - GROW, room.minY(), room.minZ() - GROW, room.maxX() + GROW, Math.max(room.maxY(), top), room.maxZ() + GROW);
    }

    /** Hollow out the hall around {@code room} (the penthouse's box; its floor is one below its bottom). */
    public static void build(ServerLevel level, BoundingBox room, int maxTop) {
        BoundingBox in = hall(room, maxTop);
        BlockState water = Blocks.WATER.defaultBlockState(), bricks = Blocks.PRISMARINE_BRICKS.defaultBlockState(),
                dark = Blocks.DARK_PRISMARINE.defaultBlockState(), lamp = Blocks.SEA_LANTERN.defaultBlockState();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int floor = in.minY() - 1, ceiling = in.maxY() + 1, band = in.minY() + 2;
        for (int x = in.minX() - 1; x <= in.maxX() + 1; x++) {
            for (int z = in.minZ() - 1; z <= in.maxZ() + 1; z++) {
                boolean wall = x < in.minX() || x > in.maxX() || z < in.minZ() || z > in.maxZ();
                boolean oldRoom = x >= room.minX() && x <= room.maxX() && z >= room.minZ() && z <= room.maxZ();
                boolean edge = (x - in.minX()) % 4 == 2 || (z - in.minZ()) % 4 == 2;
                for (int y = floor; y <= ceiling; y++) {
                    m.set(x, y, z);
                    BlockState put;
                    if (wall) put = y == band && edge ? lamp : (y == floor || y == ceiling || y == band + 1) ? dark : bricks;
                    else if (y == ceiling) put = (x - in.minX()) % 6 == 3 && (z - in.minZ()) % 6 == 3 ? lamp : dark;
                    else if (y == floor) {
                        if (oldRoom) continue; // keep the penthouse floor and the shaft up from the monument
                        put = (x + z) % 2 == 0 ? bricks : dark;
                    } else put = water;
                    if (level.getBlockState(m).is(Blocks.GOLD_BLOCK) || level.getBlockState(m).is(Blocks.WET_SPONGE)) continue;
                    level.setBlock(m, put, 2);
                }
            }
        }
    }
}
