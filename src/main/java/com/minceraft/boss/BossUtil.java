package com.minceraft.boss;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Helpers shared by the reworked bosses. */
public final class BossUtil {
    private BossUtil() {}

    /** Players (not spectators/creative) within {@code r} of {@code e}. */
    public static List<ServerPlayer> playersNear(LivingEntity e, double r) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : ((ServerLevel) e.level()).players()) {
            if (p.isAlive() && !p.isSpectator() && !p.isCreative() && p.distanceToSqr(e) <= r * r) out.add(p);
        }
        return out;
    }

    /** Set max health to {@code base * (1 + perExtra * (players - 1))}, keeping the current health fraction. */
    public static void scaleHealth(LivingEntity e, double base, double perExtra, int players) {
        AttributeInstance inst = e.getAttribute(Attributes.MAX_HEALTH);
        if (inst == null) return;
        double target = base * (1 + perExtra * Math.max(0, players - 1));
        if (Math.abs(inst.getBaseValue() - target) < 0.5) return;
        float frac = e.getHealth() / e.getMaxHealth();
        inst.setBaseValue(target);
        e.setHealth((float) (target * frac));
    }

    /** Show the bar to exactly {@code viewers}. */
    public static void syncBar(ServerBossEvent bar, List<ServerPlayer> viewers) {
        Set<ServerPlayer> want = new HashSet<>(viewers);
        for (ServerPlayer p : new ArrayList<>(bar.getPlayers())) if (!want.contains(p)) bar.removePlayer(p);
        for (ServerPlayer p : viewers) if (!bar.getPlayers().contains(p)) bar.addPlayer(p);
    }

    /** Particles along a line, one every {@code step} blocks. */
    public static void line(ServerLevel level, ParticleOptions particle, Vec3 a, Vec3 b, double step) {
        double len = a.distanceTo(b);
        int n = Math.max(1, (int) (len / step));
        for (int i = 0; i <= n; i++) {
            Vec3 p = a.lerp(b, (double) i / n);
            level.sendParticles(particle, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
    }

    /** Distance from point {@code p} to segment {@code a}-{@code b}. */
    public static double distToSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double len2 = ab.lengthSqr();
        if (len2 < 1e-6) return p.distanceTo(a);
        double t = Math.max(0, Math.min(1, p.subtract(a).dot(ab) / len2));
        return p.distanceTo(a.add(ab.scale(t)));
    }

    /** Whether a player's body (feet to eyes) passes within {@code r} of the segment. */
    public static boolean hits(ServerPlayer p, Vec3 a, Vec3 b, double r) {
        Vec3 mid = p.position().add(0, p.getBbHeight() / 2, 0);
        return distToSegment(mid, a, b) <= r || distToSegment(p.getEyePosition(), a, b) <= r || distToSegment(p.position(), a, b) <= r;
    }
}
