package com.minceraft.boss;

import com.minceraft.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;

/**
 * A boss vault: a 29x29 trial-chamber hall dug in beside its trial chamber, reached by a short corridor and shut by a
 * portcullis under an ominous-vault lock. Everything is built from warded blocks (tuff, copper, copper bulbs) that
 * look like the chamber's own but can't be mined. Coordinates are relative to {@code origin}, the centre floor block;
 * {@code toGate} points from the centre to the gate wall.
 */
public final class VaultArena {
    public static final int HALF = 14, HEIGHT = 12, WALL = HALF + 1, GATE_H = 4, LOCK_Y = 5;

    private VaultArena() {}

    /** Inside the hall (above the floor, below the ceiling, within the walls). */
    public static boolean inside(BlockPos pos, BlockPos origin) {
        return Math.abs(pos.getX() - origin.getX()) <= HALF && Math.abs(pos.getZ() - origin.getZ()) <= HALF
                && pos.getY() > origin.getY() && pos.getY() <= origin.getY() + HEIGHT;
    }

    /** The whole hall with its walls, floor and ceiling. */
    public static BoundingBox shell(BlockPos o) {
        return new BoundingBox(o.getX() - WALL, o.getY() - 1, o.getZ() - WALL, o.getX() + WALL, o.getY() + HEIGHT + 1, o.getZ() + WALL);
    }

    public static BlockPos lock(BlockPos o, Direction toGate) { return o.relative(toGate, WALL).above(LOCK_Y); }

    /** The portcullis blocks, bottom row first. */
    public static List<BlockPos> gate(BlockPos o, Direction toGate) {
        Direction side = toGate.getClockWise();
        BlockPos w = o.relative(toGate, WALL);
        List<BlockPos> out = new ArrayList<>();
        for (int y = 1; y <= GATE_H; y++) for (int l = -1; l <= 1; l++) out.add(w.relative(side, l).above(y));
        return out;
    }

    public static BlockState portcullis(Direction toGate) {
        return ModBlocks.VAULT_PORTCULLIS.defaultBlockState().setValue(VaultPortcullisBlock.AXIS, toGate.getClockWise().getAxis());
    }

    // ---------------- the hall ----------------

