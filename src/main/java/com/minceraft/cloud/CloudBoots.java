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
 * Anywhere, jumping in mid-air fires an air jet upward (6 s cooldown).
 */
public final class CloudBoots {
    public static final int RANGE = 8;
    public static final int JET_COOLDOWN = 120;

    private record State(boolean jumpHeld, long nearCheckedAt, boolean near) {}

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
            State st = STATES.getOrDefault(p.getUUID(), new State(false, Long.MIN_VALUE, false));
            long now = level.getGameTime();
            boolean near = st.near();
            if (now - st.nearCheckedAt() >= 10) {
                near = nearCloud(level, p.blockPosition());
                st = new State(st.jumpHeld(), now, near);
            }

            boolean jump = p.getLastClientInput().jump();
            if (jump && !st.jumpHeld() && !p.onGround() && !p.isFallFlying() && !p.isInWater()
                    && !p.getCooldowns().isOnCooldown(boots)) {
                airJet(p, level, boots);
            }

            if (near && !p.isShiftKeyDown() && !p.onGround() && p.getDeltaMovement().y < 0 && !p.isFallFlying()) {
                BlockPos below = BlockPos.containing(p.getX(), p.getY() - 0.3, p.getZ());
                if (level.getBlockState(below).isAir() && level.getBlockState(below.above()).isAir() || level.getBlockState(below).is(ModBlocks.CLOUD_PUFF)) {
                    puff(level, below);
                    puff(level, below.relative(p.getDirection()));
                }
            }
            STATES.put(p.getUUID(), new State(jump, st.nearCheckedAt(), near));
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
        p.setDeltaMovement(v.x, 0.85, v.z);
        p.needsSync = true;
        p.resetFallDistance();
        p.getCooldowns().addCooldown(boots, JET_COOLDOWN);
        level.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY(), p.getZ(), 12, 0.3, 0.1, 0.3, 0.05);
        level.playSound(null, p.blockPosition(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.8f, 1.2f);
    }

    private static boolean nearCloud(ServerLevel level, BlockPos center) {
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
