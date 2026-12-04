package com.minceraft.age;

import com.minceraft.config.ModConfig.AgeDef;
import com.minceraft.config.ModConfig.Payout;
import com.minceraft.config.ModConfig.Requirement;

import java.util.ArrayList;
import java.util.List;

/** The default age ladder from the design. Server owners can change it in config/minceraft.json. */
public final class DefaultAges {
    private DefaultAges() {}

    public static List<AgeDef> create() {
        List<AgeDef> list = new ArrayList<>();

        AgeDef iron = age("iron", "Iron Age");
        iron.toAdvance.add(req("raw_iron", "minecraft:raw_iron", 128, false, "minecraft:raw_iron"));
        iron.toAdvance.add(req("coal", "minecraft:coal", 128, false, "minecraft:coal", "minecraft:charcoal"));
        Requirement wood = req("wood", "minecraft:oak_log", 128, false);
        wood.tag = "minecraft:logs";
        iron.toAdvance.add(wood);
        iron.toAdvance.add(req("diamonds", "minecraft:diamond", 32, false, "minecraft:diamond"));
        iron.toAdvance.add(req("elder_eyes", "minceraft:elder_eye", 2, true, "minceraft:elder_eye"));
        iron.payout.add(pay("minecraft:diamond", 256, false));
        iron.payout.add(pay("minecraft:iron_ingot", 64, false));
        iron.payout.add(pay("minecraft:oak_log", 128, false));
        list.add(iron);

        AgeDef diamond = age("diamond", "Diamond Age");
        diamond.toAdvance.add(req("redstone", "minecraft:redstone", 228, false, "minecraft:redstone"));
        diamond.toAdvance.add(req("diamonds", "minecraft:diamond", 48, false, "minecraft:diamond"));
        Requirement crafted = req("redstone_items", "minecraft:repeater", 64, false,
                "minecraft:repeater", "minecraft:redstone_torch", "minecraft:piston", "minecraft:sticky_piston",
                "minecraft:observer", "minecraft:dispenser", "minecraft:dropper", "minecraft:redstone_lamp",
                "minecraft:note_block", "minecraft:powered_rail", "minecraft:detector_rail", "minecraft:activator_rail",
                "minecraft:target", "minecraft:compass", "minecraft:clock");
        crafted.maxPerItem = 16;
        diamond.toAdvance.add(crafted);
        diamond.toAdvance.add(req("ominous_keys", "minecraft:ominous_trial_key", 4, true, "minecraft:ominous_trial_key"));
        diamond.toAdvance.add(req("boss_core", "minceraft:boss_core", 1, true, "minceraft:boss_core"));
        diamond.payout.add(pay("minecraft:redstone_block", 128, false));
        diamond.payout.add(pay("minecraft:quartz", 128, false));
        diamond.payout.add(pay("minecraft:diamond", 32, false));
        diamond.payout.add(pay("minecraft:iron_ingot", 64, false));
        diamond.payout.add(pay("minceraft:boss_key", 1, true));
        list.add(diamond);

        AgeDef redstone = age("redstone", "Redstone Age");
        redstone.toAdvance.add(req("echo_shards", "minecraft:echo_shard", 4, true, "minecraft:echo_shard"));
        redstone.toAdvance.add(req("warden_catalyst", "minceraft:warden_catalyst", 1, true, "minceraft:warden_catalyst"));
        list.add(redstone);

        // Costs for these two are still to be decided; until then an operator advances them with /minceraft age set.
        list.add(age("dimensional", "Dimensional Age"));
        list.add(age("enchanting", "Enchanting Age"));
        list.add(age("netherite", "Netherite Age"));
        return list;
    }

    private static AgeDef age(String id, String name) {
        AgeDef a = new AgeDef();
        a.id = id;
        a.name = name;
        return a;
    }

    private static Requirement req(String id, String icon, int count, boolean adventure, String... items) {
        Requirement r = new Requirement();
        r.id = id;
        r.icon = icon;
        r.count = count;
        r.adventure = adventure;
        r.items = new ArrayList<>(List.of(items));
        return r;
    }

    private static Payout pay(String item, int count, boolean perPlayer) {
        Payout p = new Payout();
        p.item = item;
        p.count = count;
        p.perPlayer = perPlayer;
        return p;
    }
}
