package com.minceraft.registry;

import com.minceraft.Minceraft;
import com.minceraft.shrine.ShrineMenu;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;

public final class ModMenus {
    public static final MenuType<ShrineMenu> SHRINE = Registry.register(BuiltInRegistries.MENU,
            Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "delvers_shrine"), new MenuType<>(ShrineMenu::new, FeatureFlags.VANILLA_SET));

    public static final MenuType<com.minceraft.statue.StatueMenu> STATUE = Registry.register(BuiltInRegistries.MENU,
            Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "statue"),
            new net.fabricmc.fabric.api.menu.v1.ExtendedMenuType<>(com.minceraft.statue.StatueMenu::new, com.minceraft.statue.StatueMenu.Opening.CODEC));

    public static final MenuType<com.minceraft.age.AgeMenu> AGES = Registry.register(BuiltInRegistries.MENU,
            Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "ages"),
            new net.fabricmc.fabric.api.menu.v1.ExtendedMenuType<>(com.minceraft.age.AgeMenu::new, com.minceraft.age.AgeMenu.Opening.CODEC));

    public static final MenuType<com.minceraft.meal.CookingMenu> COOKING_POT = Registry.register(BuiltInRegistries.MENU,
            Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "cooking_pot"), new MenuType<>(com.minceraft.meal.CookingMenu::new, FeatureFlags.VANILLA_SET));

    private ModMenus() {}

    public static void init() {}
}