    /** Build (or restore) the hall: walls, floor, cover, a shut gate and dark lamps. Clears what a fight left. */
    public static void build(ServerLevel level, BlockPos o, Direction toGate) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = -WALL; x <= WALL; x++) {
            for (int z = -WALL; z <= WALL; z++) {
                for (int y = -1; y <= HEIGHT + 1; y++) {
                    m.set(o.getX() + x, o.getY() + y, o.getZ() + z);
                    BlockState s = hallBlock(x, y, z, toGate);
                    if (!level.getBlockState(m).equals(s)) level.setBlock(m, s, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private static BlockState b(Block block) { return block.defaultBlockState(); }

    private static BlockState lamp(boolean lit) { return ModBlocks.VAULT_LAMP.defaultBlockState().setValue(VaultLampBlock.LIT, lit); }

    /** What belongs at hall coordinates {@code x, y, z} (gate wall toward {@code toGate}). */
    static BlockState hallBlock(int x, int y, int z, Direction toGate) {
        int ax = Math.abs(x), az = Math.abs(z), r = Math.max(ax, az);
        double d = Math.sqrt(x * x + z * z);
        if (y == -1) return b(ModBlocks.VAULT_WALL);
        // the gate wall: posts, the portcullis, a copper lintel with the lock in it
        int along = toGate.getStepX() * x + toGate.getStepZ() * z;
        int lateral = toGate.getClockWise().getStepX() * x + toGate.getClockWise().getStepZ() * z;
        if (along == WALL && Math.abs(lateral) <= 2 && y >= 1 && y <= LOCK_Y + 1) {
            if (Math.abs(lateral) == 2) return b(ModBlocks.VAULT_CHISELED_TUFF_BRICKS);
            if (y <= GATE_H) return portcullis(toGate);
            if (y == LOCK_Y) return lateral == 0 ? ModBlocks.BOSS_VAULT_GATE.defaultBlockState().setValue(VaultGateBlock.FACING, toGate) : b(ModBlocks.VAULT_CHISELED_COPPER);
            return b(ModBlocks.VAULT_CUT_COPPER);
        }
        if (r == WALL) { // outer walls
            int w = ax == WALL ? z : x;
            if (ax == WALL && az == WALL) return b(ModBlocks.VAULT_CHISELED_TUFF_BRICKS);
            if (y == 0 || y == HEIGHT + 1) return b(ModBlocks.VAULT_WALL);
            if (y == 1) return b(ModBlocks.VAULT_CHISELED_TUFF);
            if (y == HEIGHT) return b(ModBlocks.VAULT_CUT_COPPER);
            if (Math.floorMod(w, 5) == 0) return (y == 4 || y == 9) ? lamp(false) : b(ModBlocks.VAULT_CHISELED_TUFF_BRICKS);
            if (y == 6) return b(ModBlocks.VAULT_CHISELED_TUFF);
            return b(ModBlocks.VAULT_WALL);
        }
        if (y == 0) { // the floor: polished tuff tiles, a copper cross and the summoning circle
            if (d <= 2.5) return b(ModBlocks.VAULT_CHISELED_COPPER);
            if (d <= 3.6) return b(ModBlocks.VAULT_CHISELED_TUFF_BRICKS);
            if (x == 0 || z == 0) return b(ModBlocks.VAULT_CUT_COPPER);
            if (r >= HALF - 1) return b(ModBlocks.VAULT_WALL);
            if (x % 4 == 0 && z % 4 == 0) return b(ModBlocks.VAULT_CHISELED_TUFF);
            return b(ModBlocks.VAULT_FLOOR);
        }
        if (y == HEIGHT + 1) { // ceiling
            if (d <= 2.5) return b(ModBlocks.VAULT_CHISELED_COPPER);
            if (d <= 4) return b(ModBlocks.VAULT_CUT_COPPER);
            if (x % 6 == 0 && z % 6 == 0) return lamp(false);
            return b(ModBlocks.VAULT_WALL);
        }
        // corner columns, each with a bulb
        if (ax >= HALF - 1 && az >= HALF - 1) return y == 6 && ax == HALF - 1 && az == HALF - 1 ? lamp(false) : b(ModBlocks.VAULT_CHISELED_TUFF_BRICKS);
        // a copper-grate gallery around the walls
        if (y == 7 && r == HALF) return b(ModBlocks.VAULT_GRATE);
        // eight cover pillars the Wither's skulls wear away
        if (y <= 4 && isCover(x, z)) return b(ModBlocks.VAULT_COVER);
        return Blocks.AIR.defaultBlockState();
    }

    private static boolean isCover(int x, int z) {
        for (int k = 0; k < 8; k++) {
            double a = Math.PI / 4 * k + Math.PI / 8;
            int px = (int) Math.round(Math.cos(a) * 8.5) - (Math.cos(a) < 0 ? 1 : 0), pz = (int) Math.round(Math.sin(a) * 8.5) - (Math.sin(a) < 0 ? 1 : 0);
            if (x >= px && x <= px + 1 && z >= pz && z <= pz + 1) return true;
        }
        return false;
    }

    /** All the hall's lamps, nearest the gate first. */
    public static List<BlockPos> lamps(BlockPos o, Direction toGate) {
        List<BlockPos> out = new ArrayList<>();
        for (int x = -WALL; x <= WALL; x++) for (int z = -WALL; z <= WALL; z++) for (int y = 0; y <= HEIGHT + 1; y++) {
            if (hallBlock(x, y, z, toGate).is(ModBlocks.VAULT_LAMP)) out.add(o.offset(x, y, z));
        }
        BlockPos g = o.relative(toGate, WALL);
        out.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(g)));
        return out;
    }

    /** Phase 3: wither the floor from {@code outer} in to {@code inner} into soul soil sprouting wither roses. */
    public static void shrink(ServerLevel level, BlockPos o, int outer, int inner) {
        for (int x = -HALF; x <= HALF; x++) {
            for (int z = -HALF; z <= HALF; z++) {
                int r = Math.max(Math.abs(x), Math.abs(z));
                if (r > outer || r <= inner) continue;
                BlockPos f = o.offset(x, 0, z);
                if (!level.getBlockState(f.above()).isAir()) continue; // leave pillars and columns standing
                level.setBlock(f, Blocks.SOUL_SOIL.defaultBlockState(), Block.UPDATE_CLIENTS);
                level.setBlock(f.above(), Blocks.WITHER_ROSE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    // ---------------- the corridor ----------------

    /**
     * The corridor from the gate wall back to the chamber: 3 wide, 5 tall, polished tuff with a copper line, lit by
     * bulbs. Runs {@code length} blocks from the gate wall; the last block only opens the way (it is the chamber's wall).
     */
    public static void corridor(ServerLevel level, BlockPos o, Direction toGate, int length) {
        Direction side = toGate.getClockWise();
        BlockPos w = o.relative(toGate, WALL);
        for (int t = 1; t <= length; t++) {
            BlockPos c = w.relative(toGate, t);
            boolean mouth = t == length;
            for (int l = -2; l <= 2; l++) {
                for (int y = 0; y <= 6; y++) {
                    BlockPos p = c.relative(side, l).above(y);
                    boolean in = Math.abs(l) <= 1 && y >= 1 && y <= 5;
                    BlockState s;
                    if (in) s = Blocks.AIR.defaultBlockState();
                    else if (mouth) continue; // don't wall off the chamber
                    else if (y == 0) s = l == 0 ? b(ModBlocks.VAULT_CUT_COPPER) : b(ModBlocks.VAULT_FLOOR);
                    else if (y == 6) s = l == 0 && t % 4 == 2 ? lamp(true) : b(ModBlocks.VAULT_WALL);
                    else if (Math.abs(l) == 2 && t % 4 == 0) s = y == 3 ? lamp(true) : b(ModBlocks.VAULT_CHISELED_TUFF_BRICKS);
                    else s = y == 1 ? b(ModBlocks.VAULT_CHISELED_TUFF) : b(ModBlocks.VAULT_WALL);
                    level.setBlock(p, s, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    /** Whether {@code pos} is a corridor block (walls included). */
    public static boolean inCorridor(BlockPos pos, BlockPos o, Direction toGate, int length) {
        Direction side = toGate.getClockWise();
        BlockPos d = pos.subtract(o);
        int along = toGate.getStepX() * d.getX() + toGate.getStepZ() * d.getZ();
        int lateral = side.getStepX() * d.getX() + side.getStepZ() * d.getZ();
        return along > WALL && along < WALL + length && Math.abs(lateral) <= 2 && d.getY() >= 0 && d.getY() <= 6;
    }
}
