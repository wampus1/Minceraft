package com.minceraft.boss;

import com.minceraft.Minceraft;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.Map;

/** Which trial chambers have a vault gate, where it is, and which arena (in the vault dimension) belongs to it. */
public final class VaultData extends SavedData {
    /**
     * One chamber's vault: the lock block, an id, the hall's centre floor block, which way its gate wall faces and how
     * long its corridor is. Entries from before vaults were built beside their chambers have no hall ({@link #built}).
     */
    public record Entry(long gate, int arena, long origin, int facing, int corridor) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("gate").forGetter(Entry::gate),
                Codec.INT.fieldOf("arena").forGetter(Entry::arena),
                Codec.LONG.optionalFieldOf("origin", Long.MIN_VALUE).forGetter(Entry::origin),
                Codec.INT.optionalFieldOf("facing", 2).forGetter(Entry::facing),
                Codec.INT.optionalFieldOf("corridor", 0).forGetter(Entry::corridor)
        ).apply(i, Entry::new));

        public BlockPos gatePos() { return BlockPos.of(gate); }
        public boolean built() { return origin != Long.MIN_VALUE; }
        public BlockPos originPos() { return BlockPos.of(origin); }
        public Direction toGate() { return Direction.from2DDataValue(facing); }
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

    public Entry get(String chamber) { return vaults.get(chamber); }

    public Entry add(String chamber, BlockPos origin, Direction toGate, int corridor) {
        Entry e = new Entry(VaultArena.lock(origin, toGate).asLong(), nextArena++, origin.asLong(), toGate.get2DDataValue(), corridor);
        vaults.put(chamber, e);
        setDirty();
        return e;
    }

    public java.util.Collection<Entry> all() { return vaults.values(); }

    /** The built vault whose hall, gate or corridor holds {@code pos}, or null. */
    public Entry at(BlockPos pos) {
        for (Entry e : vaults.values()) {
            if (!e.built()) continue;
            BlockPos o = e.originPos();
            if (VaultArena.shell(o).isInside(pos) || VaultArena.inCorridor(pos, o, e.toGate(), e.corridor())) return e;
        }
        return null;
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
}
