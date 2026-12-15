package dev.dragonphone;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.IIOImage;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Photos in chats. A screenshot is shrunk to a small JPEG and sent a piece at a time as hidden messages. */
public final class Pictures {
    public static final String MARK = "~img ";
    private static final int PIECE = 165;
    private static final int MAX_PIECES = 14;
    /** Slow enough that servers do not kick you for spamming. */
    private static final int TICKS_BETWEEN = 30;

    /** Screenshots that can be picked, newest first, filled in as they load. */
    public static final Map<File, Identifier> RECENT = new LinkedHashMap<>();
    private static final Map<String, String[]> ARRIVING = new HashMap<>();
    private static final List<String> QUEUE = new ArrayList<>();
    private static String sendingTo;
    private static byte[] sendingPicture;
    private static int wait;
    private static int total;
    private static int count;

    /** Loads the six newest screenshots for the picker. */
    public static void loadRecent() {
        RECENT.clear();
        File[] files = new File(Minecraft.getInstance().gameDirectory, "screenshots")
                .listFiles((dir, name) -> name.toLowerCase().endsWith(".png"));
        if (files == null) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        for (File file : Arrays.copyOf(files, Math.min(6, files.length))) {
            RECENT.put(file, null);
            CompletableFuture.supplyAsync(() -> shrink(file)).thenAccept(jpeg -> Minecraft.getInstance().execute(() -> {
                if (jpeg != null && RECENT.containsKey(file)) RECENT.put(file, texture(jpeg));
            }));
        }
    }

    private static final Map<File, Identifier> THUMBS = new LinkedHashMap<>();
    private static final java.util.Set<File> LOADING = new java.util.HashSet<>();

    /** A small copy of a photo for the gallery. It loads in the background, so this is empty at first. */
    public static Identifier thumb(File file) {
        Identifier id = THUMBS.get(file);
        if (id != null || !LOADING.add(file)) return id;
        CompletableFuture.supplyAsync(() -> shrink(file)).thenAccept(jpeg -> Minecraft.getInstance().execute(() -> {
            Identifier made = jpeg == null ? null : texture(jpeg);
            if (made != null) THUMBS.put(file, made);
            while (THUMBS.size() > 72) {
                File oldest = THUMBS.keySet().iterator().next();
                Minecraft.getInstance().getTextureManager().release(THUMBS.remove(oldest));
                LOADING.remove(oldest);
            }
        }));
        return null;
    }

    public static void forget(File file) {
        Identifier id = THUMBS.remove(file);
        if (id != null) Minecraft.getInstance().getTextureManager().release(id);
        LOADING.remove(file);
    }

    public static void send(String to, File file) {
        if (sendingTo != null) {
            PhoneClient.popup("Still sending the last photo");
            return;
        }
        byte[] jpeg = shrink(file);
        if (jpeg == null) {
            PhoneClient.popup("Could not read that photo");
            return;
        }
        String data = Base64.getEncoder().encodeToString(jpeg);
        String id = UUID.randomUUID().toString().substring(0, 4);
        total = (data.length() + PIECE - 1) / PIECE;
        for (int i = 0; i < total; i++) {
            QUEUE.add(MARK + id + " " + i + " " + total + " "
                    + data.substring(i * PIECE, Math.min(data.length(), (i + 1) * PIECE)));
        }
        sendingTo = to;
        sendingPicture = jpeg;
        count = 0;
        wait = 0;
    }

    public static void tick(Minecraft client) {
        if (sendingTo == null || client.getConnection() == null || --wait > 0) return;
        if (client.getConnection().getPlayerInfo(sendingTo) == null) {
            PhoneClient.popup(sendingTo + " is offline, photo not sent");
            reset();
            return;
        }
        PhoneClient.send("msg", sendingTo, QUEUE.remove(0));
        wait = TICKS_BETWEEN;
        count++;
        if (QUEUE.isEmpty()) {
            PhoneClient.chat(sendingTo).add(new PhoneClient.Message(true, "Photo", texture(sendingPicture)));
            PhoneClient.popup("Photo sent");
            sendingTo = null;
        } else {
            PhoneClient.popup("Sending photo " + count + "/" + total);
        }
    }

