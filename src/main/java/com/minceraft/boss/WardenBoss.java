package com.minceraft.boss;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The reworked Warden: 16 melee, 500 health (+40% per extra player), a boss bar while it's hunting, and four
 * dodgeable attacks (a telegraphed sonic boom along a line, seismic slam rings to jump over, sculk eruptions under
 * players, a darkness pulse every 30 s). Vanilla aggro by vibration is kept. It ignores cheese damage and burrows
 * up next to a target it can't reach.
 */
public final class WardenBoss implements Bosses.Controller {
    static final double BASE_HEALTH = 500, PER_PLAYER = 0.4, RANGE = 40;
    static final double MELEE = 16;
    private static final int SONIC_CHARGE = 30, SLAM_WINDUP = 20, ERUPT_DELAY = 30, BURROW_TICKS = 40;

    private enum Attack { NONE, SONIC, SLAM, ERUPT, BURROW }

    private final Warden w;
    private final ServerBossEvent bar;
    private Attack attack = Attack.NONE;
    private long attackStart, nextSonic, nextSlam, nextErupt, nextDarkness;
    private Vec3 lineFrom, lineTo, slamCenter;
    private final List<Vec3> eruptions = new ArrayList<>();
    private final Set<UUID> hit = new HashSet<>();
    private int stuck;
    private LivingEntity burrowTarget;

    WardenBoss(Warden w) {
        this.w = w;
        this.bar = new ServerBossEvent(w.getUUID(), w.getDisplayName(), BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.NOTCHED_10);
        bar.setDarkenScreen(true);
        var dmg = w.getAttribute(Attributes.ATTACK_DAMAGE);
        if (dmg != null) dmg.setBaseValue(MELEE);
        long now = w.level().getGameTime();
        nextSonic = now + 80;
        nextSlam = now + 160;
        nextErupt = now + 220;
        nextDarkness = now + 200;
    }

    /** Damage the Warden ignores (falling dripstone and anvils, suffocation, falls, lava and fire). */
    static boolean immune(DamageSource s) {
        return s.is(DamageTypes.FALLING_STALACTITE) || s.is(DamageTypes.STALAGMITE) || s.is(DamageTypes.FALLING_ANVIL)
                || s.is(DamageTypes.FALLING_BLOCK) || s.is(DamageTypes.IN_WALL) || s.is(DamageTypes.FALL) || s.is(DamageTypes.LAVA)
                || s.is(DamageTypes.IN_FIRE) || s.is(DamageTypes.ON_FIRE) || s.is(DamageTypes.HOT_FLOOR) || s.is(DamageTypes.CAMPFIRE);
    }

    @Override
    public boolean tick(ServerLevel level, long now) {
        if (!w.isAlive() || w.isRemoved()) { bar.removeAllPlayers(); return false; }
        LivingEntity target = w.getTarget();
        List<ServerPlayer> players = BossUtil.playersNear(w, RANGE);
        BossUtil.syncBar(bar, target != null || attack != Attack.NONE ? players : List.of());
        bar.setProgress(w.getHealth() / w.getMaxHealth());
        if (now % 100 == 0 && !players.isEmpty()) BossUtil.scaleHealth(w, BASE_HEALTH, PER_PLAYER, players.size());
        if (target == null && attack == Attack.NONE) return true;
        if (now >= nextDarkness) {
            nextDarkness = now + 600;
            Warden.applyDarknessAround(level, w.position(), w, 20);
        }
        switch (attack) {
            case NONE -> choose(level, now, target, players);
            case SONIC -> sonic(level, now);
            case SLAM -> slam(level, now);
            case ERUPT -> erupt(level, now);
            case BURROW -> burrow(level, now);
        }
        return true;
    }

    @Override
    public void discard() { bar.removeAllPlayers(); }

