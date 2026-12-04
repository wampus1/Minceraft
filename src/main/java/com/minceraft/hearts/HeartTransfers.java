package com.minceraft.hearts;

import com.minceraft.config.ModConfig;
import com.minceraft.registry.ModItems;
import com.minceraft.statue.StatueBlock;
import com.minceraft.util.Fx;
import com.mojang.math.Transformation;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Brightness;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Giving some of your own max hearts to another player, at a statue. The offered heart floats
 * above the giver's head; the receiver takes it by right-clicking them. An offer left alone fades
 * after a minute.
 */
public final class HeartTransfers {
    public static final String OFFER_TAG = "minceraft_heart_offer";
    private static final int EXPIRE_TICKS = 60 * 20;

    private record Offer(UUID giver, int amount, long time, Display.ItemDisplay heart) {}

    /** receiver -> pending offer */
    private static final Map<UUID, Offer> OFFERS = new HashMap<>();

    private HeartTransfers() {}

    public static void init() {
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() || !(player instanceof ServerPlayer receiver) || !(entity instanceof ServerPlayer giver)) return InteractionResult.PASS;
            Offer o = OFFERS.get(receiver.getUUID());
            if (o == null || !o.giver.equals(giver.getUUID())) return InteractionResult.PASS;
            accept(receiver);
            return InteractionResult.SUCCESS;
        });
        // The offered heart bobs along above the giver's head.
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (Offer o : OFFERS.values()) {
                ServerPlayer giver = server.getPlayerList().getPlayer(o.giver);
                if (giver != null && giver.level() == o.heart.level() && !o.heart.isRemoved()) o.heart.setPos(above(giver));
            }
        });
        // Offer hearts are never saved: drop any that come back from disk.
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity.entityTags().contains(OFFER_TAG) && OFFERS.values().stream().noneMatch(o -> o.heart == entity)) entity.discard();
        });
    }

    public static void offer(ServerPlayer giver, ServerPlayer receiver, int amount) {
        ModConfig.Hearts cfg = ModConfig.get().hearts;
        if (HeartManager.hearts(giver) - amount < cfg.minHearts || HeartManager.hearts(receiver) >= cfg.maxHearts) { Fx.deny(giver); return; }
        Offer old = OFFERS.remove(receiver.getUUID());
        if (old != null) old.heart.discard();
        Display.ItemDisplay heart = EntityTypes.ITEM_DISPLAY.create(giver.level(), EntitySpawnReason.TRIGGERED);
        if (heart == null) return;
        heart.setItemStack(new ItemStack(ModItems.HEART_TOKEN, amount));
        heart.setItemTransform(ItemDisplayContext.FIXED);
        heart.setBillboardConstraints(Display.BillboardConstraints.VERTICAL);
        heart.setBrightnessOverride(new Brightness(15, 15));
        float sc = amount > 1 ? 0.7f : 0.55f;
        heart.setTransformation(new Transformation(new Vector3f(0, 0.45f, 0), null, new Vector3f(sc, sc, sc), null));
        heart.addTag(OFFER_TAG);
        heart.setPosRotInterpolationDuration(2);
        heart.setPos(above(giver));
        // Register first: the load hook discards offer hearts it doesn't know about.
        OFFERS.put(receiver.getUUID(), new Offer(giver.getUUID(), amount, giver.level().getGameTime(), heart));
        giver.level().addFreshEntity(heart);
        giver.level().playSound(null, giver.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0f, 1.3f);
        Fx.hear(receiver, SoundEvents.AMETHYST_BLOCK_CHIME, giver.getEyePosition(), 1.0f, 1.5f);
    }

    private static Vec3 above(ServerPlayer giver) {
        double bob = Math.sin(giver.level().getGameTime() / 8.0) * 0.08;
        return giver.position().add(0, giver.getBbHeight() + 0.15 + bob, 0);
    }

    /** Once a second: hearts trickle from the giver toward the receiver; old or broken offers fade. */
    static void tick(MinecraftServer server) {
        Iterator<Map.Entry<UUID, Offer>> it = OFFERS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Offer> e = it.next();
            Offer o = e.getValue();
            ServerPlayer giver = server.getPlayerList().getPlayer(o.giver);
            ServerPlayer receiver = server.getPlayerList().getPlayer(e.getKey());
            boolean expired = giver == null || receiver == null || giver.isDeadOrDying()
                    || giver.level().getGameTime() - o.time > EXPIRE_TICKS || o.heart.isRemoved();
            if (expired) {
                fade(o, giver);
                it.remove();
                continue;
            }
            if (receiver.level() == giver.level() && receiver.distanceToSqr(giver) < 24 * 24) {
                Vec3 from = giver.getEyePosition().add(0, 0.8, 0);
                Vec3 step = receiver.getEyePosition().subtract(from).scale(0.25);
                Fx.see(receiver, ParticleTypes.HEART, from.add(step), 1, 0.05, 0);
            }
        }
    }

    public static void accept(ServerPlayer receiver) {
        Offer offer = OFFERS.remove(receiver.getUUID());
        MinecraftServer server = receiver.level().getServer();
        if (offer == null) { Fx.deny(receiver); return; }
        ServerPlayer giver = server.getPlayerList().getPlayer(offer.giver);
        int radius = ModConfig.get().hearts.transferRadius;
        ModConfig.Hearts cfg = ModConfig.get().hearts;
        if (giver == null || !StatueBlock.isNearStatue(giver, radius) || !StatueBlock.isNearStatue(receiver, radius)) {
            // Hearts only change hands at the statue: the offer stays up until you both go there.
            OFFERS.put(receiver.getUUID(), offer);
            Fx.deny(receiver, offer.heart.position().add(0, 0.5, 0));
            return;
        }
        int amount = Math.min(offer.amount, Math.min(HeartManager.hearts(giver) - cfg.minHearts, cfg.maxHearts - HeartManager.hearts(receiver)));
        offer.heart.discard();
        if (amount <= 0) { Fx.deny(receiver); return; }
        HeartManager.changeHearts(server, giver.getUUID(), -amount);
        HeartManager.changeHearts(server, receiver.getUUID(), amount);
        // The heart flies across: a trail of hearts from giver to receiver.
        Vec3 from = giver.getEyePosition().add(0, 0.8, 0), to = receiver.getEyePosition();
        for (int i = 0; i <= 8; i++) Fx.burst(receiver.level(), ParticleTypes.HEART, from.lerp(to, i / 8.0), 1, 0.05, 0);
        HeartManager.celebrate(receiver);
        Fx.hear(giver, SoundEvents.AMETHYST_BLOCK_BREAK, 1.0f, 1.2f);
    }

    public static void deny(ServerPlayer receiver) {
        Offer offer = OFFERS.remove(receiver.getUUID());
        if (offer == null) { Fx.deny(receiver); return; }
        fade(offer, receiver.level().getServer().getPlayerList().getPlayer(offer.giver));
    }

    /** The offered heart dissolves into smoke and the giver hears it go. */
    private static void fade(Offer o, ServerPlayer giver) {
        if (!o.heart.isRemoved() && o.heart.level() instanceof net.minecraft.server.level.ServerLevel level) {
            Fx.burst(level, ParticleTypes.SMOKE, o.heart.position().add(0, 0.5, 0), 8, 0.15, 0.01);
        }
        o.heart.discard();
        if (giver != null) Fx.hear(giver, SoundEvents.BEACON_DEACTIVATE, 0.5f, 1.6f);
    }
}
