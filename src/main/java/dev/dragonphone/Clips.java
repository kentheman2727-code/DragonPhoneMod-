package dev.dragonphone;

import net.minecraft.client.Minecraft;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Short silent video clips: a handful of small pictures played one after another. A clip file starts
 * with "DCL1", then the pictures per second, how many pictures, and each picture with its length.
 */
public final class Clips {
    public static final int FPS = 10;
    public static final int MAX_FRAMES = 60;

    private Clips() {
    }

    public static File folder() {
        File dir = new File(Minecraft.getInstance().gameDirectory, "dragonphone_clips");
        dir.mkdirs();
        return dir;
    }

    public static byte[] pack(List<byte[]> frames, int fps) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.writeBytes(new byte[]{'D', 'C', 'L', '1', (byte) fps, (byte) (frames.size() >> 8), (byte) frames.size()});
        for (byte[] frame : frames) {
            out.write(frame.length >> 16 & 255);
            out.write(frame.length >> 8 & 255);
            out.write(frame.length & 255);
            out.writeBytes(frame);
        }
        return out.toByteArray();
    }

    public static int fps(byte[] clip) {
        return clip.length > 4 && clip[4] > 0 ? clip[4] : FPS;
    }

    /** The pictures inside a clip, or an empty list if it is damaged. */
    public static List<byte[]> unpack(byte[] clip) {
        List<byte[]> frames = new ArrayList<>();
        if (clip.length < 7 || clip[0] != 'D' || clip[1] != 'C' || clip[2] != 'L' || clip[3] != '1') return frames;
        int count = (clip[5] & 255) << 8 | clip[6] & 255;
        int at = 7;
        for (int i = 0; i < count && i < 200; i++) {
            if (at + 3 > clip.length) break;
            int length = (clip[at] & 255) << 16 | (clip[at + 1] & 255) << 8 | clip[at + 2] & 255;
            at += 3;
            if (length <= 0 || at + length > clip.length) break;
            frames.add(Arrays.copyOfRange(clip, at, at + length));
            at += length;
        }
        return frames;
    }

    public static File save(byte[] clip) {
        File file = new File(folder(), System.currentTimeMillis() + ".dpclip");
        try {
            Files.write(file.toPath(), clip);
            return file;
        } catch (IOException e) {
            System.err.println("Phone Mod could not save a clip: " + e.getMessage());
            return null;
        }
    }

    /** Your newest clips, newest first. */
    public static List<File> recent(int count) {
        File[] files = folder().listFiles((dir, name) -> name.endsWith(".dpclip"));
        if (files == null) return List.of();
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        return List.of(Arrays.copyOf(files, Math.min(count, files.length)));
    }
}
