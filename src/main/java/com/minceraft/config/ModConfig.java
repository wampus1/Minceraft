package com.minceraft.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.minceraft.Minceraft;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/** All tunable numbers. Stored in config/minceraft.json and reloadable with /minceraft reload. */
public final class ModConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static ModConfig instance = new ModConfig();

    public Hearts hearts = new Hearts();
    public Duels duels = new Duels();
    public Statue statue = new Statue();

    public static final class Hearts {
        public boolean keepInventory = true;
        public int startHearts = 10;
        public int maxHearts = 10;
        public int minHearts = 3;
        /** A PvP kill reduces the killer's max hearts too. */
        public boolean killerLosesHeart = true;
        public int killerResistanceSeconds = 90;
        public int killerResistanceAmplifier = 1;
        /** Killing a player at the heart floor who attacked you first costs nothing. */
        public boolean floorSelfDefenseException = true;
        public int firstHitWindowSeconds = 30;
        public int killCreditSeconds = 10;
        public boolean combatLogPenalty = true;
        public int combatTagSeconds = 15;
        public int giftHearts = 2;
        public int giftCooldownActiveDays = 3;
        public int activeDayMinutes = 5;
        public int transferRadius = 8;
    }

    public static final class Duels {
        public int requestTimeoutSeconds = 30;
        public int maxDurationSeconds = 600;
        public int maxDistance = 100;
        public int countdownSeconds = 3;
        public int maxHeartWager = 7;
    }

    public static final class Statue {
        public int interactRadius = 8;
    }

    public static ModConfig get() { return instance; }

    private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("minceraft.json"); }

    public static void load() {
        Path p = path();
        if (Files.exists(p)) {
            try (Reader r = Files.newBufferedReader(p)) {
                ModConfig loaded = GSON.fromJson(r, ModConfig.class);
                if (loaded != null) instance = loaded;
            } catch (Exception e) {
                Minceraft.LOG.error("Could not read {}, using defaults", p, e);
            }
        }
        save();
    }

    public static void save() {
        try {
            Files.createDirectories(path().getParent());
            try (Writer w = Files.newBufferedWriter(path())) { GSON.toJson(instance, w); }
        } catch (IOException e) {
            Minceraft.LOG.error("Could not write config", e);
        }
    }
}
