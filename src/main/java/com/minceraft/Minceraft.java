package com.minceraft;

import com.minceraft.command.ModCommands;
import com.minceraft.config.ModConfig;
import com.minceraft.duel.DuelManager;
import com.minceraft.hearts.HeartManager;
import com.minceraft.registry.ModBlocks;
import com.minceraft.registry.ModItems;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Minceraft implements ModInitializer {
    public static final String MOD_ID = "minceraft";
    public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        ModConfig.load();
        ModBlocks.init();
        ModItems.init();
        com.minceraft.registry.ModMenus.init();
        HeartManager.init();
        DuelManager.init();
        com.minceraft.age.AgeManager.init();
        com.minceraft.age.AgeRules.init();
        com.minceraft.loot.BossDrops.init();
        com.minceraft.villager.VillagerEvents.init();
        com.minceraft.survival.CombatTweaks.init();
        com.minceraft.cave.PlacedBlocks.init();
        com.minceraft.cave.Disturbance.init();
        com.minceraft.cave.Waves.init();
        com.minceraft.mobs.EnhancedMobs.init();
        com.minceraft.boon.Boons.init();
        com.minceraft.enchant.Enchants.init();
        com.minceraft.boss.Bosses.init();
        com.minceraft.worldgen.WorldGen.init();
        com.minceraft.statue.StatueBuilder.init();
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            com.minceraft.cave.Disturbance.forget(handler.player.getUUID());
            com.minceraft.cloud.CloudBoots.forget(handler.player.getUUID());
            com.minceraft.boon.Boons.forget(handler.player);
            com.minceraft.enchant.Enchants.forget(handler.player.getUUID());
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            com.minceraft.cave.Waves.clear();
            com.minceraft.cave.Collapse.clear();
            com.minceraft.mobs.EnhancedMobs.clear();
            com.minceraft.boon.Boons.clearAll(server);
            com.minceraft.boss.Bosses.clear();
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            com.minceraft.survival.Gliding.tick(server);
            com.minceraft.cloud.CloudBoots.tick(server);
            com.minceraft.cave.Disturbance.tick(server);
            com.minceraft.cave.Waves.tick(server);
            com.minceraft.cave.Collapse.tick(server);
            com.minceraft.mobs.EnhancedMobs.tickServer(server);
            com.minceraft.boon.Boons.tick(server);
            com.minceraft.enchant.Enchants.tick(server);
            com.minceraft.boss.Bosses.tick(server);
        });
        ModCommands.init();
        LOG.info("Minceraft loaded");
    }
}
