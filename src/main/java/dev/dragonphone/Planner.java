package dev.dragonphone;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Your notes and calendar events, kept in one small text file in the config folder. */
public final class Planner {
    /** A line of text; the date is empty for a note and yyyy-mm-dd for an event. */
    public record Entry(String date, String text) {
    }

    private static final List<Entry> ENTRIES = new ArrayList<>();
    private static boolean loaded;

    private Planner() {
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("dragonphone_planner.txt");
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        try {
            if (!Files.exists(file())) return;
            for (String line : Files.readAllLines(file(), StandardCharsets.UTF_8)) {
                int tab = line.indexOf('\t');
                if (tab >= 0) ENTRIES.add(new Entry(line.substring(0, tab), line.substring(tab + 1)));
            }
        } catch (IOException e) {
            System.err.println("Dragon Phone could not read your notes: " + e.getMessage());
        }
    }

    private static void save() {
        List<String> lines = new ArrayList<>();
        for (Entry entry : ENTRIES) lines.add(entry.date() + "\t" + entry.text());
        try {
            Files.write(file(), lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("Dragon Phone could not save your notes: " + e.getMessage());
        }
    }

    private static List<Entry> on(String date) {
        load();
        return ENTRIES.stream().filter(entry -> entry.date().equals(date)).toList();
    }

    public static List<Entry> notes() {
        return on("");
    }

    public static List<Entry> events(LocalDate day) {
        return on(day.toString());
    }

    public static void addNote(String text) {
        add(new Entry("", text));
    }

    public static void addEvent(LocalDate day, String text) {
        add(new Entry(day.toString(), text));
    }

    private static void add(Entry entry) {
        load();
        ENTRIES.add(entry);
        save();
    }

    public static void remove(Entry entry) {
        load();
        if (ENTRIES.remove(entry)) save();
    }
}
