package com.minceraft.cave;

import com.minceraft.config.ModConfig;
import com.minceraft.data.MinceraftState;
import com.minceraft.data.PlayerRecord;
import com.minceraft.util.Msg;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Mining ore underground makes noise. Disturbance builds per player and never decays; it resets only after
 * standing under open sky. Thresholds call waves of monsters; the last one starts cave-ins.
 */
public final class Disturbance {
    private static final Map<UUID, Integer> SKY_TICKS = new HashMap<>();
    private static final Map<UUID, Float> SHAKE = new HashMap<>();
    private static final Map<UUID, Float> LAST_SENT = new HashMap<>();
    private static final java.util.Set<UUID> INTENSE = new java.util.HashSet<>();

    private Disturbance() {}

    public static void init() {
        PayloadTypeRegistry.clientboundPlay().register(DisturbancePayload.TYPE, DisturbancePayload.CODEC);
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) -> {
            if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp && !sp.isCreative()) {
                onOreBroken(sl, pos, state, com.minceraft.enchant.Enchants.steadyMultiplier(sp));
            }
            return true;
        });
    }

    public static boolean isUnderground(Player p) {
        if (p.level().dimension() != Level.OVERWORLD || p.isSpectator()) return false;
        BlockPos pos = p.blockPosition();
        return pos.getY() < ModConfig.get().caving.undergroundBelowY && !p.level().canSeeSky(pos.above());
    }

    /** An ore was broken (by hand or explosion). Shares the disturbance with underground players nearby. */
    public static void onOreBroken(ServerLevel level, BlockPos pos, BlockState state, double multiplier) {
        if (level.dimension() != Level.OVERWORLD || PlacedBlocks.isPlaced(level, pos)) return;
        double amount = Ores.disturbance(level, pos, state) * multiplier * ModConfig.get().caving.disturbanceRate;
        if (amount <= 0) return;
        int r = ModConfig.get().caving.shareRadius;
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= (double) r * r && isUnderground(p)) {
                add(p, amount * com.minceraft.boon.Boons.disturbanceMultiplier(p));
            }
        }
    }

    public static double get(ServerPlayer p) {
        return MinceraftState.get(p.level().getServer()).player(p).disturbance;
    }

    public static void add(ServerPlayer p, double amount) {
        MinceraftState state = MinceraftState.get(p.level().getServer());
        PlayerRecord rec = state.player(p);
        double before = rec.disturbance;
        rec.disturbance = before + amount;
        state.setDirty();
        checkThresholds(p, rec, before);
    }

    public static void set(ServerPlayer p, double value) {
        MinceraftState state = MinceraftState.get(p.level().getServer());
        PlayerRecord rec = state.player(p);
        double before = rec.disturbance;
        rec.disturbance = Math.max(0, value);
        if (value <= 0) rec.wavesFired = 0;
        state.setDirty();
        if (value > before) checkThresholds(p, rec, before);
    }

    private static void checkThresholds(ServerPlayer p, PlayerRecord rec, double before) {
        ModConfig.Caving cfg = ModConfig.get().caving;
        double now = rec.disturbance;
        ServerLevel level = (ServerLevel) p.level();
        for (int i = 0; i < cfg.waveThresholds.length; i++) {
            double t = cfg.waveThresholds[i];
            // warning rumble at 80% of a threshold
            if (before < t * 0.8 && now >= t * 0.8 && now < t) rumble(p, 0.6f);
            if (now >= t && (rec.wavesFired & (1 << i)) == 0) {
                rec.wavesFired |= 1 << i;
                Waves.start(level, p, i + 1);
                shake(p, 0.6f);
            }
        }
        if (before < cfg.collapseThreshold * 0.9 && now >= cfg.collapseThreshold * 0.9 && now < cfg.collapseThreshold) {
            // The ceiling groans: heavy dust and creaking stone.
            rumble(p, 0.4f);
            dust(p, 60);
            com.minceraft.util.Fx.hear(p, SoundEvents.POINTED_DRIPSTONE_LAND, p.getEyePosition().add(0, 3, 0), 1.0f, 0.5f);
            shake(p, 0.35f);
        }
        if (before < cfg.collapseThreshold && now >= cfg.collapseThreshold) {
            rumble(p, 0.3f);
            dust(p, 90);
            com.minceraft.util.Fx.hear(p, SoundEvents.GRAVEL_FALL, p.getEyePosition().add(0, 3, 0), 1.0f, 0.6f);
            com.minceraft.util.Fx.hear(p, SoundEvents.GENERIC_EXPLODE, p.getEyePosition().add(p.getLookAngle().scale(-10)), 0.4f, 0.5f);
            shake(p, 0.8f);
        }
    }

    /**
     * The cave giving way, heard all around (every 10 ticks while at full disturbance): deep rumbles, distant
     * rockfalls and blasts, trickling gravel, groaning stone.
     */
    static void groan(ServerPlayer p) {
        var r = p.getRandom();
        if (r.nextFloat() > 0.45f) return;
        double a = r.nextDouble() * Math.PI * 2, d = 6 + r.nextDouble() * 12;
        var at = p.getEyePosition().add(Math.cos(a) * d, r.nextDouble() * 6 - 1, Math.sin(a) * d);
        switch (r.nextInt(7)) {
            case 0 -> com.minceraft.util.Fx.hear(p, SoundEvents.WARDEN_EMERGE, at, 0.6f, 0.35f + r.nextFloat() * 0.2f);
            case 1 -> com.minceraft.util.Fx.hear(p, SoundEvents.GENERIC_EXPLODE, at, 0.35f, 0.4f + r.nextFloat() * 0.2f);
            case 2 -> com.minceraft.util.Fx.hear(p, SoundEvents.GRAVEL_FALL, at, 1.0f, 0.5f + r.nextFloat() * 0.3f);
            case 3 -> com.minceraft.util.Fx.hear(p, SoundEvents.DEEPSLATE_BREAK, at, 1.0f, 0.4f + r.nextFloat() * 0.3f);
            case 4 -> com.minceraft.util.Fx.hear(p, SoundEvents.POINTED_DRIPSTONE_LAND, at, 1.0f, 0.5f + r.nextFloat() * 0.3f);
            case 5 -> com.minceraft.util.Fx.hear(p, SoundEvents.BASALT_BREAK, at, 1.0f, 0.5f);
            default -> com.minceraft.util.Fx.hear(p, SoundEvents.WARDEN_DIG, at, 0.8f, 0.5f + r.nextFloat() * 0.2f);
        }
    }

    public static void rumble(ServerPlayer p, float pitch) {
        ServerLevel level = (ServerLevel) p.level();
        level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_EMERGE, SoundSource.AMBIENT, 0.7f, pitch);
        dust(p, 30);
    }

    /** Dust trickling from the ceiling around the player. */
    public static void dust(ServerPlayer p, int count) {
        ServerLevel level = (ServerLevel) p.level();
        BlockState stone = p.getY() < 0 ? Blocks.DEEPSLATE.defaultBlockState() : Blocks.STONE.defaultBlockState();
        level.sendParticles(p, new BlockParticleOption(ParticleTypes.FALLING_DUST, stone), false, false,
                p.getX(), p.getY() + 3.5, p.getZ(), count, 4, 0.5, 4, 0);
    }

    public static void shake(ServerPlayer p, float strength) {
        SHAKE.merge(p.getUUID(), strength, Math::max);
    }

    public static void tick(MinecraftServer server) {
        long t = server.getTickCount();
        if (t % 10 != 0) return;
        ModConfig.Caving cfg = ModConfig.get().caving;
        MinceraftState state = MinceraftState.get(server);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            PlayerRecord rec = state.player(p);
            boolean under = isUnderground(p);
            if (rec.disturbance > 0) {
                boolean sky = p.level().dimension() == Level.OVERWORLD && p.level().canSeeSky(p.blockPosition().above());
                if (sky) {
                    int s = SKY_TICKS.merge(p.getUUID(), 10, Integer::sum);
                    if (s >= cfg.surfaceResetSeconds * 20) {
                        rec.disturbance = 0;
                        rec.wavesFired = 0;
                        state.setDirty();
                        SKY_TICKS.remove(p.getUUID());
                        // Fresh air: the weight lifts with a soft breath of wind.
                        com.minceraft.util.Fx.hear(p, SoundEvents.BREEZE_IDLE_AIR, 0.5f, 0.8f);
                        com.minceraft.util.Fx.see(p, ParticleTypes.CLOUD, p.position().add(0, 1, 0), 6, 0.6, 0.02);
                    }
                } else {
                    SKY_TICKS.remove(p.getUUID());
                }
                if (under && rec.disturbance >= cfg.collapseThreshold) {
                    Collapse.tickPlayer(p, t);
                    Waves.siege(p, true);
                    shake(p, 0.15f);
                    if (t % 40 == 0) dust(p, 25);
                    groan(p);
                } else {
                    Collapse.stop(p);
                    Waves.siege(p, false);
                }
            } else {
                Waves.siege(p, false);
            }
            float shake = SHAKE.getOrDefault(p.getUUID(), 0f);
            SHAKE.remove(p.getUUID());
            float value = (float) rec.disturbance;
            Float last = LAST_SENT.get(p.getUUID());
            boolean visible = under || value > 0;
            float key = visible ? value : -1;
            boolean intense = (under && rec.disturbance >= cfg.collapseThreshold) || Waves.inFight(p);
            boolean wasIntense = INTENSE.contains(p.getUUID());
            if (intense) INTENSE.add(p.getUUID()); else INTENSE.remove(p.getUUID());
            if (shake > 0 || last == null || Math.abs(last - key) > 0.05f || t % 100 == 0 || intense != wasIntense) {
                LAST_SENT.put(p.getUUID(), key);
                if (ServerPlayNetworking.canSend(p, DisturbancePayload.TYPE)) {
                    ServerPlayNetworking.send(p, new DisturbancePayload(value, visible, shake, intense));
                }
            }
        }
    }

    public static void forget(UUID id) {
        SKY_TICKS.remove(id);
        SHAKE.remove(id);
        LAST_SENT.remove(id);
        INTENSE.remove(id);
    }

    public static List<ServerPlayer> undergroundNear(ServerLevel level, BlockPos pos, double r) {
        return level.getPlayers(p -> isUnderground(p) && p.distanceToSqr(pos.getX(), pos.getY(), pos.getZ()) <= r * r);
    }
}
