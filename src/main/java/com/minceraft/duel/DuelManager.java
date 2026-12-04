package com.minceraft.duel;

import com.minceraft.config.ModConfig;
import com.minceraft.data.MinceraftState;
import com.minceraft.hearts.HeartManager;
import com.minceraft.util.Fx;
import com.minceraft.util.Msg;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Duels: two players fight without losing hearts, optionally wagering hearts and items. */
public final class DuelManager {
    private static final List<Duel> DUELS = new ArrayList<>();

    private DuelManager() {}

    public static void init() {
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (!(entity instanceof ServerPlayer victim)) return true;
            Duel duel = fighting(victim.getUUID());
            if (duel == null) return true;
            UUID opponent = duel.opponentOf(victim.getUUID());
            boolean byOpponent = HeartManager.attackerOf(source) instanceof ServerPlayer p && p.getUUID().equals(opponent);
            boolean recentlyHitByOpponent = victim.getLastHurtByMob() instanceof ServerPlayer p2 && p2.getUUID().equals(opponent)
                    && victim.tickCount - victim.getLastHurtByMobTimestamp() < 200;
            if (!byOpponent && !recentlyHitByOpponent) return true;
            victim.setHealth(1.0f);
            victim.clearFire();
            victim.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 100, 4));
            finish(victim.level().getServer(), duel, opponent, "duel.end.defeat");
            return false;
        });
        ServerTickEvents.END_SERVER_TICK.register(DuelManager::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (Duel d : new ArrayList<>(DUELS)) finish(server, d, null, "duel.end.server_stop");
        });
    }

    public static boolean areDueling(ServerPlayer a, ServerPlayer b) {
        Duel d = fighting(a.getUUID());
        return d != null && d.involves(b.getUUID());
    }

    private static Duel fighting(UUID id) {
        for (Duel d : DUELS) if (d.involves(id) && (d.phase == Duel.Phase.FIGHTING || d.phase == Duel.Phase.COUNTDOWN)) return d;
        return null;
    }

    private static Duel any(UUID id) {
        for (Duel d : DUELS) if (d.involves(id)) return d;
        return null;
    }

    private static long now(MinecraftServer server) { return server.overworld().getGameTime(); }

    // ---- commands ----

    public static void challenge(ServerPlayer challenger, ServerPlayer target, int hearts, boolean items) {
        ModConfig.Hearts hc = ModConfig.get().hearts;
        if (challenger == target) { Fx.deny(challenger); return; }
        if (any(challenger.getUUID()) != null) { Fx.deny(challenger); return; }
        if (any(target.getUUID()) != null) { Fx.deny(challenger); return; }
        if (hearts > ModConfig.get().duels.maxHeartWager) { Fx.deny(challenger); return; }
        if (hearts > 0 && HeartManager.hearts(challenger) - hc.minHearts < hearts) { Fx.deny(challenger); return; }
        Duel duel = new Duel(challenger.getUUID(), target.getUUID(), hearts, items, now(challenger.level().getServer()));
        DUELS.add(duel);
        if (items) {
            openStakes(challenger, duel.challengerStakes);
        } else {
            sendRequest(challenger, target, duel);
        }
    }

    private static void sendRequest(ServerPlayer challenger, ServerPlayer target, Duel duel) {
        duel.setPhase(Duel.Phase.REQUESTED, now(challenger.level().getServer()));
        Component wager = describeWager(duel);
        target.sendSystemMessage(Msg.tr("duel.request", challenger.getDisplayName(), wager).withStyle(ChatFormatting.GOLD));
        target.sendSystemMessage(Component.empty()
                .append(Msg.button("duel.button.accept", "/duel accept", ChatFormatting.GREEN))
                .append(Component.literal("  "))
                .append(Msg.button("duel.button.deny", "/duel deny", ChatFormatting.RED)));
        // Your challenge is out: a bell rings for both of you.
        Fx.hear(challenger, SoundEvents.BELL_BLOCK, 0.6f, 1.2f);
        target.level().playSound(null, target.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 0.8f, 1.2f);
    }

    private static Component describeWager(Duel duel) {
        if (duel.heartWager == 0 && !duel.itemWager) return Msg.tr("duel.wager.none");
        if (duel.itemWager) {
            StringBuilder sb = new StringBuilder();
            for (ItemStack s : duel.challengerStakes) {
                if (s.isEmpty()) continue;
                if (!sb.isEmpty()) sb.append(", ");
                sb.append(s.getCount()).append("x ").append(s.getHoverName().getString());
            }
            String items = sb.isEmpty() ? "-" : sb.toString();
            return Msg.tr("duel.wager.items", duel.heartWager, items);
        }
        return Msg.tr("duel.wager.hearts", duel.heartWager);
    }

    public static void accept(ServerPlayer target) {
        Duel duel = any(target.getUUID());
        if (duel == null || !duel.target.equals(target.getUUID()) || duel.phase != Duel.Phase.REQUESTED) { Fx.deny(target); return; }
        MinecraftServer server = target.level().getServer();
        ServerPlayer challenger = server.getPlayerList().getPlayer(duel.challenger);
        if (challenger == null) { cancel(server, duel, "duel.cancel.offline"); return; }
        if (duel.heartWager > 0 && HeartManager.hearts(target) - ModConfig.get().hearts.minHearts < duel.heartWager) {
            Fx.deny(target);
            return;
        }
        if (duel.itemWager) {
            duel.setPhase(Duel.Phase.TARGET_STAKING, now(server));
            openStakes(target, duel.targetStakes);
        } else {
            startCountdown(server, duel);
        }
    }

    public static void deny(ServerPlayer target) {
        Duel duel = any(target.getUUID());
        if (duel == null || !duel.target.equals(target.getUUID()) || duel.phase != Duel.Phase.REQUESTED) { Fx.deny(target); return; }
        cancel(target.level().getServer(), duel, "duel.cancel.denied");
    }

    public static void forfeit(ServerPlayer player) {
        Duel duel = any(player.getUUID());
        if (duel == null) { Fx.deny(player); return; }
        MinecraftServer server = player.level().getServer();
        if (duel.phase == Duel.Phase.FIGHTING) finish(server, duel, duel.opponentOf(player.getUUID()), "duel.end.forfeit");
        else cancel(server, duel, "duel.cancel.withdrawn");
    }

    /** Called when a player leaves. Returns true if they were in a duel (so no combat-log penalty applies). */
    public static boolean onDisconnect(ServerPlayer player) {
        Duel duel = any(player.getUUID());
        if (duel == null) return false;
        MinecraftServer server = player.level().getServer();
        if (duel.phase == Duel.Phase.FIGHTING || duel.phase == Duel.Phase.COUNTDOWN) {
            finish(server, duel, duel.opponentOf(player.getUUID()), "duel.end.logout");
        } else {
            cancel(server, duel, "duel.cancel.offline");
        }
        return true;
    }

    // ---- stakes ----

    private static void openStakes(ServerPlayer player, SimpleContainer stakes) {
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new StakeMenu(id, inv, stakes, () -> onStakesClosed(player)),
                Msg.tr("duel.stakes_title")));
    }

    private static void onStakesClosed(ServerPlayer player) {
        Duel duel = any(player.getUUID());
        if (duel == null) return;
        MinecraftServer server = player.level().getServer();
        if (duel.phase == Duel.Phase.CHALLENGER_STAKING && duel.challenger.equals(player.getUUID())) {
            ServerPlayer target = server.getPlayerList().getPlayer(duel.target);
            if (target == null) { cancel(server, duel, "duel.cancel.offline"); return; }
            sendRequest(player, target, duel);
        } else if (duel.phase == Duel.Phase.TARGET_STAKING && duel.target.equals(player.getUUID())) {
            startCountdown(server, duel);
        }
    }

    // ---- lifecycle ----

    private static void startCountdown(MinecraftServer server, Duel duel) {
        duel.setPhase(Duel.Phase.COUNTDOWN, now(server));
        for (UUID id : List.of(duel.challenger, duel.target)) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) {
                p.connection.send(new ClientboundSetTitlesAnimationPacket(0, 25, 5));
                // Sparks of anger over your opponent show who you are about to fight.
                if (server.getPlayerList().getPlayer(duel.opponentOf(id)) instanceof ServerPlayer o)
                    p.level().sendParticles(p, ParticleTypes.ANGRY_VILLAGER, true, false, o.getX(), o.getY() + 2.2, o.getZ(), 3, 0.3, 0.1, 0.3, 0);
            }
        }
    }

    private static void title(MinecraftServer server, Duel duel, Component title, Component subtitle) {
        for (UUID id : List.of(duel.challenger, duel.target)) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null) continue;
            p.connection.send(new ClientboundSetTitleTextPacket(title));
            p.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
        }
    }

    private static void sound(MinecraftServer server, Duel duel, net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound, float pitch) {
        for (UUID id : List.of(duel.challenger, duel.target)) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) p.level().playSound(null, p.blockPosition(), sound.value(), SoundSource.PLAYERS, 1.0f, pitch);
        }
    }

    private static void tick(MinecraftServer server) {
        if (DUELS.isEmpty()) return;
        long now = now(server);
        ModConfig.Duels cfg = ModConfig.get().duels;
        for (Duel d : new ArrayList<>(DUELS)) {
            long age = now - d.phaseStart;
            switch (d.phase) {
                case REQUESTED -> { if (age > cfg.requestTimeoutSeconds * 20L) cancel(server, d, "duel.cancel.timeout"); }
                case CHALLENGER_STAKING, TARGET_STAKING -> { if (age > 120 * 20L) cancel(server, d, "duel.cancel.timeout"); }
                case COUNTDOWN -> {
                    int total = cfg.countdownSeconds * 20;
                    if (age % 20 == 0 && age < total) {
                        int left = (int) ((total - age) / 20);
                        title(server, d, Component.literal(String.valueOf(left)).withStyle(ChatFormatting.GOLD), Component.empty());
                        sound(server, d, SoundEvents.NOTE_BLOCK_HAT, 1.0f);
                    } else if (age >= total) {
                        d.setPhase(Duel.Phase.FIGHTING, now);
                        // Go: a war horn and a flash of crits around both fighters.
                        title(server, d, Component.literal("\u2694").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), Component.empty());
                        sound(server, d, SoundEvents.NOTE_BLOCK_PLING, 2.0f);
                        for (UUID id : List.of(d.challenger, d.target)) {
                            ServerPlayer p = server.getPlayerList().getPlayer(id);
                            if (p == null) continue;
                            Fx.hear(p, SoundEvents.RAID_HORN, p.getEyePosition(), 0.4f, 1.6f);
                            Fx.burst(p.level(), ParticleTypes.CRIT, p.position().add(0, 1, 0), 20, 0.5, 0.3);
                        }
                    }
                }
                case FIGHTING -> {
                    ServerPlayer a = server.getPlayerList().getPlayer(d.challenger);
                    ServerPlayer b = server.getPlayerList().getPlayer(d.target);
                    if (a == null || b == null) continue;
                    if (age > cfg.maxDurationSeconds * 20L) finish(server, d, null, "duel.end.timeout");
                    else if (a.level() != b.level() || a.distanceTo(b) > cfg.maxDistance) finish(server, d, null, "duel.end.too_far");
                }
            }
        }
    }

    private static void cancel(MinecraftServer server, Duel duel, String reasonKey) {
        DUELS.remove(duel);
        returnStakes(server, duel.challenger, duel.challengerStakes);
        returnStakes(server, duel.target, duel.targetStakes);
        for (UUID id : List.of(duel.challenger, duel.target)) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) {
                if (p.containerMenu instanceof StakeMenu) p.closeContainer();
                // Called off: the bell's echo dies away.
                Fx.hear(p, SoundEvents.BELL_RESONATE, 0.4f, 0.6f);
                Fx.see(p, ParticleTypes.SMOKE, p.position().add(0, 1.2, 0), 6, 0.3, 0.01);
            }
        }
    }

    /** Ends a fight. winner == null means a draw (stakes go back to their owners). */
    private static void finish(MinecraftServer server, Duel duel, UUID winner, String reasonKey) {
        if (!DUELS.remove(duel)) return;
        if (winner == null) {
            returnStakes(server, duel.challenger, duel.challengerStakes);
            returnStakes(server, duel.target, duel.targetStakes);
        } else {
            UUID loser = duel.opponentOf(winner);
            returnStakes(server, winner, duel.challengerStakes);
            returnStakes(server, winner, duel.targetStakes);
            if (duel.heartWager > 0) {
                int taken = -HeartManager.changeHearts(server, loser, -duel.heartWager);
                int gained = HeartManager.changeHearts(server, winner, taken);
                if (gained < taken) HeartManager.changeHearts(server, loser, taken - gained); // winner was capped: give the rest back
            }
        }
        for (UUID id : List.of(duel.challenger, duel.target)) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null) continue;
            if (winner == null) {
                // Draw: both bells, no fanfare.
                Fx.hear(p, SoundEvents.BELL_BLOCK, 0.6f, 0.8f);
            } else if (id.equals(winner)) {
                // The winner is crowned in fireworks everyone can see.
                Fx.hear(p, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.0f);
                p.level().sendParticles(ParticleTypes.FIREWORK, p.getX(), p.getY() + 2.5, p.getZ(), 40, 0.6, 0.6, 0.6, 0.12);
                p.level().sendParticles(ParticleTypes.TOTEM_OF_UNDYING, p.getX(), p.getY() + 1.2, p.getZ(), 30, 0.5, 0.8, 0.5, 0.3);
                p.level().playSound(null, p.blockPosition(), SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.PLAYERS, 1.2f, 1.0f);
            } else {
                Fx.hear(p, SoundEvents.VILLAGER_NO, 0.8f, 0.8f);
                if (duel.heartWager > 0) Fx.heartLost(p);
            }
        }
    }

    private static Component nameOf(MinecraftServer server, UUID id) {
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        if (p != null) return p.getDisplayName();
        var r = MinceraftState.get(server).player(id);
        return Component.literal(r == null ? "?" : r.name);
    }

    private static void returnStakes(MinecraftServer server, UUID to, SimpleContainer stakes) {
        ServerPlayer p = server.getPlayerList().getPlayer(to);
        for (int i = 0; i < stakes.getContainerSize(); i++) {
            ItemStack s = stakes.removeItemNoUpdate(i);
            if (s.isEmpty()) continue;
            if (p != null) Msg.give(p, s);
            else MinceraftState.get(server).addClaim(to, s);
        }
    }
}
