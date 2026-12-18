package dev.dragonphone;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The App Store: which games exist, and which of them are installed on your phone. */
public final class Apps {
    public record Game(String id, String name, String icon) {
    }

    public static final List<Game> GAMES = List.of(
            new Game("gemgrid", "Gem Grid", "gemgrid"),
            new Game("cubedash", "Cube Dash", "cubedash"),
            new Game("snake", "Snake", "snake"),
            new Game("skyhop", "Sky Hop", "skyhop"),
            new Game("chess", "Chess", "chess"),
            new Game("watch", "Watch", "watch"),
            new Game("blockgram", "Blockgram", "blockgram"));

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("dragonphone_apps.txt");
    /** In the order they were installed, which is the order they show on the home screen. */
    private static final Set<String> INSTALLED = new LinkedHashSet<>();
    private static boolean loaded;

    private Apps() {
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        try {
            if (Files.exists(FILE)) {
                for (String line : Files.readAllLines(FILE)) {
                    String id = line.strip();
                    if (GAMES.stream().anyMatch(game -> game.id().equals(id))) INSTALLED.add(id);
                }
            }
        } catch (IOException e) {
            System.err.println("Dragon Phone could not read your apps: " + e.getMessage());
        }
    }

    private static void save() {
        try {
            Files.write(FILE, INSTALLED);
        } catch (IOException e) {
            System.err.println("Dragon Phone could not save your apps: " + e.getMessage());
        }
    }

    public static boolean installed(String id) {
        load();
        return INSTALLED.contains(id);
    }

    public static void install(String id) {
        load();
        if (INSTALLED.add(id)) save();
    }

    public static void remove(String id) {
        load();
        if (INSTALLED.remove(id)) save();
    }

    /** The installed games, in the order they were installed. */
    public static List<Game> installedGames() {
        load();
        List<Game> out = new ArrayList<>();
        for (String id : INSTALLED) {
            GAMES.stream().filter(game -> game.id().equals(id)).findFirst().ifPresent(out::add);
        }
        return out;
    }
}
