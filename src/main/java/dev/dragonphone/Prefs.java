package dev.dragonphone;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Everything you can change in the phone's Settings app, kept in one small file in the config folder. */
public final class Prefs {
    public static final int[] ACCENTS = {0xFF703EDC, 0xFF288CD2, 0xFF2EAA5A, 0xFFD7822D, 0xFFD23C46, 0xFFD6479B, 0xFF1FB5B0, 0xFFC9A227};
    public static final String[] ACCENT_NAMES = {"Violet", "Blue", "Green", "Orange", "Red", "Pink", "Teal", "Gold"};

    /** False until the first-run introduction has been finished or skipped. */
    public static boolean setupDone;
    public static int accent;
    public static boolean clock24 = true;
    /** Show a banner at the top of the screen for messages and calls. */
    public static boolean banners = true;
    public static boolean holiday = true;
    /** Classic, Aero, Minimalist or Modern: changes the dock and the pitch of the phone sounds. */
    public static int style;
    public static final String[] STYLE_NAMES = {"Classic", "Aero", "Minimalist", "Modern"};
    public static final float[] STYLE_PITCH = {1.0f, 1.3f, 0.8f, 1.1f};
    public static boolean messageSound = true;
    /** Volume of the phone's own sounds and music, 0 to 100. */
    public static int volume = 100;
    /** How loud calls ring, as a share of the main volume. */
    public static int ringVolume = 100;

    private Prefs() {
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("dragonphone_settings.properties");
    }

    /** Your phone number: the same for you every time, made from your player id. */
    public static String phoneNumber(java.util.UUID id) {
        int digits = Math.floorMod(id.hashCode(), 10000);
        return String.format("555-%04d", digits);
    }

    public static int accentColour() {
        return ACCENTS[Math.floorMod(accent, ACCENTS.length)];
    }

    public static void load() {
        Path file = file();
        if (!Files.exists(file)) return;
        Properties values = new Properties();
        try (Reader in = Files.newBufferedReader(file)) {
            values.load(in);
        } catch (IOException e) {
            System.err.println("Dragon Phone could not read its settings: " + e.getMessage());
            return;
        }
        setupDone = Boolean.parseBoolean(values.getProperty("setupDone", "false"));
        accent = Math.floorMod(number(values, "accent", 0), ACCENTS.length);
        clock24 = Boolean.parseBoolean(values.getProperty("clock24", "true"));
        banners = Boolean.parseBoolean(values.getProperty("banners", "true"));
        holiday = Boolean.parseBoolean(values.getProperty("holiday", "true"));
        try {
            style = Math.max(0, Math.min(3, Integer.parseInt(values.getProperty("style", "0"))));
        } catch (NumberFormatException e) {
            style = 0;
        }
        messageSound = Boolean.parseBoolean(values.getProperty("messageSound", "true"));
        volume = Math.max(0, Math.min(100, number(values, "volume", 100)));
        ringVolume = Math.max(0, Math.min(100, number(values, "ringVolume", 100)));
        PhoneClient.sounds = Boolean.parseBoolean(values.getProperty("sounds", "true"));
        PhoneClient.popOnCall = Boolean.parseBoolean(values.getProperty("popOnCall", "true"));
    }

    public static void save() {
        Properties values = new Properties();
        values.setProperty("setupDone", Boolean.toString(setupDone));
        values.setProperty("accent", Integer.toString(accent));
        values.setProperty("clock24", Boolean.toString(clock24));
        values.setProperty("banners", Boolean.toString(banners));
        values.setProperty("holiday", Boolean.toString(holiday));
        values.setProperty("style", Integer.toString(style));
        values.setProperty("messageSound", Boolean.toString(messageSound));
        values.setProperty("volume", Integer.toString(volume));
        values.setProperty("ringVolume", Integer.toString(ringVolume));
        values.setProperty("sounds", Boolean.toString(PhoneClient.sounds));
        values.setProperty("popOnCall", Boolean.toString(PhoneClient.popOnCall));
        try (Writer out = Files.newBufferedWriter(file())) {
            values.store(out, "Dragon Phone settings");
        } catch (IOException e) {
            System.err.println("Dragon Phone could not save its settings: " + e.getMessage());
        }
    }

    private static int number(Properties values, String key, int fallback) {
        try {
            return Integer.parseInt(values.getProperty(key, Integer.toString(fallback)).strip());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
