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
        HeartManager.init();
        DuelManager.init();
        com.minceraft.age.AgeManager.init();
        com.minceraft.age.AgeRules.init();
        com.minceraft.loot.BossDrops.init();
        com.minceraft.villager.VillagerEvents.init();
        com.minceraft.survival.CombatTweaks.init();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            com.minceraft.survival.Gliding.tick(server);
            com.minceraft.cloud.CloudBoots.tick(server);
        });
        ModCommands.init();
        LOG.info("Minceraft loaded");
    }
}
