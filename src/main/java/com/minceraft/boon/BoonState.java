package com.minceraft.boon;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A player's boons, kept in world data so a shrine running dry can clear them while they're offline. */
public final class BoonState {
    public static final Codec<BoonState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("levels", Map.of()).forGetter(s -> s.levels),
            Codec.STRING.optionalFieldOf("shrine", "").forGetter(s -> s.shrine),
            Codec.INT.optionalFieldOf("queued", 0).forGetter(s -> s.queued),
            Codec.BOOL.optionalFieldOf("second_wind_used", false).forGetter(s -> s.secondWindUsed),
            Codec.STRING.listOf().optionalFieldOf("options", List.of()).forGetter(s -> s.options)
    ).apply(i, BoonState::new));

    /** Boon id -> level (1-3). */
    public final Map<String, Integer> levels;
    /** The shrine this player is bound to, "x,y,z" in the Overworld; empty when unbound. */
    public String shrine;
    /** Picks waiting to be taken (including the one on a risen pillar). */
    public int queued;
    public boolean secondWindUsed;
    /** Options of the current pick, so a pillar re-rises with the same choices. */
    public final List<String> options;

    public BoonState() { this(Map.of(), "", 0, false, List.of()); }

    private BoonState(Map<String, Integer> levels, String shrine, int queued, boolean secondWindUsed, List<String> options) {
        this.levels = new HashMap<>(levels);
        this.shrine = shrine;
        this.queued = queued;
        this.secondWindUsed = secondWindUsed;
        this.options = new ArrayList<>(options);
    }

    public int level(Boon b) { return levels.getOrDefault(b.id(), 0); }

    public int total() { return levels.values().stream().mapToInt(Integer::intValue).sum(); }

    public boolean isEmpty() { return levels.isEmpty() && queued == 0 && shrine.isEmpty(); }

    public void clear() {
        levels.clear();
        shrine = "";
        queued = 0;
        secondWindUsed = false;
        options.clear();
    }
}
