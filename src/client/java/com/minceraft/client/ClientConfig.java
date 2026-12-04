package com.minceraft.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/** Client-only options, in config/minceraft-client.json. */
public final class ClientConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static ClientConfig instance = new ClientConfig();

    /** Shake the camera during waves and cave-ins. */
    public boolean cameraShake = true;
    /** Battle music while a wave is on or the cave is collapsing. */
    public boolean battleMusic = true;

    public static ClientConfig get() { return instance; }

    public static void load() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve("minceraft-client.json");
        try {
            if (Files.exists(path)) {
                try (Reader r = Files.newBufferedReader(path)) {
                    ClientConfig c = GSON.fromJson(r, ClientConfig.class);
                    if (c != null) instance = c;
                }
            }
            try (Writer w = Files.newBufferedWriter(path)) { GSON.toJson(instance, w); }
        } catch (Exception e) {
            instance = new ClientConfig();
        }
    }
}
