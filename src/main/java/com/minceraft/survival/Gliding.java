package com.minceraft.survival;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.PotentSulfurBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.PotentSulfurState;
import net.minecraft.world.phys.Vec3;

/**
 * Rising heat lifts elytra gliders: a lit campfire up to 20 blocks below, a soul campfire up to 30,
 * an erupting geyser up to 40. Only the column straight below the player is checked, every other tick.
 */
public final class Gliding {
    private static final int MAX_SCAN = 40;

    private Gliding() {}

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 2 != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!p.isFallFlying()) continue;
            double lift = liftAt((ServerLevel) p.level(), p.blockPosition());
            if (lift <= 0) continue;
            Vec3 v = p.getDeltaMovement();
            double cap = lift > 0.2 ? 1.2 : 0.8;
            if (v.y >= cap) continue;
            p.setDeltaMovement(v.x, Math.min(cap, v.y + lift), v.z);
            p.needsSync = true;
            p.resetFallDistance();
        }
    }

    /** The lift a heat source gives {@code distance} blocks above it: 0 if out of range, -1 if it isn't a heat source. */
    public static double heat(BlockState s, int distance) {
        if (s.getBlock() instanceof CampfireBlock) {
            if (!s.getValue(CampfireBlock.LIT)) return 0;
            return distance <= (s.is(Blocks.SOUL_CAMPFIRE) ? 30 : 20) ? 0.16 : 0;
        }
        if (s.getBlock() instanceof PotentSulfurBlock) {
            PotentSulfurState st = s.getValue(PotentSulfurBlock.STATE);
            return (st == PotentSulfurState.ERUPTING || st == PotentSulfurState.CONTINUOUS) && distance <= MAX_SCAN ? 0.25 : 0;
        }
        return -1;
    }

    /** Upward push per 2 ticks from heat below {@code pos}, or 0. */
    public static double liftAt(ServerLevel level, BlockPos pos) {
        BlockPos.MutableBlockPos m = pos.mutable();
        for (int d = 1; d <= MAX_SCAN; d++) {
            m.move(0, -1, 0);
            if (m.getY() < level.getMinY()) return 0;
            BlockState s = level.getBlockState(m);
            if (s.isAir()) continue;
            double heat = heat(s, d);
            if (heat >= 0) return heat;
            if (!s.getCollisionShape(level, m).isEmpty() && !s.liquid()) return 0;
            if (s.liquid()) continue; // geysers sit under a water column
        }
        return 0;
    }
}
