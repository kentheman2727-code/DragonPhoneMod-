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
    private static final int PIECE = 210;
    private static final int MAX_PIECES = 16;
    /** Each hidden message letter carries 14 bits instead of the 6 of normal text, so far more picture fits. */
    private static final int BITS = 14;
    private static final char FIRST = '\u4E00';
    /** Slow enough that servers do not kick you for spamming. */
    private static final int TICKS_BETWEEN = 25;

    private static String pack(byte[] data) {
        StringBuilder out = new StringBuilder();
        int buffer = 0;
        int bits = 0;
        for (byte b : data) {
            buffer = buffer << 8 | (b & 255);
            bits += 8;
            while (bits >= BITS) {
                out.append((char) (FIRST + (buffer >> (bits - BITS) & ((1 << BITS) - 1))));
                bits -= BITS;
            }
            buffer &= (1 << bits) - 1;
        }
        if (bits > 0) out.append((char) (FIRST + (buffer << (BITS - bits) & ((1 << BITS) - 1))));
        return out.toString();
    }

    private static byte[] unpack(String text) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int buffer = 0;
        int bits = 0;
        for (int i = 0; i < text.length(); i++) {
            int value = text.charAt(i) - FIRST;
            if (value < 0 || value >= 1 << BITS) throw new IllegalArgumentException("bad letter");
            buffer = buffer << BITS | value;
            bits += BITS;
            while (bits >= 8) {
                out.write(buffer >> (bits - 8) & 255);
                bits -= 8;
            }
            buffer &= (1 << bits) - 1;
        }
        return out.toByteArray();
    }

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
            CompletableFuture.supplyAsync(() -> scaled(file, 192, 108)).thenAccept(image -> Minecraft.getInstance().execute(() -> {
                if (image != null && RECENT.containsKey(file)) RECENT.put(file, textureOf(image));
            }));
        }
    }

    private static final Map<File, Identifier> THUMBS = new LinkedHashMap<>();
    private static final java.util.Set<File> LOADING = new java.util.HashSet<>();

    /** A small copy of a photo for the gallery. It loads in the background, so this is empty at first. */
    public static Identifier thumb(File file) {
        Identifier id = THUMBS.get(file);
        if (id != null || !LOADING.add(file)) return id;
        CompletableFuture.supplyAsync(() -> scaled(file, 144, 81)).thenAccept(image -> Minecraft.getInstance().execute(() -> {
            Identifier made = image == null ? null : textureOf(image);
            if (made != null) THUMBS.put(file, made);
            while (THUMBS.size() > 72) {
                File oldest = THUMBS.keySet().iterator().next();
                Minecraft.getInstance().getTextureManager().release(THUMBS.remove(oldest));
                LOADING.remove(oldest);
            }
        }));
        return null;
    }

    private static File bigFor;
    private static Identifier big;
    private static boolean bigLoading;

    /** A sharp copy of one of your photos for looking at it close up. Empty until it has loaded. */
    public static Identifier big(File file) {
        if (file.equals(bigFor)) return big;
        if (bigLoading) return null;
        if (big != null) Minecraft.getInstance().getTextureManager().release(big);
        big = null;
        bigFor = file;
        bigLoading = true;
        CompletableFuture.supplyAsync(() -> scaled(file, 960, 540)).thenAccept(image -> Minecraft.getInstance().execute(() -> {
            bigLoading = false;
            if (image != null && file.equals(bigFor)) big = textureOf(image);
        }));
        return null;
    }

    /** The photo shrunk with a smooth filter, or null if it cannot be read. */
    private static BufferedImage scaled(File file, int width, int height) {
        try {
            BufferedImage full = ImageIO.read(file);
            if (full == null) return null;
            BufferedImage out = full;
            // halve step by step so the result stays smooth instead of jagged
            int w = full.getWidth();
            int h = full.getHeight();
            while (w / 2 >= width && h / 2 >= height) {
                w /= 2;
                h /= 2;
                BufferedImage half = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = half.createGraphics();
                g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(out, 0, 0, w, h, null);
                g.dispose();
                out = half;
            }
            BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = result.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(out, 0, 0, width, height, null);
            g.dispose();
            return result;
        } catch (IOException e) {
            System.err.println("Phone Mod could not read a photo: " + e.getMessage());
            return null;
        }
    }

    private static Identifier textureOf(BufferedImage picture) {
        int w = picture.getWidth();
        int h = picture.getHeight();
        NativeImage image = new NativeImage(w, h, false);
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) image.setPixel(x, y, 0xFF000000 | picture.getRGB(x, y));
        }
        Identifier id = Identifier.fromNamespaceAndPath("dragonphone", "photo/" + UUID.randomUUID().toString().substring(0, 8));
        // smooth sampling, so a big photo shown small is blended instead of jagged
        DynamicTexture texture = new DynamicTexture(id::toString, image) {
            {
                this.sampler = com.mojang.blaze3d.systems.RenderSystem.getSamplerCache()
                        .getClampToEdge(com.mojang.blaze3d.textures.FilterMode.LINEAR);
            }
        };
        Minecraft.getInstance().getTextureManager().register(id, texture);
        return id;
    }

    /** One picture of a friend's camera during a video call. */
    static Identifier frame(byte[] jpeg) {
        return texture(jpeg);
    }

    /** Reads a camera picture from a call (no game calls, so it can run away from the game). */
    static BufferedImage decodeFrame(byte[] jpeg) {
        if (jpeg.length > 30000) return null;
        try {
            BufferedImage picture = ImageIO.read(new ByteArrayInputStream(jpeg));
            if (picture == null || picture.getWidth() > 320 || picture.getHeight() > 320) return null;
            return picture;
        } catch (IOException e) {
            return null;
        }
    }

    static Identifier frameFrom(BufferedImage picture) {
        return textureOf(picture);
    }

    static Identifier localCopy(byte[] jpeg) {
        return texture(jpeg);
    }

    /** Biggest photo we send as one packet, in text characters (the packet allows 32767). */
    private static final int ONE_PACKET = 30000;

    /** Sharper photo for servers that have this mod: one packet, no chat pieces. */
    private static byte[] sharp(File file) {
        try {
            BufferedImage full = ImageIO.read(file);
            if (full == null) return null;
            for (float[] choice : new float[][]{{256, 144, .8f}, {256, 144, .65f}, {224, 126, .6f}, {192, 108, .5f}, {160, 90, .4f}}) {
                byte[] bytes = jpeg(scaledFrom(full, (int) choice[0], (int) choice[1]), choice[2]);
                if (bytes != null && bytes.length * 4 / 3 + 4 <= ONE_PACKET) return bytes;
            }
        } catch (IOException e) {
            System.err.println("Phone Mod could not read a photo: " + e.getMessage());
        }
        return null;
    }

    /** A bigger copy of a photo for Blockgram, which can hold more than a chat message. */
    public static byte[] feedPhoto(File file) {
        try {
            BufferedImage full = ImageIO.read(file);
            if (full == null) return null;
            BufferedImage small = scaledFrom(full, 320, 180);
            for (float quality : new float[]{.75f, .6f, .45f, .3f}) {
                byte[] bytes = jpeg(small, quality);
                if (bytes != null && bytes.length < 150_000) return bytes;
            }
        } catch (IOException e) {
            System.err.println("Phone Mod could not read a photo: " + e.getMessage());
        }
        return null;
    }

    private static BufferedImage scaledFrom(BufferedImage full, int width, int height) {
        BufferedImage out = full;
        int w = full.getWidth();
        int h = full.getHeight();
        while (w / 2 >= width && h / 2 >= height) {
            w /= 2;
            h /= 2;
            BufferedImage half = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = half.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(out, 0, 0, w, h, null);
            g.dispose();
            out = half;
        }
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = result.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(out, 0, 0, width, height, null);
        g.dispose();
        return result;
    }

    static byte[] jpeg(BufferedImage image, float quality) throws IOException {
        var writer = ImageIO.getImageWritersByFormatName("jpg").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(quality);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(out);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    /** A photo that arrived in one packet from a friend. */
    public static void whole(String from, String data) {
        try {
            Identifier picture = texture(Base64.getDecoder().decode(data));
            if (picture == null) return;
            PhoneClient.chat(from).add(new PhoneClient.Message(false, "Photo", picture));
            PhoneClient.UNREAD.merge(from, 1, Integer::sum);
            PhoneClient.popup("New photo from " + from);
        } catch (IllegalArgumentException e) {
            System.err.println("Phone Mod got a broken photo: " + e.getMessage());
        }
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
        if (net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(Net.ToServer.TYPE)) {
            byte[] sharp = sharp(file);
            if (sharp != null) {
                ClientPhotoSend.go(to, sharp);
                return;
            }
        }
        byte[] jpeg = shrink(file);
        if (jpeg == null) {
            PhoneClient.popup("Could not read that photo");
            return;
        }
        String data = pack(jpeg);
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
            Identifier picture = texture(unpack(String.join("", pieces)));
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
            for (int[] choice : new int[][]{{160, 90, 6}, {160, 90, 4}, {128, 72, 5}, {128, 72, 3}, {96, 54, 4}, {64, 36, 3}}) {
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
                if (bytes.size() * 8 / BITS + 2 <= PIECE * MAX_PIECES) return bytes.toByteArray();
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
                if (!reader.getFormatName().equalsIgnoreCase("jpeg") || reader.getWidth(0) > 320 || reader.getHeight(0) > 180) {
                    return null;
                }
                picture = reader.read(0);
            } finally {
                reader.dispose();
            }
            return textureOf(picture);
        } catch (IOException e) {
            System.err.println("Phone Mod could not open a photo: " + e.getMessage());
            return null;
        }
    }
}
