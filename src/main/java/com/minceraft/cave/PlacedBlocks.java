package com.minceraft.cave;

import com.minceraft.Minceraft;
import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.List;

/**
 * Remembers which blocks players placed, per chunk (saved with the chunk). Used so player-placed ore gives
 * no disturbance and cave-ins never touch builds.
 */
public final class PlacedBlocks {
    private static final Codec<LongOpenHashSet> CODEC = Codec.LONG.listOf().xmap(LongOpenHashSet::new, s -> new ArrayList<>(s));
    public static final AttachmentType<LongOpenHashSet> PLACED = AttachmentRegistry.<LongOpenHashSet>builder()
            .persistent(CODEC).initializer(LongOpenHashSet::new)
            .buildAndRegister(Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "placed_blocks"));

    private PlacedBlocks() {}

    public static void init() {
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> forget(level, pos));
    }

    public static void mark(Level level, BlockPos pos) {
        if (level.isClientSide() || !level.isLoaded(pos)) return;
        LevelChunk chunk = level.getChunkAt(pos);
        chunk.getAttachedOrCreate(PLACED).add(pos.asLong());
        chunk.markUnsaved();
    }

    public static void forget(Level level, BlockPos pos) {
        if (level.isClientSide() || !level.isLoaded(pos)) return;
        LevelChunk chunk = level.getChunkAt(pos);
        LongOpenHashSet set = chunk.getAttached(PLACED);
        if (set != null && set.remove(pos.asLong())) chunk.markUnsaved();
    }

    public static boolean isPlaced(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        LongOpenHashSet set = level.getChunkAt(pos).getAttached(PLACED);
        return set != null && set.contains(pos.asLong());
    }

    /** True if any player-placed block with a full collision shape is within {@code r} blocks (cube). */
    public static boolean anyPlacedNear(Level level, BlockPos pos, int r) {
        List<LongOpenHashSet> sets = new ArrayList<>(4);
        for (int cx = (pos.getX() - r) >> 4; cx <= (pos.getX() + r) >> 4; cx++)
            for (int cz = (pos.getZ() - r) >> 4; cz <= (pos.getZ() + r) >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                LongOpenHashSet s = level.getChunk(cx, cz).getAttached(PLACED);
                if (s != null && !s.isEmpty()) sets.add(s);
            }
        if (sets.isEmpty()) return false;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++)
            for (int dy = -r; dy <= r; dy++)
                for (int dz = -r; dz <= r; dz++) {
                    m.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
                    long key = m.asLong();
                    for (LongOpenHashSet s : sets) {
                        if (s.contains(key) && level.getBlockState(m).isCollisionShapeFullBlock(level, m)) return true;
                    }
                }
        return false;
    }
}
