package com.minceraft.mobs;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.RedstoneWallTorchBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Lightsnuffer: puts out nearby lights for a short time. Torches turn into burnt-out (unlit redstone) torches,
 * campfires and candles go out, jack o'lanterns go dark. Everything relights by itself; touching a snuffed
 * torch relights it instead of breaking it, so nothing can be duplicated.
 */
public final class Snuffer {
    private record Snuffed(ServerLevel level, BlockState original, BlockState replaced, long restoreAt) {}
    private static final Map<GlobalPos, Snuffed> SNUFFED = new HashMap<>();

    private Snuffer() {}

    public static void init() {
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) -> {
            if (!(level instanceof ServerLevel sl)) return true;
            Snuffed s = SNUFFED.remove(GlobalPos.of(sl.dimension(), pos));
            if (s == null) return true;
            sl.setBlock(pos, s.original, Block.UPDATE_CLIENTS);
            return false;
        });
    }

    static BlockState unlit(BlockState s) {
        if (s.is(Blocks.TORCH) || s.is(Blocks.SOUL_TORCH) || s.is(Blocks.COPPER_TORCH))
            return Blocks.REDSTONE_TORCH.defaultBlockState().setValue(RedstoneTorchBlock.LIT, false);
        if (s.is(Blocks.WALL_TORCH) || s.is(Blocks.SOUL_WALL_TORCH) || s.is(Blocks.COPPER_WALL_TORCH))
            return Blocks.REDSTONE_WALL_TORCH.defaultBlockState().setValue(RedstoneWallTorchBlock.LIT, false)
                    .setValue(RedstoneWallTorchBlock.FACING, s.getValue(WallTorchBlock.FACING));
        if (s.getBlock() instanceof CampfireBlock && s.getValue(CampfireBlock.LIT)) return s.setValue(CampfireBlock.LIT, false);
        if (s.getBlock() instanceof AbstractCandleBlock && s.hasProperty(AbstractCandleBlock.LIT) && s.getValue(AbstractCandleBlock.LIT))
            return s.setValue(AbstractCandleBlock.LIT, false);
        if (s.is(Blocks.JACK_O_LANTERN)) return Blocks.CARVED_PUMPKIN.defaultBlockState().setValue(CarvedPumpkinBlock.FACING, s.getValue(CarvedPumpkinBlock.FACING));
        return null;
    }

    /** Snuffs lights within {@code r} blocks for {@code ticks}. Returns how many went out. */
    public static int snuff(ServerLevel level, BlockPos center, int r, int ticks) {
        int n = 0;
        long until = level.getGameTime() + ticks;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) for (int dy = -r; dy <= r; dy++) for (int dz = -r; dz <= r; dz++) {
            m.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
            BlockState s = level.getBlockState(m);
            if (s.getLightEmission() == 0) continue;
            BlockState out = unlit(s);
            if (out == null) continue;
            GlobalPos key = GlobalPos.of(level.dimension(), m.immutable());
            if (SNUFFED.containsKey(key)) continue;
            level.setBlock(m, out, Block.UPDATE_CLIENTS);
            SNUFFED.put(key, new Snuffed(level, s, out, until));
            n++;
        }
        return n;
    }

    public static void tick(MinecraftServer server) {
        if (SNUFFED.isEmpty() || server.getTickCount() % 5 != 0) return;
        Iterator<Map.Entry<GlobalPos, Snuffed>> it = SNUFFED.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            Snuffed s = e.getValue();
            if (s.level.getGameTime() < s.restoreAt) continue;
            it.remove();
            restore(e.getKey().pos(), s);
        }
    }

    private static void restore(BlockPos pos, Snuffed s) {
        if (s.level.isLoaded(pos) && s.level.getBlockState(pos).equals(s.replaced)) s.level.setBlock(pos, s.original, Block.UPDATE_CLIENTS);
    }

    public static void restoreAll() {
        SNUFFED.forEach((k, s) -> restore(k.pos(), s));
        SNUFFED.clear();
    }
}
