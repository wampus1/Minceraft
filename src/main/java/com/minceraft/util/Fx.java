package com.minceraft.util;

import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Sound and particle cues used instead of chat messages. Features tell players what happened by
 * how it sounds and looks: a refusal clunks and puffs smoke, a reward chimes and sparkles.
 */
public final class Fx {
    private static final Map<UUID, Long> LAST_DENY = new HashMap<>();

    private Fx() {}

    /** Plays a sound only {@code p} hears. */
    public static void hear(ServerPlayer p, SoundEvent sound, Vec3 at, float volume, float pitch) {
        hear(p, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), at, volume, pitch);
    }

    public static void hear(ServerPlayer p, Holder<SoundEvent> sound, Vec3 at, float volume, float pitch) {
        p.connection.send(new ClientboundSoundPacket(sound, SoundSource.PLAYERS, at.x, at.y, at.z, volume, pitch, p.getRandom().nextLong()));
    }

    public static void hear(ServerPlayer p, SoundEvent sound, float volume, float pitch) {
        hear(p, sound, p.getEyePosition(), volume, pitch);
    }

    /** Particles only {@code p} sees. */
    public static void see(ServerPlayer p, ParticleOptions particle, Vec3 at, int count, double spread, double speed) {
        p.level().sendParticles(p, particle, true, false, at.x, at.y, at.z, count, spread, spread, spread, speed);
    }

    /** Particles everyone nearby sees. */
    public static void burst(ServerLevel level, ParticleOptions particle, Vec3 at, int count, double spread, double speed) {
        level.sendParticles(particle, at.x, at.y, at.z, count, spread, spread, spread, speed);
    }

    /** "That didn't work": a dull vault clunk and a puff of smoke at {@code at}. At most every 0.5 s per player. */
    public static void deny(ServerPlayer p, Vec3 at) {
        long now = p.level().getGameTime();
        Long last = LAST_DENY.put(p.getUUID(), now);
        if (last != null && now - last < 10 && now >= last) return;
        hear(p, SoundEvents.VAULT_INSERT_ITEM_FAIL, at, 0.8f, 0.9f + p.getRandom().nextFloat() * 0.2f);
        see(p, ParticleTypes.SMOKE, at, 6, 0.15, 0.01);
    }

    public static void deny(ServerPlayer p) {
        deny(p, p.getEyePosition().add(p.getLookAngle().scale(0.8)).add(0, -0.3, 0));
    }

    /** "Locked until a later age": a chain rattle and grey smoke. */
    public static void locked(ServerPlayer p, Vec3 at) {
        long now = p.level().getGameTime();
        Long last = LAST_DENY.put(p.getUUID(), now);
        if (last != null && now - last < 20 && now >= last) return;
        hear(p, SoundEvents.CHAIN_HIT, at, 1.0f, 0.6f);
        hear(p, SoundEvents.VAULT_INSERT_ITEM_FAIL, at, 0.6f, 0.7f);
        see(p, ParticleTypes.LARGE_SMOKE, at, 4, 0.2, 0.01);
    }

    /** A small win: an amethyst chime and green sparkles around the player. */
    public static void good(ServerPlayer p) {
        hear(p, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0f, 1.2f + p.getRandom().nextFloat() * 0.2f);
        hear(p, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.5f, 1.4f);
        burst(p.level(), ParticleTypes.HAPPY_VILLAGER, p.position().add(0, 1, 0), 8, 0.4, 0.02);
    }

    /** Items arrive: the pickup pop, once per stack (up to 5). */
    public static void delivered(ServerPlayer p, int stacks) {
        for (int i = 0; i < Math.min(5, stacks); i++)
            hear(p, SoundEvents.ITEM_PICKUP, 0.4f, 0.8f + i * 0.15f);
    }

    /** A heart gained: rising pling and heart particles everyone can see. */
    public static void heartGained(ServerPlayer p) {
        hear(p, SoundEvents.NOTE_BLOCK_PLING, p.getEyePosition(), 1.0f, 1.0f);
        hear(p, SoundEvents.PLAYER_LEVELUP, 0.6f, 1.6f);
        burst(p.level(), ParticleTypes.HEART, p.position().add(0, 1.2, 0), 7, 0.5, 0.1);
    }

    /** A heart lost: a cracking thud and dark damage marks everyone can see. */
    public static void heartLost(ServerPlayer p) {
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ITEM_BREAK.value(), SoundSource.PLAYERS, 1.0f, 0.5f);
        hear(p, SoundEvents.WARDEN_HEARTBEAT, 1.0f, 0.7f);
        burst(p.level(), ParticleTypes.DAMAGE_INDICATOR, p.position().add(0, 1.2, 0), 10, 0.4, 0.1);
    }
}
