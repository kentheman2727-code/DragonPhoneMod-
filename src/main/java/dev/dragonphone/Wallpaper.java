package dev.dragonphone;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Which of the five phone backgrounds is picked, saved in the config folder. */
public final class Wallpaper {
    public static final String[] FILES = {"winter", "phone", "phone1", "phone2", "phone3", "phone4"};
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("dragonphone_wallpaper.txt");
    public static int chosen;

    public static void load() {
        try {
            if (Files.exists(FILE)) chosen = Math.floorMod(Integer.parseInt(Files.readString(FILE).strip()), FILES.length);
        } catch (IOException | NumberFormatException e) {
            System.err.println("Phone Mod could not read the wallpaper: " + e.getMessage());
        }
    }

    public static void choose(int index) {
        chosen = index;
        try {
            Files.writeString(FILE, Integer.toString(index));
        } catch (IOException e) {
            System.err.println("Phone Mod could not save the wallpaper: " + e.getMessage());
        }
    }
}
