package dev.dragonphone;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

import java.util.List;

/** The Music app: plays Minecraft's music discs through the phone. */
public final class Music {
    /** The disc sounds that have been in the game for a long time, by their sound name. */
    public static final List<String> DISCS = List.of("13", "cat", "blocks", "chirp", "far", "mall", "mellohi",
            "stal", "strad", "ward", "11", "wait", "otherside", "5", "pigstep", "relic");

    private static SimpleSoundInstance current;
    private static int playing = -1;
    private static long started;

    private Music() {
    }

    public static String title(int index) {
        String name = DISCS.get(index);
        return Character.isDigit(name.charAt(0)) ? "Disc " + name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    /** Which disc is playing, or -1. A disc that has finished by itself no longer counts. */
    public static int playing() {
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

    public static void play(int index) {
        stop();
        SoundEvent sound = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("minecraft", "music_disc." + DISCS.get(index)));
        current = SimpleSoundInstance.forUI(sound, 1.0f, Prefs.volume / 100f);
        Minecraft.getInstance().getSoundManager().play(current);
        playing = index;
        started = System.currentTimeMillis();
    }

    public static void stop() {
        if (current != null) Minecraft.getInstance().getSoundManager().stop(current);
        current = null;
        playing = -1;
    }
}
