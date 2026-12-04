package com.minceraft.cave;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Finds exposed ore (touching air or fluid) near a point. Skips chunk sections whose palette has no ore. */
public final class OreScan {
    private static final Map<Block, Boolean> ORE_CACHE = new IdentityHashMap<>();

    private OreScan() {}

    public static boolean isOre(BlockState s) {
        return ORE_CACHE.computeIfAbsent(s.getBlock(), b -> Ores.baseValue(b.defaultBlockState()) > 0);
    }

    public static boolean exposed(ServerLevel level, BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockState s = level.getBlockState(pos.relative(d));
            if (s.isAir() || !s.getFluidState().isEmpty()) return true;
        }
        return false;
    }

    /** Exposed ore within {@code r} blocks of {@code c}, nearest first, at most {@code limit}. Only loaded chunks. */
    public static List<BlockPos> exposedOres(ServerLevel level, BlockPos c, int r, int limit) {
        List<BlockPos> found = new ArrayList<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int cx = (c.getX() - r) >> 4; cx <= (c.getX() + r) >> 4; cx++) {
            for (int cz = (c.getZ() - r) >> 4; cz <= (c.getZ() + r) >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (int sy = SectionPos.blockToSectionCoord(c.getY() - r); sy <= SectionPos.blockToSectionCoord(c.getY() + r); sy++) {
                    int idx = level.getSectionIndexFromSectionY(sy);
                    if (idx < 0 || idx >= chunk.getSectionsCount()) continue;
                    LevelChunkSection section = chunk.getSection(idx);
                    if (section.hasOnlyAir() || !section.maybeHas(OreScan::isOre)) continue;
                    for (int x = Math.max(cx << 4, c.getX() - r); x <= Math.min((cx << 4) + 15, c.getX() + r); x++) {
                        for (int z = Math.max(cz << 4, c.getZ() - r); z <= Math.min((cz << 4) + 15, c.getZ() + r); z++) {
                            for (int y = Math.max(sy << 4, c.getY() - r); y <= Math.min((sy << 4) + 15, c.getY() + r); y++) {
                                if (!isOre(section.getBlockState(x & 15, y & 15, z & 15))) continue;
                                m.set(x, y, z);
                                if (m.distSqr(c) <= (double) r * r && exposed(level, m)) found.add(m.immutable());
                            }
                        }
                    }
                }
            }
        }
        found.sort((a, b) -> Double.compare(a.distSqr(c), b.distSqr(c)));
        return found.size() > limit ? new ArrayList<>(found.subList(0, limit)) : found;
    }
}
