package com.minceraft.data;

import com.minceraft.Minceraft;
import com.minceraft.age.AgeData;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Server-wide saved state for the mod (one file in the world's data folder). */
public final class MinceraftState extends SavedData {
    public static final Codec<MinceraftState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codec.STRING, PlayerRecord.CODEC).optionalFieldOf("players", Map.of()).forGetter(s -> s.players),
            Codec.unboundedMap(Codec.STRING, ItemStack.CODEC.listOf()).optionalFieldOf("claims", Map.of()).forGetter(s -> s.claims),
            AgeData.CODEC.optionalFieldOf("ages", new AgeData()).forGetter(s -> s.ages)
    ).apply(i, MinceraftState::new));

    public static final SavedDataType<MinceraftState> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "state"), MinceraftState::new, CODEC, null);

    private final Map<String, PlayerRecord> players;
    private final Map<String, List<ItemStack>> claims;

    private final AgeData ages;

    public MinceraftState() { this(Map.of(), Map.of(), new AgeData()); }

    private MinceraftState(Map<String, PlayerRecord> players, Map<String, List<ItemStack>> claims, AgeData ages) {
        this.ages = ages;
        this.players = new HashMap<>(players);
        this.claims = new HashMap<>();
        claims.forEach((k, v) -> this.claims.put(k, new ArrayList<>(v)));
    }

    public AgeData ages() { return ages; }

    public static MinceraftState get(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }

    public PlayerRecord player(ServerPlayer player) {
        PlayerRecord r = players.computeIfAbsent(player.getUUID().toString(), k -> { setDirty(); return PlayerRecord.fresh(player.getScoreboardName()); });
        if (!player.getScoreboardName().equals(r.name)) { r.name = player.getScoreboardName(); setDirty(); }
        return r;
    }

    /** Record for a player who may be offline. Returns null if the player has never joined. */
    public PlayerRecord player(UUID id) { return players.get(id.toString()); }

    public Map<String, PlayerRecord> allPlayers() { return players; }

    /** Items waiting to be collected at the statue (duel stakes, age payouts...). */
    public List<ItemStack> claims(UUID id) { return claims.getOrDefault(id.toString(), List.of()); }

    public void addClaim(UUID id, ItemStack stack) {
        if (stack.isEmpty()) return;
        claims.computeIfAbsent(id.toString(), k -> new ArrayList<>()).add(stack.copy());
        setDirty();
    }

    public List<ItemStack> takeClaims(UUID id) {
        List<ItemStack> list = claims.remove(id.toString());
        if (list != null) setDirty();
        return list == null ? List.of() : list;
    }
}
