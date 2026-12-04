package com.minceraft.hearts;

import com.minceraft.Minceraft;
import com.minceraft.config.ModConfig;
import com.minceraft.data.MinceraftState;
import com.minceraft.data.PlayerRecord;
import com.minceraft.duel.DuelManager;
import com.minceraft.util.Msg;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.gamerules.GameRules;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Max-heart system: losing hearts on death and on PvP kills, the heart floor and cap,
 * combat logging, and counting "active days" for heart gifts.
 */
public final class HeartManager {
    private static final Identifier MODIFIER_ID = Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "max_hearts");

    /** Last time each player was hurt by another player: victim -> (attacker, game time). */
    private static final Map<UUID, Hit> LAST_PVP_HIT = new HashMap<>();
    /** Who struck first in a fight between two players. Key is the two UUIDs in sorted order. */
    private static final Map<String, Hit> FIRST_HIT = new HashMap<>();

    private record Hit(UUID attacker, long time) {}

    private HeartManager() {}

    public static void init() {
        HeartTransfers.init();
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (ModConfig.get().hearts.keepInventory) {
                server.getGameRules().set(GameRules.KEEP_INVENTORY, true, server);
            }
        });
        ServerPlayerEvents.JOIN.register(HeartManager::applyMaxHealth);
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            applyMaxHealth(newPlayer);
            newPlayer.setHealth(newPlayer.getMaxHealth());
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (damageTaken > 0 && entity instanceof ServerPlayer victim && attackerOf(source) instanceof ServerPlayer attacker && attacker != victim) {
                onPvpHit(attacker, victim);
            }
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer victim) onPlayerDeath(victim, source);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> onDisconnect(handler.player, server));
        ServerTickEvents.END_SERVER_TICK.register(HeartManager::tick);
    }

    /** The player responsible for a damage source: the attacker, or the owner of a projectile. */
    public static Entity attackerOf(DamageSource source) {
        return source.getEntity();
    }

    private static String pairKey(UUID a, UUID b) {
        return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
    }

    private static void onPvpHit(ServerPlayer attacker, ServerPlayer victim) {
        if (DuelManager.areDueling(attacker, victim)) return;
        long now = victim.level().getGameTime();
        LAST_PVP_HIT.put(victim.getUUID(), new Hit(attacker.getUUID(), now));
        String key = pairKey(attacker.getUUID(), victim.getUUID());
        Hit first = FIRST_HIT.get(key);
        long window = ModConfig.get().hearts.firstHitWindowSeconds * 20L;
        if (first == null || now - first.time > window) {
            FIRST_HIT.put(key, new Hit(attacker.getUUID(), now));
        } else {
            FIRST_HIT.put(key, new Hit(first.attacker, now));
        }
    }

    /** The player who gets credit for this player's death, if any. */
    private static UUID resolveKiller(ServerPlayer victim, DamageSource source) {
        if (attackerOf(source) instanceof ServerPlayer p && p != victim) return p.getUUID();
        Hit last = LAST_PVP_HIT.get(victim.getUUID());
        if (last != null && victim.level().getGameTime() - last.time <= ModConfig.get().hearts.killCreditSeconds * 20L) {
            return last.attacker;
        }
        return null;
    }

    private static void onPlayerDeath(ServerPlayer victim, DamageSource source) {
        handleDeath(victim.level().getServer(), victim.getUUID(), resolveKiller(victim, source), false);
        com.minceraft.survival.Durability.onDeath(victim);
    }

    private static void onDisconnect(ServerPlayer player, MinecraftServer server) {
        if (DuelManager.onDisconnect(player)) return;
        ModConfig.Hearts cfg = ModConfig.get().hearts;
        if (!cfg.combatLogPenalty || player.isDeadOrDying()) return;
        Hit last = LAST_PVP_HIT.get(player.getUUID());
        if (last != null && player.level().getGameTime() - last.time <= cfg.combatTagSeconds * 20L) {
            // Logging out mid-fight is punished where everyone can see it: a bolt from the sky.
            net.minecraft.world.entity.LightningBolt bolt = net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT.create(player.level(), net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
            if (bolt != null) {
                bolt.setVisualOnly(true);
                bolt.setPos(player.position());
                player.level().addFreshEntity(bolt);
            }
            handleDeath(server, player.getUUID(), last.attacker, true);
        }
    }

    /** Applies the heart rules for a death (or a combat log, which counts as one). */
    private static void handleDeath(MinecraftServer server, UUID victimId, UUID killerId, boolean combatLog) {
        ModConfig.Hearts cfg = ModConfig.get().hearts;
        MinceraftState state = MinceraftState.get(server);
        PlayerRecord victim = state.player(victimId);
        if (victim == null) return;
        boolean wasAtFloor = victim.maxHearts <= cfg.minHearts;
        if (!wasAtFloor) {
            changeHearts(server, victimId, -1);
            ServerPlayer online = server.getPlayerList().getPlayer(victimId);
            if (online != null && !combatLog) com.minceraft.util.Fx.heartLost(online);
        }
        LAST_PVP_HIT.remove(victimId);

        if (killerId == null || killerId.equals(victimId)) return;
        ServerPlayer killer = server.getPlayerList().getPlayer(killerId);
        Hit first = FIRST_HIT.remove(pairKey(victimId, killerId));
        boolean selfDefense = cfg.floorSelfDefenseException && wasAtFloor && first != null && first.attacker.equals(victimId);
        if (cfg.killerLosesHeart && !selfDefense) {
            PlayerRecord k = state.player(killerId);
            if (k != null && k.maxHearts > cfg.minHearts) {
                changeHearts(server, killerId, -1);
                if (killer != null) com.minceraft.util.Fx.heartLost(killer);
            }
        }
        if (killer != null) {
            killer.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, cfg.killerResistanceSeconds * 20, cfg.killerResistanceAmplifier));
        }
    }

    /**
     * Changes a player's max hearts, clamped to the floor and cap. Works for offline players.
     * Returns the amount actually changed.
     */
    public static int changeHearts(MinecraftServer server, UUID id, int delta) {
        ModConfig.Hearts cfg = ModConfig.get().hearts;
        MinceraftState state = MinceraftState.get(server);
        PlayerRecord r = state.player(id);
        if (r == null) return 0;
        int before = r.maxHearts;
        r.maxHearts = Math.max(cfg.minHearts, Math.min(cfg.maxHearts, r.maxHearts + delta));
        state.setDirty();
        ServerPlayer online = server.getPlayerList().getPlayer(id);
        if (online != null) applyMaxHealth(online);
        return r.maxHearts - before;
    }

    public static void setHearts(MinecraftServer server, UUID id, int hearts) {
        PlayerRecord r = MinceraftState.get(server).player(id);
        if (r != null) changeHearts(server, id, hearts - r.maxHearts);
    }

    public static int hearts(ServerPlayer player) {
        return MinceraftState.get(player.level().getServer()).player(player).maxHearts;
    }

    /** Sets the max-health attribute to match the player's max hearts (vanilla base is 20 health = 10 hearts). */
    public static void applyMaxHealth(ServerPlayer player) {
        int hearts = hearts(player);
        AttributeInstance attr = player.getAttribute(Attributes.MAX_HEALTH);
        if (attr == null) return;
        attr.addOrReplacePermanentModifier(new AttributeModifier(MODIFIER_ID, (hearts - 10) * 2.0, AttributeModifier.Operation.ADD_VALUE));
        if (player.getHealth() > player.getMaxHealth()) player.setHealth(player.getMaxHealth());
    }

    /** Visual + sound flourish used when someone gains hearts. */
    public static void celebrate(ServerPlayer player) {
        player.level().sendParticles(ParticleTypes.HEART, player.getX(), player.getY() + 1.2, player.getZ(), 8, 0.4, 0.4, 0.4, 0.05);
        player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0f, 1.2f);
        player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.4f);
    }

    private static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) return;
        HeartTransfers.tick(server);
        ModConfig.Hearts cfg = ModConfig.get().hearts;
        MinceraftState state = MinceraftState.get(server);
        String today = LocalDate.now().toString();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            PlayerRecord r = state.player(p);
            if (!today.equals(r.lastPlayDate)) {
                r.lastPlayDate = today;
                r.playTicksToday = 0;
                r.countedToday = false;
            }
            r.playTicksToday += 20;
            if (!r.countedToday && r.playTicksToday >= cfg.activeDayMinutes * 60 * 20) {
                r.countedToday = true;
                boolean wasReady = r.giftReady();
                if (r.activeDaysSinceGift >= 0) r.activeDaysSinceGift++;
                if (!wasReady && r.giftReady()) {
                    // Your gift is ready: a bell somewhere and a few hearts drifting off you.
                    com.minceraft.util.Fx.hear(p, net.minecraft.sounds.SoundEvents.BELL_RESONATE, 0.5f, 1.4f);
                    com.minceraft.util.Fx.see(p, net.minecraft.core.particles.ParticleTypes.HEART, p.position().add(0, 1.8, 0), 4, 0.4, 0.05);
                }
            }
        }
        state.setDirty();
        long now = server.overworld().getGameTime();
        long keep = Math.max(cfg.firstHitWindowSeconds, Math.max(cfg.killCreditSeconds, cfg.combatTagSeconds)) * 20L;
        LAST_PVP_HIT.values().removeIf(h -> now - h.time > keep);
        FIRST_HIT.values().removeIf(h -> now - h.time > keep);
    }
}
