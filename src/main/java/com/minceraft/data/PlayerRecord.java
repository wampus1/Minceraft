package com.minceraft.data;

import com.minceraft.config.ModConfig;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** Persistent per-player state, kept in world data so it can be read and changed while the player is offline. */
public final class PlayerRecord {
    public static final Codec<PlayerRecord> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("name", "").forGetter(r -> r.name),
            Codec.INT.fieldOf("max_hearts").forGetter(r -> r.maxHearts),
            Codec.INT.optionalFieldOf("gift_serial", 0).forGetter(r -> r.giftSerial),
            Codec.INT.optionalFieldOf("active_days_since_gift", -1).forGetter(r -> r.activeDaysSinceGift),
            Codec.STRING.optionalFieldOf("last_play_date", "").forGetter(r -> r.lastPlayDate),
            Codec.INT.optionalFieldOf("play_ticks_today", 0).forGetter(r -> r.playTicksToday),
            Codec.BOOL.optionalFieldOf("counted_today", false).forGetter(r -> r.countedToday),
            Codec.LONG.optionalFieldOf("last_wear_death", 0L).forGetter(r -> r.lastWearDeath),
            Codec.DOUBLE.optionalFieldOf("disturbance", 0.0).forGetter(r -> r.disturbance),
            Codec.INT.optionalFieldOf("waves_fired", 0).forGetter(r -> r.wavesFired),
            com.minceraft.boon.BoonState.CODEC.optionalFieldOf("boons").forGetter(r -> r.boons.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(r.boons))
    ).apply(i, PlayerRecord::new));

    public String name;
    public int maxHearts;
    public int giftSerial;
    /** Active days counted since the last gift was made. -1 means "never made one" (gift available). */
    public int activeDaysSinceGift;
    public String lastPlayDate;
    public int playTicksToday;
    public boolean countedToday;
    /** Overworld game time of the last death that wore down gear (0 = never). */
    public long lastWearDeath;
    /** Underground disturbance, kept until the player returns to the surface. */
    public double disturbance;
    /** Bit i set = wave i already came this trip. */
    public int wavesFired;
    /** Shrine boons. */
    public com.minceraft.boon.BoonState boons;

    public PlayerRecord(String name, int maxHearts, int giftSerial, int activeDaysSinceGift, String lastPlayDate, int playTicksToday, boolean countedToday, long lastWearDeath, double disturbance, int wavesFired, java.util.Optional<com.minceraft.boon.BoonState> boons) {
        this.name = name;
        this.maxHearts = maxHearts;
        this.giftSerial = giftSerial;
        this.activeDaysSinceGift = activeDaysSinceGift;
        this.lastPlayDate = lastPlayDate;
        this.playTicksToday = playTicksToday;
        this.countedToday = countedToday;
        this.lastWearDeath = lastWearDeath;
        this.disturbance = disturbance;
        this.wavesFired = wavesFired;
        this.boons = boons.orElseGet(com.minceraft.boon.BoonState::new);
    }

    public static PlayerRecord fresh(String name) {
        return new PlayerRecord(name, ModConfig.get().hearts.startHearts, 0, -1, "", 0, false, 0L, 0.0, 0, java.util.Optional.empty());
    }

    public boolean giftReady() {
        return activeDaysSinceGift < 0 || activeDaysSinceGift >= ModConfig.get().hearts.giftCooldownActiveDays;
    }

    public int giftDaysRemaining() {
        if (giftReady()) return 0;
        return ModConfig.get().hearts.giftCooldownActiveDays - activeDaysSinceGift;
    }
}
