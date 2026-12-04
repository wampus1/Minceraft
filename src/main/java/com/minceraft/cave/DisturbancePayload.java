package com.minceraft.cave;

import com.minceraft.Minceraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Server -> client: the player's disturbance for the HUD gauge, a camera-shake strength (0-1), and whether a fight is on (intense music). */
public record DisturbancePayload(float value, boolean underground, float shake, boolean intense) implements CustomPacketPayload {
    public static final Type<DisturbancePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "disturbance"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DisturbancePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, DisturbancePayload::value,
            ByteBufCodecs.BOOL, DisturbancePayload::underground,
            ByteBufCodecs.FLOAT, DisturbancePayload::shake,
            ByteBufCodecs.BOOL, DisturbancePayload::intense,
            DisturbancePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
