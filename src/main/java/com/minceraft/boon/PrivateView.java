package com.minceraft.boon;

import com.minceraft.mixin.EntityFlagsAccessor;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.List;

/** Visuals only one player sees: glow outlines on real entities and client-side-only entities. */
public final class PrivateView {
    private static final int GLOW_BIT = 1 << 6;

    private PrivateView() {}

    /** Make {@code target} glow (or stop glowing) for {@code viewer} alone. Vanilla resends flags when they change, so call it again periodically. */
    public static void glow(ServerPlayer viewer, Entity target, boolean on) {
        byte flags = target.getEntityData().get(EntityFlagsAccessor.minceraft$flags());
        byte shown = (byte) (on ? flags | GLOW_BIT : flags);
        viewer.connection.send(new ClientboundSetEntityDataPacket(target.getId(),
                List.of(SynchedEntityData.DataValue.create(EntityFlagsAccessor.minceraft$flags(), shown))));
    }

    /** Show an entity that exists only on {@code viewer}'s client. The entity is never added to the world. */
    public static void spawn(ServerPlayer viewer, Entity fake) {
        viewer.connection.send(new ClientboundAddEntityPacket(fake.getId(), fake.getUUID(), fake.getX(), fake.getY(), fake.getZ(),
                fake.getXRot(), fake.getYRot(), fake.getType(), 0, net.minecraft.world.phys.Vec3.ZERO, fake.getYHeadRot()));
        List<SynchedEntityData.DataValue<?>> data = fake.getEntityData().getNonDefaultValues();
        if (data != null) viewer.connection.send(new ClientboundSetEntityDataPacket(fake.getId(), data));
    }

    public static void remove(ServerPlayer viewer, int... ids) {
        if (ids.length > 0) viewer.connection.send(new ClientboundRemoveEntitiesPacket(ids));
    }
}
