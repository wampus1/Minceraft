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
    public Ages ages = new Ages();
    public Caving caving = new Caving();
    public Shrine shrine = new Shrine();
    public Food food = new Food();
    /** Bumped when a default changes, so {@link #migrate} can move untouched old defaults to the new ones. */
    public int configVersion = VERSION;
    private static final int VERSION = 2;

    public static final class Food {
        /** Hearty food (nutrition 5+) heals this many half-hearts per point of nutrition, instantly. */
        public float heartyHealPerNutrition = 0.8f;
        /** Hearty food takes this long to eat at nutrition 5, plus {@code heartyEatPerNutrition} s per point above. */
        public float heartyEatSeconds = 1.5f;
        public float heartyEatPerNutrition = 0.7f;
        public float heartyEatMaxSeconds = 5f;
    }

    public static final class Shrine {
        /** The shrine must be placed at or above this Y, under open sky. */
        public int minY = 63;
        /** Horizontal reach of the shrine's area. */
        public int radius = 400;
        /** Players must be at least this many blocks below the shrine (and out of the sky). */
        public int depthBelow = 20;
        public int intervalMinutes = 5;
        public int glowstoneIntervalMinutes = 3;
        public int redstoneIntervalMinutes = 8;
        /** Most boon levels one player can hold. */
        public int boonCap = 16;
        public int pillarMinDistance = 8;
        public int pillarMaxDistance = 20;
        /** Walking this far from a pending pillar makes it rise again near you. */
        public int pillarFollowDistance = 48;
        /** The owner sees the pillar glow through walls within this range. */
        public int pillarGlowRange = 32;
    }

    public static final class Caving {
        /** Below this Y, with no sky above, a player counts as underground. */
        public int undergroundBelowY = 50;
        /** Seconds under open sky that reset disturbance. */
        public int surfaceResetSeconds = 10;
        /** Players within this range of a mined ore share its disturbance. */
        public int shareRadius = 48;
        public double[] waveThresholds = {30, 70, 120};
        public double collapseThreshold = 180;
        public double tntMultiplier = 1.25;
        public int waveBaseMobs = 10;
        public int waveMobsPerStage = 4;
        public int waveMobsPerExtraPlayer = 6;
        public int waveMinDistance = 12;
        public int waveMaxDistance = 40;
        public int waveSpreadSeconds = 15;
        public int waveBurrowMinutes = 5;
        /** Most skeletons (and strays) and witches one wave sends. */
        public int waveMaxSkeletons = 4;
        public int waveMaxWitches = 3;
        /** Chance a wave mob that isn't enhanced drops a Deep Shard. */
        public double waveShardChance = 0.05;
        /** How long a wave mob takes to climb up out of the floor. */
        public int waveRiseTicks = 40;
        public int collapseRadius = 24;
        public boolean collapseEnabled = true;
        /** At full disturbance a monster digs up every this many seconds while fewer than siegeCap are out. */
        public int siegeIntervalSeconds = 5;
        public int siegeCap = 8;
        /** Scales all disturbance from mining. */
        public double disturbanceRate = 0.5;
    }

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

    public static final class Ages {
        /** Max share of any grind requirement one player may contribute. */
        public double maxShare = 0.15;
        /** Below this overall share a player gets no payout. */
        public double minShareForPayout = 0.04;
        /** With fewer active players than this, the max share becomes 1 / active players. */
        public int fullCapPlayers = 7;
        public java.util.List<AgeDef> ages = com.minceraft.age.DefaultAges.create();
    }

    /** One age: what it costs to leave it and what everyone gets when it ends. */
    public static final class AgeDef {
        public String id;
        public String name;
        public java.util.List<Requirement> toAdvance = new java.util.ArrayList<>();
        public java.util.List<Payout> payout = new java.util.ArrayList<>();
    }

    public static final class Requirement {
        public String id;
        /** Shown in the menu. */
        public String icon;
        /** Accepted item ids. */
        public java.util.List<String> items = new java.util.ArrayList<>();
        /** Or an item tag, e.g. "minecraft:logs". */
        public String tag;
        public int count;
        /** Adventure items have no per-player limit and don't count toward payout share. */
        public boolean adventure;
        /** If above 0, at most this many of each accepted item type count. */
        public int maxPerItem;
    }

    public static final class Payout {
        public String item;
        public int count;
        /** Every player who has ever joined gets {@code count}, instead of splitting a pool among contributors. */
        public boolean perPlayer;
    }

    public static ModConfig get() { return instance; }

    private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("minceraft.json"); }

    public static void load() {
        Path p = path();
        if (Files.exists(p)) {
            try (Reader r = Files.newBufferedReader(p)) {
                ModConfig loaded = GSON.fromJson(r, ModConfig.class);
                if (loaded != null) instance = migrate(loaded, com.google.gson.JsonParser.parseString(Files.readString(p)).getAsJsonObject().has("configVersion"));
            } catch (Exception e) {
                Minceraft.LOG.error("Could not read {}, using defaults", p, e);
            }
        }
        save();
    }

    /** Older files: defaults that changed since are moved to the new ones, unless someone had changed them. */
    public static ModConfig migrate(ModConfig c, boolean versioned) {
        if (!versioned) c.configVersion = 1;
        if (c.configVersion < 2) {
            Shrine s = c.shrine;
            if (s.intervalMinutes == 10 && s.glowstoneIntervalMinutes == 5 && s.redstoneIntervalMinutes == 15) {
                s.intervalMinutes = 5; s.glowstoneIntervalMinutes = 3; s.redstoneIntervalMinutes = 8;
            }
        }
        c.configVersion = VERSION;
        return c;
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
