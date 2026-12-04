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
 * an erupting geyser up to 40. The columns under the player and around it (a 3x3 plume) are checked every other tick.
 * Players move themselves, so the new velocity is sent straight to the gliding player's client.
 */
public final class Gliding {
    private static final int MAX_SCAN = 40;

    private Gliding() {}

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 2 != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!p.isFallFlying()) continue;
            double lift = plumeAt((ServerLevel) p.level(), p.blockPosition());
            if (lift <= 0) continue;
            Vec3 v = p.getKnownMovement(); // the server's own copy of a player's velocity is stale
            double cap = lift > 0.3 ? 1.4 : 1.0;
            if (v.y >= cap) continue;
            p.setDeltaMovement(v.x, Math.min(cap, Math.max(v.y, 0) + lift), v.z);
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(p));
            p.resetFallDistance();
        }
    }

    /** The lift a heat source gives {@code distance} blocks above it: 0 if out of range, -1 if it isn't a heat source. */
    public static double heat(BlockState s, int distance) {
        if (s.getBlock() instanceof CampfireBlock) {
            if (!s.getValue(CampfireBlock.LIT)) return 0;
            return distance <= (s.is(Blocks.SOUL_CAMPFIRE) ? 30 : 20) ? 0.24 : 0;
        }
        if (s.getBlock() instanceof PotentSulfurBlock) {
            PotentSulfurState st = s.getValue(PotentSulfurBlock.STATE);
            return (st == PotentSulfurState.ERUPTING || st == PotentSulfurState.CONTINUOUS) && distance <= MAX_SCAN ? 0.36 : 0;
        }
        return -1;
    }

    /** The strongest lift from heat below {@code pos} or the eight columns around it, so a plume is 3 blocks wide. */
    public static double plumeAt(ServerLevel level, BlockPos pos) {
        double best = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) best = Math.max(best, liftAt(level, pos.offset(dx, 0, dz)));
        return best;
    }

    /** Upward push per 2 ticks from heat straight below {@code pos}, or 0. */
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
