package com.minceraft.hearts;

import com.minceraft.config.ModConfig;
import com.minceraft.statue.StatueBlock;
import com.minceraft.util.Msg;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Giving some of your own max hearts to another player. Both must be at a statue and the receiver must accept. */
public final class HeartTransfers {
    private record Offer(UUID giver, int amount, long time) {}

    /** receiver -> pending offer */
    private static final Map<UUID, Offer> OFFERS = new HashMap<>();

    private HeartTransfers() {}

    public static void offer(ServerPlayer giver, ServerPlayer receiver, int amount) {
        ModConfig.Hearts cfg = ModConfig.get().hearts;
        if (HeartManager.hearts(giver) - amount < cfg.minHearts) { Msg.bad(giver, "transfer.not_enough", cfg.minHearts); return; }
        if (HeartManager.hearts(receiver) >= cfg.maxHearts) { Msg.bad(giver, "transfer.receiver_full", receiver.getDisplayName()); return; }
        OFFERS.put(receiver.getUUID(), new Offer(giver.getUUID(), amount, giver.level().getGameTime()));
        Msg.info(giver, "transfer.offered", amount, receiver.getDisplayName());
        receiver.sendSystemMessage(Msg.tr("transfer.offer", giver.getDisplayName(), amount).withStyle(ChatFormatting.LIGHT_PURPLE));
        receiver.sendSystemMessage(Component.empty()
                .append(Msg.button("transfer.button.accept", "/hearts accept", ChatFormatting.GREEN))
                .append(Component.literal("  "))
                .append(Msg.button("transfer.button.deny", "/hearts deny", ChatFormatting.RED)));
    }

    public static void accept(ServerPlayer receiver) {
        Offer offer = OFFERS.remove(receiver.getUUID());
        MinecraftServer server = receiver.level().getServer();
        if (offer == null || receiver.level().getGameTime() - offer.time > 60 * 20) { Msg.bad(receiver, "transfer.none"); return; }
        ServerPlayer giver = server.getPlayerList().getPlayer(offer.giver);
        if (giver == null) { Msg.bad(receiver, "transfer.giver_gone"); return; }
        int radius = ModConfig.get().hearts.transferRadius;
        if (!StatueBlock.isNearStatue(giver, radius) || !StatueBlock.isNearStatue(receiver, radius)) {
            Msg.bad(receiver, "transfer.not_at_statue");
            Msg.bad(giver, "transfer.not_at_statue");
            return;
        }
        ModConfig.Hearts cfg = ModConfig.get().hearts;
        int amount = Math.min(offer.amount, Math.min(HeartManager.hearts(giver) - cfg.minHearts, cfg.maxHearts - HeartManager.hearts(receiver)));
        if (amount <= 0) { Msg.bad(receiver, "transfer.failed"); return; }
        HeartManager.changeHearts(server, giver.getUUID(), -amount);
        HeartManager.changeHearts(server, receiver.getUUID(), amount);
        HeartManager.celebrate(receiver);
        Msg.good(receiver, "transfer.received", amount, giver.getDisplayName());
        Msg.good(giver, "transfer.given", amount, receiver.getDisplayName());
    }

    public static void deny(ServerPlayer receiver) {
        Offer offer = OFFERS.remove(receiver.getUUID());
        if (offer == null) { Msg.bad(receiver, "transfer.none"); return; }
        Msg.info(receiver, "transfer.denied_self");
        ServerPlayer giver = receiver.level().getServer().getPlayerList().getPlayer(offer.giver);
        if (giver != null) Msg.info(giver, "transfer.denied", receiver.getDisplayName());
    }
}
