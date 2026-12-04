package com.minceraft.cloud;

import com.minceraft.registry.ModBlocks;
import com.minceraft.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Cloud Boots: near Cloud Blocks (within 8) the wearer can walk on air, leaving short-lived puffs of cloud.
 * The wearer's own client holds them up (see {@code client.CloudWalk}): players move themselves, so a puff placed by
 * the server always arrives after they've already dropped past it. The puffs are the visible footing and tell the
 * server there is ground under them.
 * Anywhere, pressing jump again after a moment in the air fires an air jet upward (6 s cooldown).
 */
public final class CloudBoots {
    public static final int RANGE = 8;
    public static final int JET_COOLDOWN = 120;
    public static final double JET_SPEED = 0.7;

    /** Per-wearer tracking: last jump input, ticks since last on the ground, last Y, and the cached cloud check. */
    private static final class State {
        boolean jumpHeld;
        int airTicks;
        double lastX, lastY = Double.NaN, lastZ;
        long nearCheckedAt = Long.MIN_VALUE;
        boolean near;
    }

    private static final Map<UUID, State> STATES = new HashMap<>();

    private CloudBoots() {}

    public static void tick(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            ItemStack boots = p.getItemBySlot(EquipmentSlot.FEET);
            if (!boots.is(ModItems.CLOUD_BOOTS) || p.isSpectator() || p.getAbilities().flying) {
                STATES.remove(p.getUUID());
                continue;
            }
            ServerLevel level = (ServerLevel) p.level();
            State st = STATES.computeIfAbsent(p.getUUID(), k -> new State());
            long now = level.getGameTime();
            if (now - st.nearCheckedAt >= 10) {
                st.near = nearCloud(level, p.blockPosition());
                st.nearCheckedAt = now;
            }
            // The server never learns a player's velocity, so falling is read from how their Y changed.
            boolean first = Double.isNaN(st.lastY);
            double dy = first ? 0 : p.getY() - st.lastY;
            double vx = first ? 0 : p.getX() - st.lastX, vz = first ? 0 : p.getZ() - st.lastZ;
            st.lastX = p.getX(); st.lastY = p.getY(); st.lastZ = p.getZ();
            boolean grounded = p.onGround() || p.isInWater() || p.onClimbable();
            st.airTicks = grounded ? 0 : st.airTicks + 1;

            boolean jump = p.getLastClientInput().jump();
            // A fresh press after being airborne a few ticks: an ordinary jump (pressed on the ground) never counts.
            // (not while standing on air near clouds: there jump is just a jump)
            boolean airWalking = st.near && !p.isShiftKeyDown() && Math.abs(dy) < 0.01;
            if (jump && !st.jumpHeld && st.airTicks >= 4 && !airWalking && !p.isFallFlying() && !p.getCooldowns().isOnCooldown(boots)) {
                airJet(p, level, boots);
            }
            st.jumpHeld = jump;

            if (st.near && !p.isShiftKeyDown() && !grounded && !p.isFallFlying() && dy <= 0.01) {
                // Puffs just under the feet (their tops are flush with the block top), plus one ahead of where they walk.
                // the puff whose top (at a block top) is just under the feet, or barely above them: the client steps onto it
                int y = (int) Math.floor(p.getY() + 0.25) - 1;
                BlockPos under = BlockPos.containing(p.getX(), y, p.getZ());
                puff(level, under);
                if (vx * vx + vz * vz > 1e-4) puff(level, BlockPos.containing(p.getX() + vx * 4, y, p.getZ() + vz * 4));
                if (dy < -0.3) p.resetFallDistance();
            }
        }
    }

    private static void puff(ServerLevel level, BlockPos pos) {
        if (!level.getBlockState(pos).isAir() && !level.getBlockState(pos).is(ModBlocks.CLOUD_PUFF)) return;
        if (!level.getBlockState(pos).is(ModBlocks.CLOUD_PUFF)) {
            level.setBlockAndUpdate(pos, ModBlocks.CLOUD_PUFF.defaultBlockState());
            level.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5, 4, 0.4, 0.05, 0.4, 0.01);
        }
        level.scheduleTick(pos, ModBlocks.CLOUD_PUFF, CloudPuffBlock.LIFETIME);
    }

    private static void airJet(ServerPlayer p, ServerLevel level, ItemStack boots) {
        var v = p.getDeltaMovement();
        p.setDeltaMovement(v.x, JET_SPEED, v.z);
        // the client owns its own movement: tell it directly (this also cancels any fall speed)
        p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(p));
        p.resetFallDistance();
        p.getCooldowns().addCooldown(boots, JET_COOLDOWN);
        level.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY(), p.getZ(), 12, 0.3, 0.1, 0.3, 0.05);
        level.playSound(null, p.blockPosition(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.8f, 1.2f);
    }

    /** Is there a Cloud Block within {@link #RANGE}? Works on either side (the client runs it to walk on air). */
    public static boolean nearCloud(net.minecraft.world.level.Level level, BlockPos center) {
        // Cheap pre-check: skip the block scan unless a nearby chunk section's palette can hold cloud blocks.
        boolean maybe = false;
        for (int sx = (center.getX() - RANGE) >> 4; sx <= (center.getX() + RANGE) >> 4 && !maybe; sx++)
            for (int sz = (center.getZ() - RANGE) >> 4; sz <= (center.getZ() + RANGE) >> 4 && !maybe; sz++) {
                var chunk = level.getChunkSource().getChunkNow(sx, sz);
                if (chunk == null) continue;
                for (int sy = (center.getY() - RANGE) >> 4; sy <= (center.getY() + RANGE) >> 4; sy++) {
                    int idx = chunk.getSectionIndexFromSectionY(sy);
                    if (idx < 0 || idx >= chunk.getSectionsCount()) continue;
                    var section = chunk.getSection(idx);
                    if (!section.hasOnlyAir() && section.maybeHas(st -> st.is(ModBlocks.CLOUD_BLOCK))) { maybe = true; break; }
                }
            }
        if (!maybe) return false;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dy = -RANGE; dy <= RANGE; dy++)
            for (int dx = -RANGE; dx <= RANGE; dx++)
                for (int dz = -RANGE; dz <= RANGE; dz++) {
                    m.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (level.getBlockState(m).is(ModBlocks.CLOUD_BLOCK)) return true;
                }
        return false;
    }

    public static void forget(UUID id) { STATES.remove(id); }
}
