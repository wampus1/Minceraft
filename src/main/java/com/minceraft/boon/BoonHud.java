package com.minceraft.boon;

import com.minceraft.Minceraft;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Keeps the client's boon icon row in step: levels by {@link Boon} ordinal, and whether they're active. */
public final class BoonHud {
    private static final Map<UUID, Payload> LAST = new HashMap<>();

    private BoonHud() {}

    public record Payload(byte[] levels, boolean active, boolean secondWindUsed) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "boons"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC = StreamCodec.composite(
                ByteBufCodecs.BYTE_ARRAY, Payload::levels,
                ByteBufCodecs.BOOL, Payload::active,
                ByteBufCodecs.BOOL, Payload::secondWindUsed,
                Payload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }

        boolean same(Payload o) { return o != null && Arrays.equals(levels, o.levels) && active == o.active && secondWindUsed == o.secondWindUsed; }
    }

    static void init() {
        PayloadTypeRegistry.clientboundPlay().register(Payload.TYPE, Payload.CODEC);
    }

    /** Sends the player's boons if they changed since last time. */
    public static void send(ServerPlayer p) {
        BoonState st = Boons.state(p);
        byte[] levels = new byte[Boon.values().length];
        for (Boon b : Boon.values()) levels[b.ordinal()] = (byte) st.level(b);
        Payload now = new Payload(levels, Boons.isActive(p), st.secondWindUsed);
        if (now.same(LAST.get(p.getUUID())) || !ServerPlayNetworking.canSend(p, Payload.TYPE)) return;
        LAST.put(p.getUUID(), now);
        ServerPlayNetworking.send(p, now);
    }

    static void forget(UUID id) { LAST.remove(id); }
}
