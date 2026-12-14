package dev.dragonphone;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Spots you saved in the Maps app, with the way and distance back to them. */
public final class Places {
    public record Spot(String name, String dimension, int x, int y, int z) {
    }

    public static final int MAX = 20;
    private static final String[] POINTS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    private static final List<Spot> SPOTS = new ArrayList<>();
    private static boolean loaded;

    private Places() {
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("dragonphone_places.txt");
    }

    public static List<Spot> all() {
        load();
        return List.copyOf(SPOTS);
    }

    /** Saves where you are now. Returns false when the list is full. */
    public static boolean add(String dimension, int x, int y, int z) {
        load();
        if (SPOTS.size() >= MAX) return false;
        SPOTS.add(new Spot("Spot " + nextNumber(), dimension, x, y, z));
        save();
        return true;
    }

    public static void remove(Spot spot) {
        load();
        if (SPOTS.remove(spot)) save();
    }

    private static int nextNumber() {
        int number = 1;
        while (true) {
            String name = "Spot " + number;
            if (SPOTS.stream().noneMatch(spot -> spot.name().equals(name))) return number;
            number++;
        }
    }

    /** The compass point to walk towards to get from (0, 0) to (dx, dz). North is up the map, which is negative z. */
    public static String direction(double dx, double dz) {
        double bearing = Math.toDegrees(Math.atan2(dx, -dz));
        int index = Math.floorMod((int) Math.round(bearing / 45.0), 8);
        return POINTS[index];
    }

    public static int distance(double dx, double dz) {
        return (int) Math.round(Math.sqrt(dx * dx + dz * dz));
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        Path file = file();
        try {
            if (!Files.exists(file)) return;
            for (String line : Files.readAllLines(file)) {
                String[] parts = line.split("\\|");
                if (parts.length != 5) continue;
                try {
                    SPOTS.add(new Spot(parts[0], parts[1], Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), Integer.parseInt(parts[4])));
                } catch (NumberFormatException ignored) {
                    // a damaged line is skipped, the rest still load
                }
            }
        } catch (IOException e) {
            System.err.println("Dragon Phone could not read your saved spots: " + e.getMessage());
        }
    }

    private static void save() {
        List<String> lines = new ArrayList<>();
        for (Spot spot : SPOTS) {
            lines.add(spot.name().replace('|', ' ') + "|" + spot.dimension().replace('|', ' ') + "|" + spot.x() + "|" + spot.y() + "|" + spot.z());
        }
        try {
            Files.write(file(), lines);
        } catch (IOException e) {
            System.err.println("Dragon Phone could not save your spots: " + e.getMessage());
        }
    }
}
