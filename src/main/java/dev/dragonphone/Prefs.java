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

    public static boolean messageBanners = true;
    public static boolean doNotDisturb;
    /** Show what a message says in its banner. */
    public static boolean previews;
    public static int ringtone;
    public static final String[] RINGTONE_NAMES = {"Bell", "Chime", "Flute", "Pling"};
    /** Who can reach you: 0 everyone, 1 contacts only, 2 nobody. */
    public static int whoMessages;
    public static int whoCalls;
    public static final String[] WHO_NAMES = {"Everyone", "Contacts", "Nobody"};
    /** Size of the phone while you keep playing, as a percentage. */
    public static int phoneSize = 100;
    public static boolean leftHand;
    public static final java.util.Set<String> BLOCKED = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);

    /** Whether someone may message or call you, given the matching "who can" setting. */
    public static boolean allows(String name, int who) {
        if (BLOCKED.contains(name)) return false;
        return who == 0 || who == 1 && Contacts.NAMES.contains(name);
    }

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
        messageBanners = Boolean.parseBoolean(values.getProperty("messageBanners", "true"));
        doNotDisturb = Boolean.parseBoolean(values.getProperty("doNotDisturb", "false"));
        previews = Boolean.parseBoolean(values.getProperty("previews", "false"));
        ringtone = Math.floorMod(number(values, "ringtone", 0), RINGTONE_NAMES.length);
        whoMessages = Math.floorMod(number(values, "whoMessages", 0), WHO_NAMES.length);
        whoCalls = Math.floorMod(number(values, "whoCalls", 0), WHO_NAMES.length);
        phoneSize = Math.max(50, Math.min(100, number(values, "phoneSize", 100)));
        leftHand = Boolean.parseBoolean(values.getProperty("leftHand", "false"));
        BLOCKED.clear();
        for (String name : values.getProperty("blocked", "").split(",")) {
            if (!name.isBlank()) BLOCKED.add(name);
        }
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
        values.setProperty("messageBanners", Boolean.toString(messageBanners));
        values.setProperty("doNotDisturb", Boolean.toString(doNotDisturb));
        values.setProperty("previews", Boolean.toString(previews));
        values.setProperty("ringtone", Integer.toString(ringtone));
        values.setProperty("whoMessages", Integer.toString(whoMessages));
        values.setProperty("whoCalls", Integer.toString(whoCalls));
        values.setProperty("phoneSize", Integer.toString(phoneSize));
        values.setProperty("leftHand", Boolean.toString(leftHand));
        values.setProperty("blocked", String.join(",", BLOCKED));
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
