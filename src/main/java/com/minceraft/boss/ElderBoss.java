package com.minceraft.boss;

import com.minceraft.mixin.MobGoalsAccessor;
import com.minceraft.util.Msg;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The reworked Elder Guardian: one per monument (the core room's), 400 health (+50% per extra player), a boss bar,
 * a telegraphed dash, a block-piercing laser, a wall-bouncing prismatic laser below half health, and four guardians
 * summoned at two thirds.
 */
public final class ElderBoss implements Bosses.Controller {
    static final double BASE_HEALTH = 400, PER_PLAYER = 0.5, RANGE = 48;
    private static final int LASER_CHARGE = 40, PRISM_PREVIEW = 20, DASH_WINDUP = 20, DASH_TIME = 12;

    private enum Attack { NONE, LASER, PRISM, DASH }

    private final ElderGuardian g;
    private final ServerBossEvent bar;
    private Attack attack = Attack.NONE;
    private long attackStart, nextLaser, nextPrism, nextDash;
    private ServerPlayer target;
    private Vec3 aim;
    private List<Vec3> path = List.of();
    private final Set<UUID> hitThisAttack = new HashSet<>();
    private boolean summoned;

    ElderBoss(ElderGuardian g) {
        this.g = g;
        this.bar = new ServerBossEvent(g.getUUID(), g.getDisplayName(), BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.NOTCHED_10);
        ((MobGoalsAccessor) g).minceraft$goals().removeAllGoals(goal -> goal.getClass().getSimpleName().equals("GuardianAttackGoal"));
        long now = g.level().getGameTime();
        nextLaser = now + 60;
        nextDash = now + 140;
        nextPrism = now + 200;
    }

    /** Monuments spawn three elders; only the one in the core room (nearest the centre) stays. */
    static boolean isWingElder(ServerLevel level, ElderGuardian g) {
        StructureStart start = level.structureManager().getStructureWithPieceAt(g.blockPosition(), h -> h.is(BuiltinStructures.OCEAN_MONUMENT));
        if (start == null || !start.isValid()) return false;
        BlockPos c = start.getBoundingBox().getCenter();
        double dx = g.getX() - c.getX(), dz = g.getZ() - c.getZ();
        return dx * dx + dz * dz > 14 * 14;
    }

    @Override
    public boolean tick(ServerLevel level, long now) {
        if (!g.isAlive() || g.isRemoved()) { bar.removeAllPlayers(); return false; }
        List<ServerPlayer> players = BossUtil.playersNear(g, RANGE);
        BossUtil.syncBar(bar, players);
        bar.setProgress(g.getHealth() / g.getMaxHealth());
        if (now % 100 == 0 && !players.isEmpty()) BossUtil.scaleHealth(g, BASE_HEALTH, PER_PLAYER, players.size());
        if (players.isEmpty()) { attack = Attack.NONE; return true; }
        ElderArena.ensure(level, g);
        float ratio = g.getHealth() / g.getMaxHealth();
        if (!summoned && ratio <= 0.66f) summon(level);
        boolean fast = ratio <= 0.33f;
        switch (attack) {
            case NONE -> choose(level, now, players, ratio, fast);
            case LASER -> laser(level, now);
            case PRISM -> prism(level, now);
            case DASH -> dash(level, now);
        }
        return true;
    }

    @Override
    public void discard() { bar.removeAllPlayers(); }

    private void choose(ServerLevel level, long now, List<ServerPlayer> players, float ratio, boolean fast) {
        target = null;
        double best = 24 * 24;
        for (ServerPlayer p : players) {
            double d = p.distanceToSqr(g);
            if (d < best && g.hasLineOfSight(p)) { best = d; target = p; }
        }
        if (target == null) return;
        hitThisAttack.clear();
        attackStart = now;
        if (ratio <= 0.5f && now >= nextPrism) {
            attack = Attack.PRISM;
            path = prismPath(level, g.getEyePosition(), target.getEyePosition().subtract(g.getEyePosition()).normalize());
            nextPrism = now + (fast ? 140 : 220);
            level.playSound(null, g.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 1.5f, 1.8f);
        } else if (now >= nextLaser) {
            attack = Attack.LASER;
            nextLaser = now + (fast ? 90 : 140);
            level.playSound(null, g.blockPosition(), SoundEvents.GUARDIAN_ATTACK, SoundSource.HOSTILE, 2f, 0.7f);
        } else if (now >= nextDash && g.isInWater() && target.isInWater()) {
            attack = Attack.DASH;
            nextDash = now + (fast ? 110 : 200);
        }
    }

    // ---- Piercing laser: charges 2 s, then breaks through up to 3 non-monument blocks ----

    private void laser(ServerLevel level, long now) {
        long t = now - attackStart;
        if (target == null || !target.isAlive()) { attack = Attack.NONE; return; }
        Vec3 eye = g.getEyePosition();
        if (t < LASER_CHARGE) {
            aim = target.getEyePosition();
            g.getLookControl().setLookAt(target, 90, 90);
            g.setDeltaMovement(g.getDeltaMovement().scale(0.5));
            if (t % 2 == 0) {
                float f = (float) t / LASER_CHARGE;
                BossUtil.line(level, new DustParticleOptions(0x40E0FF, 0.6f + f), eye, aim, 0.7);
            }
            return;
        }
        Vec3 dir = aim.subtract(eye).normalize();
        Vec3 end = eye.add(dir.scale(32));
        Vec3 from = eye;
        int broken = 0;
        for (int i = 0; i < 8; i++) {
            BlockHitResult hit = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, g));
            if (hit.getType() == HitResult.Type.MISS) break;
            BlockState s = level.getBlockState(hit.getBlockPos());
            if (broken >= 3 || isMonument(s) || s.getDestroySpeed(level, hit.getBlockPos()) < 0) { end = hit.getLocation(); break; }
            level.destroyBlock(hit.getBlockPos(), true, g);
            broken++;
            from = hit.getLocation().add(dir.scale(0.05));
        }
        BossUtil.line(level, ParticleTypes.END_ROD, eye, end, 0.5);
        level.playSound(null, g.blockPosition(), SoundEvents.GUARDIAN_ATTACK, SoundSource.HOSTILE, 2f, 1.6f);
        for (ServerPlayer p : BossUtil.playersNear(g, 40)) {
            if (BossUtil.hits(p, eye, end, 0.9)) p.hurtServer(level, level.damageSources().indirectMagic(g, g), 10f);
        }
        attack = Attack.NONE;
    }

    private static boolean isMonument(BlockState s) {
        return s.is(Blocks.PRISMARINE) || s.is(Blocks.PRISMARINE_BRICKS) || s.is(Blocks.DARK_PRISMARINE) || s.is(Blocks.SEA_LANTERN)
                || s.is(Blocks.GOLD_BLOCK) || s.is(Blocks.WET_SPONGE) || s.is(Blocks.SPONGE);
    }

    // ---- Prismatic laser: bounces off walls up to 4 times, path shown for 1 s ----

    public static List<Vec3> prismPath(ServerLevel level, Vec3 start, Vec3 dir) {
        List<Vec3> pts = new ArrayList<>();
        pts.add(start);
        Vec3 from = start;
        for (int bounce = 0; bounce <= 4; bounce++) {
            Vec3 to = from.add(dir.scale(32));
            BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.MISS) { pts.add(to); break; }
            pts.add(hit.getLocation());
            Direction face = hit.getDirection();
            dir = switch (face.getAxis()) {
                case X -> new Vec3(-dir.x, dir.y, dir.z);
                case Y -> new Vec3(dir.x, -dir.y, dir.z);
                case Z -> new Vec3(dir.x, dir.y, -dir.z);
            };
            from = hit.getLocation().add(dir.scale(0.05));
        }
        return pts;
    }

    private static final int[] PRISM_COLORS = {0xFF5555, 0xFFAA00, 0xFFFF55, 0x55FF55, 0x55FFFF, 0x5555FF, 0xFF55FF};

    private void prism(ServerLevel level, long now) {
        long t = now - attackStart;
        g.setDeltaMovement(g.getDeltaMovement().scale(0.5));
        if (t < PRISM_PREVIEW) {
            if (t % 3 == 0) {
                for (int i = 0; i + 1 < path.size(); i++) {
                    BossUtil.line(level, new DustParticleOptions(PRISM_COLORS[i % PRISM_COLORS.length], 0.8f), path.get(i), path.get(i + 1), 0.8);
                }
            }
            return;
        }
        level.playSound(null, g.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 2f, 0.6f);
        for (int i = 0; i + 1 < path.size(); i++) {
            Vec3 a = path.get(i), b = path.get(i + 1);
            BossUtil.line(level, ParticleTypes.END_ROD, a, b, 0.4);
            for (ServerPlayer p : BossUtil.playersNear(g, 60)) {
                if (hitThisAttack.contains(p.getUUID()) || !BossUtil.hits(p, a, b, 0.9)) continue;
                hitThisAttack.add(p.getUUID());
                p.hurtServer(level, level.damageSources().indirectMagic(g, g), 8f);
            }
        }
        attack = Attack.NONE;
    }

    // ---- Dash: 1 s wind-up (glow, rising hum), then a lunge that hits for 8 ----

    private void dash(ServerLevel level, long now) {
        long t = now - attackStart;
        if (target == null || !target.isAlive()) { attack = Attack.NONE; return; }
        if (t < DASH_WINDUP) {
            g.setDeltaMovement(Vec3.ZERO);
            g.getLookControl().setLookAt(target, 90, 90);
            if (t % 4 == 0) {
                level.playSound(null, g.blockPosition(), SoundEvents.GUARDIAN_AMBIENT, SoundSource.HOSTILE, 1.5f, 0.6f + t * 0.07f);
                Vec3 e = g.getEyePosition();
                level.sendParticles(ParticleTypes.GLOW, e.x, e.y, e.z, 4, 0.3, 0.3, 0.3, 0.02);
            }
            if (t == DASH_WINDUP - 1) aim = target.position().add(0, target.getBbHeight() / 2, 0).subtract(g.position()).normalize();
            return;
        }
        if (t < DASH_WINDUP + DASH_TIME) {
            g.setDeltaMovement(aim.scale(1.3));
            g.syncVelocity = true;
            level.sendParticles(ParticleTypes.BUBBLE, g.getX(), g.getY() + 0.8, g.getZ(), 6, 0.5, 0.5, 0.5, 0.05);
            for (ServerPlayer p : BossUtil.playersNear(g, 3)) {
                if (hitThisAttack.add(p.getUUID())) {
                    p.hurtServer(level, level.damageSources().mobAttack(g), 8f);
                    p.push(aim.x * 1.2, 0.4, aim.z * 1.2);
                    p.syncVelocity = true;
                }
            }
            return;
        }
        attack = Attack.NONE;
    }

    private void summon(ServerLevel level) {
        summoned = true;
        level.playSound(null, g.blockPosition(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 2f, 0.8f);
        for (int i = 0; i < 4; i++) {
            Guardian minion = EntityTypes.GUARDIAN.create(level, EntitySpawnReason.MOB_SUMMONED);
            if (minion == null) continue;
            double a = Math.PI / 2 * i;
            minion.setPos(g.getX() + Math.cos(a) * 3, g.getY(), g.getZ() + Math.sin(a) * 3);
            minion.addTag(com.minceraft.mobs.EnhancedData.NO_ENHANCE);
            level.addFreshEntity(minion);
        }
        // The elder's ghostly face looms at everyone nearby as it calls its brood.
        for (ServerPlayer p : BossUtil.playersNear(g, RANGE))
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundGameEventPacket(net.minecraft.network.protocol.game.ClientboundGameEventPacket.GUARDIAN_ELDER_EFFECT, 1.0f));
    }
}
