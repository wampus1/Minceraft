package com.minceraft.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;

public class MinceraftClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // There's no hunger in Minceraft: food heals directly, so the food bar is hidden.
        HudElementRegistry.removeElement(VanillaHudElements.FOOD_BAR);
        ClientConfig.load();
        ClientDisturbance.init();
        ClientBoons.init();
        CloudWalk.init();
        net.minecraft.client.gui.screens.MenuScreens.register(com.minceraft.registry.ModMenus.SHRINE, com.minceraft.client.screen.ShrineScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(com.minceraft.registry.ModMenus.STATUE, com.minceraft.client.screen.StatueScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(com.minceraft.registry.ModMenus.AGES, com.minceraft.client.screen.AgeScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(com.minceraft.registry.ModMenus.COOKING_POT, com.minceraft.client.screen.CookingScreen::new);
    }
}
