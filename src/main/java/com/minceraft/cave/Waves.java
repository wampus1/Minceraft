package com.minceraft.cave;

import com.minceraft.config.ModConfig;
import com.minceraft.registry.ModItems;
import com.minceraft.util.Msg;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Waves of monsters that dig up out of the cave floor around disturbed players. They always know where the
 * nearest underground player is. Survivors burrow away after 5 minutes; clearing a wave pays Deep Shards.
 */
public final class Waves {
    public static final String TAG = "minceraft.wave";
    private static final int WARN_TICKS = 40;
    private static final List<Wave> ACTIVE = new ArrayList<>();
    private static final java.util.Map<UUID, Wave> SIEGES = new java.util.HashMap<>();

    static final class Pending {
        final BlockPos floor;
        final long emergeAt;
        final EntityType<? extends Mob> type;
        boolean warned;
        Pending(BlockPos floor, long emergeAt, EntityType<? extends Mob> type) { this.floor = floor; this.emergeAt = emergeAt; this.type = type; }
    }

    public static final class Wave {
        final ServerLevel level;
        public final int stage;
        final Set<UUID> participants;
        final List<Pending> pending = new ArrayList<>();
        public final Set<UUID> mobs = new HashSet<>();
        long endsAt;
        /** The endless trickle at full disturbance: never pays out, ends when the player gets out. */
        final boolean siege;
        long nextSiegeAt;
        Wave(ServerLevel level, int stage, Set<UUID> participants, long endsAt, boolean siege) {
            this.level = level; this.stage = stage; this.participants = participants; this.endsAt = endsAt; this.siege = siege;
        }
        public int pendingCount() { return pending.size(); }
        /** Mobs climbing up out of the floor: still frozen, buried, and unhurtable. */
        final List<Rising> rising = new ArrayList<>();
        /** How many of each kind this wave has sent (pending included), for the per-wave caps. */
        final java.util.Map<EntityType<?>, Integer> sent = new java.util.HashMap<>();
    }

    record Rising(Mob mob, long start, double fromY, double toY) {}

    private Waves() {}

