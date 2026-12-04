package com.minceraft.villager;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;

public final class VillagerEvents {
    private VillagerEvents() {}

    public static void init() {
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() || !(player instanceof ServerPlayer sp) || !(entity instanceof Villager v)) return InteractionResult.PASS;
            if (player.isSpectator() || v.isBaby() || !VillagerLife.isCramped(v)) return InteractionResult.PASS;
            if (!player.getItemInHand(hand).isEmpty() && player.getItemInHand(hand).is(net.minecraft.world.item.Items.NAME_TAG)) return InteractionResult.PASS;
            if (hand != net.minecraft.world.InteractionHand.MAIN_HAND) return InteractionResult.FAIL;
            VillagerLife.refuse(v, sp);
            return VillagerLife.isCramped(v) ? InteractionResult.FAIL : InteractionResult.PASS;
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity.entityTags().contains(VillagerLife.TAG_TEMP)) entity.discard();
            if (entity instanceof IronGolem g) Golems.onLoad(g);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> VillagerLife.tickBubbles(server.overworld().getGameTime()));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> VillagerLife.clearBubbles());
    }
}
