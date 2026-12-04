package com.minceraft.boss;

import com.minceraft.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A boss vault arena in the vault dimension: a 41x41 room with unbreakable tuff walls, floor and ceiling lamps,
 * and eight breakable tuff-brick cover pillars. Arena {@code i} sits at x = i * 512.
 */
public final class VaultArena {
    public static final int HALF = 20, HEIGHT = 15, FLOOR_Y = 64, SPACING = 512;

    private VaultArena() {}

    public static BlockPos origin(int arena) { return new BlockPos(arena * SPACING, FLOOR_Y, 0); }

    public static int arenaAt(double x) { return (int) Math.round(x / SPACING); }

    /** Build (or rebuild) the whole room, clearing anything a previous fight left. */
    public static void build(ServerLevel level, int arena) {
        BlockPos o = origin(arena);
        for (int cx = (o.getX() - HALF - 1) >> 4; cx <= (o.getX() + HALF + 1) >> 4; cx++) {
            for (int cz = (o.getZ() - HALF - 1) >> 4; cz <= (o.getZ() + HALF + 1) >> 4; cz++) level.getChunk(cx, cz);
        }
        BlockState wall = ModBlocks.VAULT_WALL.defaultBlockState(), floor = ModBlocks.VAULT_FLOOR.defaultBlockState(),
                lamp = ModBlocks.VAULT_LAMP.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = -HALF - 1; x <= HALF + 1; x++) {
            for (int z = -HALF - 1; z <= HALF + 1; z++) {
                boolean edge = Math.abs(x) == HALF + 1 || Math.abs(z) == HALF + 1;
                for (int y = -1; y <= HEIGHT + 1; y++) {
                    BlockState s;
                    if (y == -1 || edge) s = wall;
                    else if (y == 0) s = floor;
                    else if (y == HEIGHT + 1) s = (x % 5 == 0 && z % 5 == 0) ? lamp : wall;
                    else s = air;
                    m.set(o.getX() + x, o.getY() + y, o.getZ() + z);
                    if (!level.getBlockState(m).equals(s)) level.setBlock(m, s, Block.UPDATE_CLIENTS);
                }
            }
        }
        // wall lamps at head height
        for (int i = -HALF + 4; i <= HALF - 4; i += 8) {
            for (BlockPos p : new BlockPos[]{o.offset(i, 3, -HALF - 1), o.offset(i, 3, HALF + 1), o.offset(-HALF - 1, 3, i), o.offset(HALF + 1, 3, i)}) {
                level.setBlock(p, lamp, Block.UPDATE_CLIENTS);
            }
        }
        BlockState brick = Blocks.TUFF_BRICKS.defaultBlockState();
        for (int k = 0; k < 8; k++) {
            double a = Math.PI / 4 * k + Math.PI / 8;
            int px = (int) Math.round(Math.cos(a) * 12), pz = (int) Math.round(Math.sin(a) * 12);
            for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 2; dz++) for (int y = 1; y <= 4; y++) {
                level.setBlock(o.offset(px + dx, y, pz + dz), y == 4 ? Blocks.CHISELED_TUFF_BRICKS.defaultBlockState() : brick, Block.UPDATE_CLIENTS);
            }
        }
    }

    /** Phase 3: turn the outer floor ring (from {@code outer} in to {@code inner}) into wither roses on soul soil. */
    public static void shrink(ServerLevel level, int arena, int outer, int inner) {
        BlockPos o = origin(arena);
        for (int x = -HALF; x <= HALF; x++) {
            for (int z = -HALF; z <= HALF; z++) {
                int r = Math.max(Math.abs(x), Math.abs(z));
                if (r > outer || r <= inner) continue;
                BlockPos f = o.offset(x, 0, z);
                if (!level.getBlockState(f.above()).isAir()) continue; // leave pillars standing
                level.setBlock(f, Blocks.SOUL_SOIL.defaultBlockState(), Block.UPDATE_CLIENTS);
                level.setBlock(f.above(), Blocks.WITHER_ROSE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    public static boolean inside(BlockPos pos, int arena) {
        BlockPos o = origin(arena);
        return Math.abs(pos.getX() - o.getX()) <= HALF && Math.abs(pos.getZ() - o.getZ()) <= HALF
                && pos.getY() > o.getY() && pos.getY() <= o.getY() + HEIGHT;
    }
}