    public static void init() {
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!entity.entityTags().contains(TAG)) return;
            for (Wave w : ACTIVE) w.mobs.remove(entity.getUUID());
            // ordinary wave mobs sometimes leave a shard (enhanced ones have their own, better odds)
            if (entity.level() instanceof ServerLevel level && com.minceraft.mobs.EnhancedMobs.data(entity) == null
                    && level.getRandom().nextDouble() < ModConfig.get().caving.waveShardChance) {
                entity.spawnAtLocation(level, new ItemStack(ModItems.DEEP_SHARD));
            }
        });
        // still climbing out of the floor: no suffocating in it, and no hitting it before it's up
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !entity.entityTags().contains(TAG) || !rising(entity));
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity.entityTags().contains(TAG) && ACTIVE.stream().noneMatch(w -> w.mobs.contains(entity.getUUID()))) entity.discard();
        });
    }

    public static List<Wave> active() { return ACTIVE; }

    /** Is {@code p} in a wave that still has monsters coming or alive (the intense music plays)? */
    public static boolean inFight(ServerPlayer p) {
        for (Wave w : ACTIVE) if (w.participants.contains(p.getUUID()) && (!w.pending.isEmpty() || !w.mobs.isEmpty())) return true;
        return false;
    }

    /**
     * Full disturbance: a steady stream of monsters digs up around {@code p}, one every few seconds while fewer
     * than the cap are out. Called every 10 ticks; {@code on=false} ends it and the rest burrow away.
     */
    public static void siege(ServerPlayer p, boolean on) {
        Wave w = SIEGES.get(p.getUUID());
        if (!on) {
            if (w != null) { w.endsAt = 0; SIEGES.remove(p.getUUID()); }
            return;
        }
        ServerLevel level = (ServerLevel) p.level();
        long now = level.getGameTime();
        ModConfig.Caving c = ModConfig.get().caving;
        if (w == null || w.level != level) {
            if (w != null) w.endsAt = 0;
            w = new Wave(level, 4, new HashSet<>(Set.of(p.getUUID())), Long.MAX_VALUE, true);
            w.nextSiegeAt = now + 40;
            SIEGES.put(p.getUUID(), w);
            ACTIVE.add(w);
        }
        if (now < w.nextSiegeAt) return;
        w.nextSiegeAt = now + c.siegeIntervalSeconds * 20L;
        if (w.pending.size() + w.mobs.size() >= c.siegeCap) return;
        for (BlockPos spot : pickSpots(level, p.blockPosition(), 1, level.getRandom())) {
            w.pending.add(new Pending(spot, now + WARN_TICKS, pickType(w, level.getRandom(), 4, p.getY())));
        }
    }

    public static int waveSize(int stage, int players) {
        ModConfig.Caving c = ModConfig.get().caving;
        return c.waveBaseMobs + c.waveMobsPerStage * stage + c.waveMobsPerExtraPlayer * Math.max(0, players - 1);
    }

    public static Wave start(ServerLevel level, ServerPlayer trigger, int stage) {
        ModConfig.Caving c = ModConfig.get().caving;
        List<ServerPlayer> group = Disturbance.undergroundNear(level, trigger.blockPosition(), c.shareRadius);
        if (!group.contains(trigger)) group.add(trigger);
        Set<UUID> ids = new HashSet<>();
        for (ServerPlayer p : group) ids.add(p.getUUID());
        long now = level.getGameTime();
        Wave wave = new Wave(level, stage, ids, now + c.waveBurrowMinutes * 60L * 20L, false);
        int size = waveSize(stage, group.size());
        List<BlockPos> spots = pickSpots(level, trigger.blockPosition(), size, level.getRandom());
        int spread = Math.max(1, c.waveSpreadSeconds * 20 - WARN_TICKS);
        int heard = 0; // Keen Ears: the first mobs are heard digging earlier
        for (ServerPlayer p : group) heard = Math.max(heard, com.minceraft.boon.Boons.waveWarningTicks(p));
        for (int i = 0; i < spots.size(); i++) {
            long at = now + WARN_TICKS + heard + (long) spread * i / Math.max(1, spots.size());
            wave.pending.add(new Pending(spots.get(i), at, pickType(wave, level.getRandom(), stage, trigger.getY())));
        }
        ACTIVE.add(wave);
        for (ServerPlayer p : group) {
            // A distant horn, deeper with each wave, and the sound of things digging toward you.
            com.minceraft.util.Fx.hear(p, SoundEvents.RAID_HORN, p.position().add(p.getLookAngle().scale(-12)), 0.5f + 0.15f * stage, 1.25f - 0.12f * stage);
            level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_DIG, SoundSource.HOSTILE, 1.0f, 0.6f);
            Disturbance.dust(p, 20 + 15 * stage);
            Disturbance.shake(p, 0.6f);
        }
        return wave;
    }

    /** A random wave mob, rerolled past any kind the wave has already sent its cap of. */
    public static EntityType<? extends Mob> pickType(Wave w, RandomSource r, int stage, double y) {
        ModConfig.Caving c = ModConfig.get().caving;
        EntityType<? extends Mob> t = EntityTypes.ZOMBIE;
        for (int i = 0; i < 12; i++) {
            t = rollType(r, stage, y);
            boolean skeleton = t == EntityTypes.SKELETON || t == EntityTypes.STRAY;
            if (skeleton && sent(w, EntityTypes.SKELETON) + sent(w, EntityTypes.STRAY) >= c.waveMaxSkeletons) continue;
            if (t == EntityTypes.WITCH && sent(w, EntityTypes.WITCH) >= c.waveMaxWitches) continue;
            break;
        }
        if ((t == EntityTypes.SKELETON || t == EntityTypes.STRAY) && sent(w, EntityTypes.SKELETON) + sent(w, EntityTypes.STRAY) >= c.waveMaxSkeletons) t = EntityTypes.ZOMBIE;
        if (t == EntityTypes.WITCH && sent(w, EntityTypes.WITCH) >= c.waveMaxWitches) t = EntityTypes.ZOMBIE;
        w.sent.merge(t, 1, Integer::sum);
        return t;
    }

    private static int sent(Wave w, EntityType<?> t) { return w.sent.getOrDefault(t, 0); }

    private static EntityType<? extends Mob> rollType(RandomSource r, int stage, double y) {
        int roll = r.nextInt(100);
        if (stage >= 2 && roll < 8) return EntityTypes.WITCH;
        if (roll < 35) return y < 0 && stage >= 3 && r.nextBoolean() ? EntityTypes.HUSK : EntityTypes.ZOMBIE;
        if (roll < 60) return stage >= 3 && r.nextInt(3) == 0 ? EntityTypes.STRAY : EntityTypes.SKELETON;
        if (roll < 75) return EntityTypes.SPIDER;
        if (roll < 88) return EntityTypes.CAVE_SPIDER;
        return EntityTypes.CREEPER;
    }

    /** Floor spots 12-40 blocks away, at least 6 apart, with two blocks of headroom. */
    static List<BlockPos> pickSpots(ServerLevel level, BlockPos center, int count, RandomSource r) {
        ModConfig.Caving c = ModConfig.get().caving;
        List<BlockPos> out = new ArrayList<>();
        for (int attempt = 0; attempt < count * 25 && out.size() < count; attempt++) {
            double a = r.nextDouble() * Math.PI * 2;
            double d = c.waveMinDistance + r.nextDouble() * (c.waveMaxDistance - c.waveMinDistance);
            int x = center.getX() + (int) Math.round(Math.cos(a) * d);
            int z = center.getZ() + (int) Math.round(Math.sin(a) * d);
            BlockPos found = null;
            for (int dy = 0; dy <= 10 && found == null; dy++) {
                for (int sign : new int[]{1, -1}) {
                    BlockPos p = new BlockPos(x, center.getY() + dy * sign, z);
                    if (standable(level, p)) { found = p; break; }
                }
            }
            if (found == null) continue;
            boolean apart = true;
            for (BlockPos o : out) if (o.distSqr(found) < 36) { apart = false; break; }
            if (apart) out.add(found);
        }
        return out;
    }

    static boolean standable(ServerLevel level, BlockPos p) {
        if (!level.isLoaded(p)) return false;
        BlockState below = level.getBlockState(p.below());
        return below.isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)
                && level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getFluidState(p).isEmpty()
                && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty();
    }

    public static void tick(MinecraftServer server) {
        if (ACTIVE.isEmpty()) return;
        Iterator<Wave> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Wave w = it.next();
            long now = w.level.getGameTime();
            Iterator<Pending> pi = w.pending.iterator();
            while (pi.hasNext()) {
                Pending p = pi.next();
                BlockState floor = w.level.getBlockState(p.floor.below());
                if (now >= p.emergeAt - WARN_TICKS && now < p.emergeAt) {
                    if (!p.warned) {
                        p.warned = true;
                        w.level.playSound(null, p.floor, floor.getSoundType().getBreakSound(), SoundSource.HOSTILE, 1.0f, 0.5f);
                    }
                    if (now % 5 == 0) {
                        w.level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, floor), p.floor.getX() + 0.5, p.floor.getY() + 0.05,
                                p.floor.getZ() + 0.5, 6, 0.35, 0.02, 0.35, 0.05);
                    }
                }
                if (now >= p.emergeAt) {
                    pi.remove();
                    emerge(w, p, floor);
                }
            }
            tickRising(w, now);
            if (now % 20 == 0) retarget(w);
            if (w.siege && now < w.endsAt) continue;
            if (!w.siege && w.pending.isEmpty() && w.mobs.isEmpty()) {
                reward(w);
                it.remove();
            } else if (now >= w.endsAt) {
                burrow(w);
                it.remove();
            }
        }
    }

    /**
     * The mob starts buried under {@code p.floor} and climbs out over {@code waveRiseTicks}: frozen, unhurtable and
     * passing through the floor until it stands on it, while the ground cracks and spits dirt around it.
     */
    private static Mob emerge(Wave w, Pending p, BlockState floor) {
        ServerLevel level = w.level;
        Mob mob = p.type.create(level, EntitySpawnReason.EVENT);
        if (mob == null) return null;
        double x = p.floor.getX() + 0.5, z = p.floor.getZ() + 0.5, top = p.floor.getY();
        mob.snapTo(x, top, z, level.getRandom().nextFloat() * 360f, 0f);
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(p.floor), EntitySpawnReason.EVENT, null);
        AttributeInstance follow = mob.getAttribute(Attributes.FOLLOW_RANGE);
        if (follow != null && follow.getBaseValue() < 64) follow.setBaseValue(64);
        mob.addTag(TAG);
        mob.setPersistenceRequired();
        double buried = top - mob.getBbHeight() - 0.1;
        mob.snapTo(x, buried, z, mob.getYRot(), 0f);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.noPhysics = true;
        // counted before it's added: the load hook discards wave mobs that no wave owns
        w.mobs.add(mob.getUUID());
        if (!level.addFreshEntity(mob)) { w.mobs.remove(mob.getUUID()); return null; }
        w.rising.add(new Rising(mob, level.getGameTime(), buried, top));
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, floor), x, top + 0.1, z, 25, 0.4, 0.1, 0.4, 0.15);
        level.playSound(null, p.floor, SoundEvents.WARDEN_DIG, SoundSource.HOSTILE, 0.8f, 1.3f);
        return mob;
    }

    private static void tickRising(Wave w, long now) {
        int ticks = Math.max(1, ModConfig.get().caving.waveRiseTicks);
        Iterator<Rising> it = w.rising.iterator();
        while (it.hasNext()) {
            Rising r = it.next();
            Mob mob = r.mob();
            if (mob.isRemoved()) { it.remove(); continue; }
            double f = Math.min(1, (now - r.start()) / (double) ticks);
            double eased = 1 - (1 - f) * (1 - f);
            mob.setPos(mob.getX(), r.fromY() + (r.toY() - r.fromY()) * eased, mob.getZ());
            mob.setDeltaMovement(Vec3.ZERO);
            BlockPos under = BlockPos.containing(mob.getX(), r.toY() - 0.5, mob.getZ());
            BlockState floor = w.level.getBlockState(under);
            if (now % 3 == 0 && !floor.isAir()) {
                w.level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, floor), mob.getX(), r.toY() + 0.05, mob.getZ(), 5, 0.35, 0.02, 0.35, 0.08);
                if (now % 9 == 0) w.level.playSound(null, under, floor.getSoundType().getHitSound(), SoundSource.HOSTILE, 0.8f, 0.6f);
            }
            if (f >= 1) {
                mob.setNoAi(false);
                mob.setNoGravity(false);
                mob.noPhysics = false;
                w.level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, floor.isAir() ? net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState() : floor),
                        mob.getX(), r.toY() + 0.2, mob.getZ(), 15, 0.4, 0.2, 0.4, 0.12);
                it.remove();
            }
        }
    }

    /** Is {@code mob} still climbing out of the floor? */
    public static boolean rising(Entity mob) {
        for (Wave w : ACTIVE) for (Rising r : w.rising) if (r.mob() == mob) return true;
        return false;
    }

    private static void retarget(Wave w) {
        for (UUID id : w.mobs) {
            Entity e = w.level.getEntity(id);
            if (!(e instanceof Mob mob) || !mob.isAlive()) continue;
            ServerPlayer best = null;
            double bestD = 64 * 64;
            for (ServerPlayer p : w.level.players()) {
                if (!Disturbance.isUnderground(p) || p.isCreative()) continue;
                double d = p.distanceToSqr(mob);
                if (d < bestD) { bestD = d; best = p; }
            }
            if (best != null && mob.getTarget() != best) mob.setTarget(best);
        }
    }

    private static void reward(Wave w) {
        for (UUID id : w.participants) {
            ServerPlayer p = w.level.getServer().getPlayerList().getPlayer(id);
            if (p == null) continue;
            Msg.give(p, new ItemStack(ModItems.DEEP_SHARD, com.minceraft.boon.Boons.waveShards(p, w.stage)));
            // Quiet again: a resonant chord and the shards glinting as they land.
            w.level.playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1f, 1.2f);
            com.minceraft.util.Fx.hear(p, SoundEvents.NOTE_BLOCK_CHIME, p.getEyePosition(), 0.7f, 1.0f);
            com.minceraft.util.Fx.hear(p, SoundEvents.NOTE_BLOCK_CHIME, p.getEyePosition(), 0.7f, 1.26f);
            com.minceraft.util.Fx.burst(w.level, net.minecraft.core.particles.ParticleTypes.END_ROD, p.position().add(0, 1.2, 0), 10 + 5 * w.stage, 0.5, 0.05);
        }
    }

    private static void burrow(Wave w) {
        for (UUID id : w.mobs) {
            Entity e = w.level.getEntity(id);
            if (e == null) continue;
            BlockState floor = w.level.getBlockState(e.blockPosition().below());
            w.level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, floor), e.getX(), e.getY() + 0.2, e.getZ(), 20, 0.4, 0.3, 0.4, 0.1);
            w.level.playSound(null, e.blockPosition(), SoundEvents.WARDEN_DIG, SoundSource.HOSTILE, 0.6f, 1.5f);
            e.discard();
        }
    }

    public static void clear() {
        for (Wave w : ACTIVE) for (UUID id : w.mobs) { Entity e = w.level.getEntity(id); if (e != null) e.discard(); }
        ACTIVE.clear();
        SIEGES.clear();
    }
}