    /** One piece of a photo from a friend. */
    public static void piece(String from, String text) {
        String[] parts = text.split(" ");
        if (parts.length != 5) return;
        try {
            int index = Integer.parseInt(parts[2]);
            int size = Integer.parseInt(parts[3]);
            if (size < 1 || size > MAX_PIECES || index < 0 || index >= size || parts[4].length() > PIECE) return;
            if (ARRIVING.size() > 8) ARRIVING.clear();
            String key = from + " " + parts[1];
            String[] pieces = ARRIVING.computeIfAbsent(key, k -> new String[size]);
            if (pieces.length != size) return;
            pieces[index] = parts[4];
            for (String piece : pieces) {
                if (piece == null) return;
            }
            ARRIVING.remove(key);
            Identifier picture = texture(Base64.getDecoder().decode(String.join("", pieces)));
            if (picture == null) return;
            PhoneClient.chat(from).add(new PhoneClient.Message(false, "Photo", picture));
            PhoneClient.UNREAD.merge(from, 1, Integer::sum);
            PhoneClient.popup("New photo from " + from);
        } catch (IllegalArgumentException e) {
            System.err.println("Phone Mod got a broken photo piece: " + e.getMessage());
        }
    }

    public static void reset() {
        QUEUE.clear();
        ARRIVING.clear();
        sendingTo = null;
    }

    /** Shrinks a screenshot until it is small enough to send. */
    private static byte[] shrink(File file) {
        try {
            BufferedImage full = ImageIO.read(file);
            if (full == null) return null;
            for (int[] choice : new int[][]{{96, 54, 6}, {96, 54, 4}, {80, 45, 4}, {64, 36, 4}, {64, 36, 2}}) {
                BufferedImage small = new BufferedImage(choice[0], choice[1], BufferedImage.TYPE_INT_RGB);
                Graphics2D g = small.createGraphics();
                g.drawImage(full.getScaledInstance(choice[0], choice[1], Image.SCALE_AREA_AVERAGING), 0, 0, null);
                g.dispose();
                var writer = ImageIO.getImageWritersByFormatName("jpg").next();
                ImageWriteParam quality = writer.getDefaultWriteParam();
                quality.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                quality.setCompressionQuality(choice[2] / 10f);
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (ImageOutputStream out = ImageIO.createImageOutputStream(bytes)) {
                    writer.setOutput(out);
                    writer.write(null, new IIOImage(small, null, null), quality);
                } finally {
                    writer.dispose();
                }
                if (bytes.size() * 4 / 3 + 4 <= PIECE * MAX_PIECES) return bytes.toByteArray();
            }
        } catch (IOException e) {
            System.err.println("Phone Mod could not shrink a photo: " + e.getMessage());
        }
        return null;
    }

    /** Turns JPEG bytes into something the phone can draw. Only small pictures are accepted. */
    private static Identifier texture(byte[] jpeg) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(jpeg))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return null;
            ImageReader reader = readers.next();
            BufferedImage picture;
            try {
                reader.setInput(in);
                if (!reader.getFormatName().equalsIgnoreCase("jpeg") || reader.getWidth(0) > 96 || reader.getHeight(0) > 96) {
                    return null;
                }
                picture = reader.read(0);
            } finally {
                reader.dispose();
            }
            NativeImage image = new NativeImage(96, 54, false);
            for (int x = 0; x < 96; x++) {
                for (int y = 0; y < 54; y++) {
                    image.setPixel(x, y, 0xFF000000 | picture.getRGB(x * picture.getWidth() / 96, y * picture.getHeight() / 54));
                }
            }
            Identifier id = Identifier.fromNamespaceAndPath("dragonphone", "photo/" + UUID.randomUUID().toString().substring(0, 8));
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image));
            return id;
        } catch (IOException e) {
            System.err.println("Phone Mod could not open a photo: " + e.getMessage());
            return null;
        }
    }
}