    private void choose(ServerLevel level, long now, LivingEntity target, List<ServerPlayer> players) {
        if (target == null) return;
        if (now % 20 == 0) checkStuck(target);
        if (stuck >= 60) {
            stuck = 0;
            startBurrow(level, now, target);
            return;
        }
        hit.clear();
        double d = w.distanceTo(target);
        if (now >= nextSonic && d > 4 && d < 20 && w.hasLineOfSight(target)) {
            attack = Attack.SONIC;
            attackStart = now;
            nextSonic = now + 160;
            lineFrom = w.position().add(0, 1.6, 0);
            Vec3 dir = target.position().add(0, 1, 0).subtract(lineFrom).normalize();
            lineTo = lineFrom.add(dir.scale(20));
            level.playSound(null, w.blockPosition(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 3f, 1f);
        } else if (now >= nextSlam && d < 10 && w.onGround()) {
            attack = Attack.SLAM;
            attackStart = now;
            nextSlam = now + 220;
            slamCenter = w.position();
            level.playSound(null, w.blockPosition(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 2f, 1.2f);
        } else if (now >= nextErupt) {
            attack = Attack.ERUPT;
            attackStart = now;
            nextErupt = now + 260;
            eruptions.clear();
            for (ServerPlayer p : players) {
                if (eruptions.size() >= 3) break;
                if (p.onGround()) eruptions.add(p.position());
            }
            if (eruptions.isEmpty()) attack = Attack.NONE;
            else level.playSound(null, w.blockPosition(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 2f, 0.6f);
        }
    }

    private void checkStuck(LivingEntity target) {
        double dy = target.getY() - w.getY();
        double dh = Math.hypot(target.getX() - w.getX(), target.getZ() - w.getZ());
        boolean unreachable;
        if (dh < 3 && dy > 2.5) unreachable = true; // pillared up
        else {
            Path p = w.getNavigation().createPath(target, 0);
            unreachable = p == null || !p.canReach();
        }
        stuck = unreachable && w.distanceTo(target) > 3 ? stuck + 20 : 0;
    }

    // ---- Sonic boom along a visible line ----

    private void sonic(ServerLevel level, long now) {
        long t = now - attackStart;
        w.getNavigation().stop();
        if (t < SONIC_CHARGE) {
            if (t % 3 == 0) BossUtil.line(level, new DustParticleOptions(0x2BB5B0, 1.2f), lineFrom, lineTo, 0.8);
            return;
        }
        BossUtil.line(level, ParticleTypes.SONIC_BOOM, lineFrom, lineTo, 1.5);
        level.playSound(null, w.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 3f, 1f);
        for (ServerPlayer p : BossUtil.playersNear(w, 24)) {
            if (BossUtil.hits(p, lineFrom, lineTo, 1.2)) {
                p.hurtServer(level, level.damageSources().sonicBoom(w), 10f);
                Vec3 push = lineTo.subtract(lineFrom).normalize();
                p.push(push.x * 1.5, 0.4, push.z * 1.5);
                p.needsSync = true;
            }
        }
        attack = Attack.NONE;
    }

    // ---- Seismic slam: rings you jump over ----

    private void slam(ServerLevel level, long now) {
        long t = now - attackStart;
        w.getNavigation().stop();
        if (t < SLAM_WINDUP) return;
        if (t == SLAM_WINDUP) level.playSound(null, w.blockPosition(), SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 3f, 0.5f);
        double r = (t - SLAM_WINDUP) * 0.7 + 1;
        if (r > 14) { attack = Attack.NONE; return; }
        BlockPos floor = BlockPos.containing(slamCenter).below();
        var dust = new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(floor).isAir() ? net.minecraft.world.level.block.Blocks.SCULK.defaultBlockState() : level.getBlockState(floor));
        int points = (int) (r * 5);
        for (int i = 0; i < points; i++) {
            double a = Math.PI * 2 * i / points;
            level.sendParticles(dust, slamCenter.x + Math.cos(a) * r, slamCenter.y + 0.1, slamCenter.z + Math.sin(a) * r, 2, 0.05, 0.1, 0.05, 0.1);
        }
        for (ServerPlayer p : BossUtil.playersNear(w, 16)) {
            double d = Math.hypot(p.getX() - slamCenter.x, p.getZ() - slamCenter.z);
            if (Math.abs(d - r) < 0.9 && p.onGround() && Math.abs(p.getY() - slamCenter.y) < 1.5 && hit.add(p.getUUID())) {
                p.hurtServer(level, level.damageSources().mobAttack(w), 6f);
                p.push(0, 0.6, 0);
                p.needsSync = true;
            }
        }
    }

    // ---- Sculk eruption under players ----

    private void erupt(ServerLevel level, long now) {
        long t = now - attackStart;
        if (t < ERUPT_DELAY) {
            if (t % 4 == 0) for (Vec3 e : eruptions) level.sendParticles(ParticleTypes.SCULK_SOUL, e.x, e.y + 0.1, e.z, 3, 0.6, 0.05, 0.6, 0.01);
            return;
        }
        for (Vec3 e : eruptions) {
            level.sendParticles(ParticleTypes.SCULK_CHARGE_POP, e.x, e.y + 0.3, e.z, 30, 0.8, 0.4, 0.8, 0.05);
            level.playSound(null, BlockPos.containing(e), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 1.5f, 1.3f);
            for (ServerPlayer p : BossUtil.playersNear(w, 40)) {
                if (p.position().distanceTo(e) < 1.8 && hit.add(p.getUUID())) {
                    p.hurtServer(level, level.damageSources().mobAttack(w), 5f);
                    p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 1));
                }
            }
        }
        attack = Attack.NONE;
    }

    // ---- Burrow to an unreachable target ----

    private void startBurrow(ServerLevel level, long now, LivingEntity target) {
        attack = Attack.BURROW;
        attackStart = now;
        burrowTarget = target;
        w.getNavigation().stop();
        level.playSound(null, w.blockPosition(), SoundEvents.WARDEN_DIG, SoundSource.HOSTILE, 2f, 1f);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(w.blockPosition().below())),
                w.getX(), w.getY(), w.getZ(), 60, 0.8, 0.2, 0.8, 0.1);
        w.setInvisible(true);
    }

    private void burrow(ServerLevel level, long now) {
        long t = now - attackStart;
        w.setDeltaMovement(Vec3.ZERO);
        if (t < BURROW_TICKS) return;
        BlockPos spot = burrowTarget == null ? null : spotNear(level, burrowTarget.blockPosition());
        if (spot != null) w.teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        w.setInvisible(false);
        level.playSound(null, w.blockPosition(), SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 2f, 1f);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(w.blockPosition().below())),
                w.getX(), w.getY(), w.getZ(), 60, 0.8, 0.2, 0.8, 0.1);
        attack = Attack.NONE;
    }

    /** A spot 1-4 blocks from {@code c} with room for the Warden (3 tall). */
    private BlockPos spotNear(ServerLevel level, BlockPos c) {
        for (int r = 1; r <= 4; r++) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                for (int dy = 1; dy >= -3; dy--) {
                    BlockPos p = c.relative(d, r).above(dy);
                    if (!level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) continue;
                    if (level.noCollision(w, w.getDimensions(w.getPose()).makeBoundingBox(Vec3.atBottomCenterOf(p)))) return p;
                }
            }
        }
        return null;
    }

    /** True while the Warden is underground (it can't be hurt then). */
    boolean burrowing() { return attack == Attack.BURROW; }
}
