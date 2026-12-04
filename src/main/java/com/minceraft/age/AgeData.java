package com.minceraft.age;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Saved progress toward the next age. */
public final class AgeData {
    public static final Codec<AgeData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("age", 0).forGetter(d -> d.age),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("totals", Map.of()).forGetter(d -> d.totals),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("per_item", Map.of()).forGetter(d -> d.perItem),
            Codec.unboundedMap(Codec.STRING, Codec.unboundedMap(Codec.STRING, Codec.INT)).optionalFieldOf("contributions", Map.of()).forGetter(d -> d.contributions),
            Codec.STRING.listOf().optionalFieldOf("active", List.of()).forGetter(d -> List.copyOf(d.activeThisAge))
    ).apply(i, AgeData::new));

    public int age;
    /** requirement id -> amount delivered */
    public final Map<String, Integer> totals;
    /** "requirement|item" -> amount delivered, for requirements with a per-item limit */
    public final Map<String, Integer> perItem;
    /** player uuid -> requirement id -> amount they delivered */
    public final Map<String, Map<String, Integer>> contributions;
    /** players who have been online during this age */
    public final Set<String> activeThisAge;

    public AgeData() { this(0, Map.of(), Map.of(), Map.of(), List.of()); }

    private AgeData(int age, Map<String, Integer> totals, Map<String, Integer> perItem, Map<String, Map<String, Integer>> contributions, List<String> active) {
        this.age = age;
        this.totals = new HashMap<>(totals);
        this.perItem = new HashMap<>(perItem);
        this.contributions = new HashMap<>();
        contributions.forEach((k, v) -> this.contributions.put(k, new HashMap<>(v)));
        this.activeThisAge = new HashSet<>(active);
    }

    public int contributed(String player, String requirement) {
        Map<String, Integer> m = contributions.get(player);
        return m == null ? 0 : m.getOrDefault(requirement, 0);
    }

    public void resetProgress() {
        totals.clear();
        perItem.clear();
        contributions.clear();
        activeThisAge.clear();
    }
}
