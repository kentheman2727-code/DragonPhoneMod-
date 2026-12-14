package dev.dragonphone;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Best scores for the games, one small file each in the config folder. */
public final class Scores {
    private static final Map<String, Integer> BEST = new HashMap<>();

    private Scores() {
    }

    private static Path file(String game) {
        return FabricLoader.getInstance().getConfigDir().resolve("dragonphone_" + game + ".txt");
    }

    public static int best(String game) {
        return BEST.computeIfAbsent(game, key -> {
            try {
                Path file = file(key);
                if (Files.exists(file)) return Integer.parseInt(Files.readString(file).strip());
            } catch (IOException | NumberFormatException e) {
                System.err.println("Dragon Phone could not read the " + key + " best score: " + e.getMessage());
            }
            return 0;
        });
    }

    /** Remembers the score if it beats the best one. */
    public static void submit(String game, int score) {
        if (score <= best(game)) return;
        BEST.put(game, score);
        try {
            Files.writeString(file(game), Integer.toString(score));
        } catch (IOException e) {
            System.err.println("Dragon Phone could not save the " + game + " best score: " + e.getMessage());
        }
    }
}
