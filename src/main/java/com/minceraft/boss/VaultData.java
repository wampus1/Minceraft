package com.minceraft.boss;

import com.minceraft.Minceraft;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.Map;

/** Which trial chambers have a vault gate, where it is, and which arena (in the vault dimension) belongs to it. */
public final class VaultData extends SavedData {
    public record Entry(long gate, int arena) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("gate").forGetter(Entry::gate),
                Codec.INT.fieldOf("arena").forGetter(Entry::arena)
        ).apply(i, Entry::new));

        public BlockPos gatePos() { return BlockPos.of(gate); }
    }

    public static final Codec<VaultData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codec.STRING, Entry.CODEC).optionalFieldOf("vaults", Map.of()).forGetter(d -> d.vaults),
            Codec.INT.optionalFieldOf("next_arena", 0).forGetter(d -> d.nextArena)
    ).apply(i, VaultData::new));

    public static final SavedDataType<VaultData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "vaults"), VaultData::new, CODEC, null);

    private final Map<String, Entry> vaults;
    private int nextArena;

    public VaultData() { this(Map.of(), 0); }

    private VaultData(Map<String, Entry> vaults, int nextArena) {
        this.vaults = new HashMap<>(vaults);
        this.nextArena = nextArena;
    }

    public static VaultData get(MinecraftServer server) { return server.getDataStorage().computeIfAbsent(TYPE); }

    public boolean has(String chamber) { return vaults.containsKey(chamber); }

    public Entry add(String chamber, BlockPos gate) {
        Entry e = new Entry(gate.asLong(), nextArena++);
        vaults.put(chamber, e);
        setDirty();
        return e;
    }

    public Entry byGate(BlockPos gate) {
        long g = gate.asLong();
        for (Entry e : vaults.values()) if (e.gate() == g) return e;
        return null;
    }

    public Entry byArena(int arena) {
        for (Entry e : vaults.values()) if (e.arena() == arena) return e;
        return null;
    }

    /** Gate placed by hand (ops): give it a fresh arena. */
    public Entry addLoose(BlockPos gate) { return add("loose:" + gate.asLong(), gate); }
}
