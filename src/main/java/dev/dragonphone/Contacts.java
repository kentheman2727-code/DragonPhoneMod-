package dev.dragonphone;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

/** Names the player added to the phone, kept in the config folder. */
public final class Contacts {
    public static final Set<String> NAMES = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("dragonphone_contacts.txt");

    public static boolean valid(String name) {
        return name.matches("[A-Za-z0-9_.]{1,17}");
    }

    public static void load() {
        try {
            if (Files.exists(FILE)) Files.readAllLines(FILE).stream().filter(Contacts::valid).forEach(NAMES::add);
        } catch (IOException e) {
            System.err.println("Phone Mod could not read contacts: " + e.getMessage());
        }
    }

    public static void save() {
        try {
            Files.write(FILE, NAMES);
        } catch (IOException e) {
            System.err.println("Phone Mod could not save contacts: " + e.getMessage());
        }
    }
}
