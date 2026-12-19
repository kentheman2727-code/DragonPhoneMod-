package dev.dragonphone;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

import java.util.ArrayList;
import java.util.List;

/** The Music app: plays Minecraft's music discs through the phone. */
public final class Music {
    /** The disc sounds that have been in the game for a long time, by their sound name. */
    public static final List<String> DISCS = List.of("13", "cat", "blocks", "chirp", "far", "mall", "mellohi",
            "stal", "strad", "ward", "11", "wait", "otherside", "5", "pigstep", "relic");

    /** A tune played note by note with a Minecraft note block sound. Notes look like e4:1 (note, octave, beats). */
    private record Song(String title, java.util.function.Supplier<SoundEvent> instrument, int ticksPerBeat, String notes) {
    }

    private static final List<Song> SONGS = List.of(
            // an original tune of my own, in the style of a chiptune
            new Song("Lava Chicken", () -> net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BIT.value(), 4,
                    "e4:1 e4:1 g4:1 e4:1 a4:2 g4:1 e4:1 d4:1 d4:1 f4:1 d4:1 g4:2 f4:1 d4:1 "
                            + "e4:1 e4:1 g4:1 b4:1 c5:2 b4:1 g4:1 a4:1 g4:1 e4:1 d4:1 e4:3 r:1 "
                            + "c5:1 c5:1 b4:1 g4:1 a4:2 g4:1 e4:1 d4:1 e4:1 g4:1 a4:1 b4:3 r:1 "
                            + "e5:1 d5:1 b4:1 g4:1 a4:1 b4:1 g4:1 e4:1 e4:4"),
            // an old Christmas song, so it is free to play
            new Song("Jingle Bells", () -> net.minecraft.sounds.SoundEvents.NOTE_BLOCK_HARP.value(), 6,
                    "e4:1 e4:1 e4:2 e4:1 e4:1 e4:2 e4:1 g4:1 c4:1.5 d4:.5 e4:4 "
                            + "f4:1 f4:1 f4:1.5 f4:.5 f4:1 e4:1 e4:1 e4:.5 e4:.5 e4:1 d4:1 d4:1 e4:1 d4:2 g4:2 "
                            + "e4:1 e4:1 e4:2 e4:1 e4:1 e4:2 e4:1 g4:1 c4:1.5 d4:.5 e4:4 "
                            + "f4:1 f4:1 f4:1 f4:1 f4:1 e4:1 e4:1 e4:.5 e4:.5 g4:1 g4:1 f4:1 d4:1 c4:4"),
            // also an old carol
            new Song("We Wish You a Merry Christmas", () -> net.minecraft.sounds.SoundEvents.NOTE_BLOCK_HARP.value(), 7,
                    "d4:1 g4:1 g4:.5 a4:.5 g4:.5 f#4:.5 e4:1 e4:1 e4:1 a4:1 a4:.5 b4:.5 a4:.5 g4:.5 f#4:1 d4:1 d4:1 "
                            + "b4:1 b4:.5 c5:.5 b4:.5 a4:.5 g4:1 e4:1 d4:.5 d4:.5 e4:1 a4:1 f#4:1 g4:3 r:1 "
                            + "d4:1 g4:1 g4:.5 a4:.5 g4:.5 f#4:.5 e4:1 e4:1 e4:1 a4:1 a4:.5 b4:.5 a4:.5 g4:.5 f#4:1 d4:1 d4:1 "
                            + "b4:1 b4:.5 c5:.5 b4:.5 a4:.5 g4:1 e4:1 d4:.5 d4:.5 e4:1 a4:1 f#4:1 g4:3"));

    private record Note(long atMs, float pitch) {
    }

    private static List<Note> notes = List.of();
    private static int nextNote;
    private static SoundEvent songSound;
    private static long songEnd;

    private static SimpleSoundInstance current;
    private static int playing = -1;
    private static long started;

    private Music() {
    }

    public static int count() {
        return SONGS.size() + DISCS.size();
    }

    public static String title(int index) {
        if (index < SONGS.size()) return SONGS.get(index).title();
        String name = DISCS.get(index - SONGS.size());
        return Character.isDigit(name.charAt(0)) ? "Disc " + name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    /** Which disc is playing, or -1. A disc that has finished by itself no longer counts. */
    public static int playing() {
        if (playing >= 0 && playing < SONGS.size()) {
            if (System.currentTimeMillis() > songEnd) stop();
            return playing;
        }
        if (playing >= 0 && System.currentTimeMillis() - started > 1500
                && !Minecraft.getInstance().getSoundManager().isActive(current)) {
            playing = -1;
            current = null;
        }
        return playing;
    }

    public static long elapsedSeconds() {
        return playing < 0 ? 0 : (System.currentTimeMillis() - started) / 1000;
    }

    private static int semitones(String name) {
        int base = switch (name.charAt(0)) {
            case 'c' -> 0;
            case 'd' -> 2;
            case 'e' -> 4;
            case 'f' -> 5;
            case 'g' -> 7;
            case 'a' -> 9;
            default -> 11;
        };
        int at = 1;
        if (name.charAt(at) == '#') {
            base++;
            at++;
        }
        return base + (name.charAt(at) - '4') * 12;
    }

    private static void playSong(Song song, int index) {
        List<Note> list = new ArrayList<>();
        long t = 0;
        long beatMs = song.ticksPerBeat() * 50L;
        for (String part : song.notes().split(" ")) {
            String[] bits = part.split(":");
            long length = (long) (Float.parseFloat(bits[1]) * beatMs);
            if (!bits[0].equals("r")) {
                // note block pitch 12 is normal, one step is one half note
                float pitch = (float) Math.pow(2, (semitones(bits[0]) + 6 - 12) / 12.0);
                list.add(new Note(t, Math.max(0.5f, Math.min(2f, pitch))));
            }
            t += length;
        }
        notes = list;
        nextNote = 0;
        songSound = song.instrument().get();
        playing = index;
        started = System.currentTimeMillis();
        songEnd = started + t + 500;
    }

    /** Plays the notes of a song when it is time for them. */
    public static void tick() {
        if (playing < 0 || playing >= SONGS.size()) return;
        long now = System.currentTimeMillis() - started;
        while (nextNote < notes.size() && notes.get(nextNote).atMs() <= now) {
            Note note = notes.get(nextNote++);
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(songSound, note.pitch(), Prefs.volume / 100f));
        }
    }

    public static void play(int index) {
        stop();
        if (index < SONGS.size()) {
            playSong(SONGS.get(index), index);
            return;
        }
        SoundEvent sound = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("minecraft", "music_disc." + DISCS.get(index - SONGS.size())));
        current = SimpleSoundInstance.forUI(sound, 1.0f, Prefs.volume / 100f);
        Minecraft.getInstance().getSoundManager().play(current);
        playing = index;
        started = System.currentTimeMillis();
    }

    public static void stop() {
        if (current != null) Minecraft.getInstance().getSoundManager().stop(current);
        current = null;
        playing = -1;
        notes = List.of();
    }
}
