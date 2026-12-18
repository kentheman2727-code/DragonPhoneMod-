package dev.dragonphone;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Blockgram on the server: the pictures and clips everyone with the phone can see. Posts are kept
 * in the server's config folder (dragonphone_feed), so an admin can remove one by deleting its file.
 */
public final class Feed {
    private static final Path DIR = FabricLoader.getInstance().getConfigDir().resolve("dragonphone_feed");
    private static final Path INDEX = DIR.resolve("index.txt");
    private static final int KEEP = 1000;
    private static final int MAX_BYTES = 240_000;
    private static final int MAX_PARTS = 12;
    private static final long COOLDOWN = 30_000;

    private record Post(long id, UUID author, String name, long time, String type, String caption, Set<UUID> likes) {
    }

    private static final class Upload {
        String type;
        String caption;
        String[] parts;
        int got;
    }

    /** Oldest first. */
    private static final List<Post> POSTS = new ArrayList<>();
    private static final Map<UUID, Upload> UPLOADS = new HashMap<>();
    private static final Map<UUID, Long> LAST_POST = new HashMap<>();
    private static boolean loaded;

    private Feed() {
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        try {
            Files.createDirectories(DIR);
            if (!Files.exists(INDEX)) return;
            for (String line : Files.readAllLines(INDEX)) {
                String[] p = line.split("\t", 7);
                if (p.length < 7) continue;
                Set<UUID> likes = new LinkedHashSet<>();
                for (String like : p[5].split(",")) {
                    if (!like.isBlank()) likes.add(UUID.fromString(like));
                }
                POSTS.add(new Post(Long.parseLong(p[0]), UUID.fromString(p[1]), p[2], Long.parseLong(p[3]), p[4], p[6], likes));
            }
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Dragon Phone could not read the feed: " + e.getMessage());
        }
    }

    private static void save() {
        List<String> lines = new ArrayList<>();
        for (Post post : POSTS) {
            StringBuilder likes = new StringBuilder();
            for (UUID like : post.likes) likes.append(likes.length() == 0 ? "" : ",").append(like);
            lines.add(post.id + "\t" + post.author + "\t" + post.name + "\t" + post.time + "\t" + post.type + "\t" + likes + "\t" + post.caption);
        }
        try {
            Files.createDirectories(DIR);
            Files.write(INDEX, lines);
        } catch (IOException e) {
            System.err.println("Dragon Phone could not save the feed: " + e.getMessage());
        }
    }

    private static Path file(long id) {
        return DIR.resolve(id + ".bin");
    }

    private static String clean(String caption) {
        StringBuilder out = new StringBuilder();
        for (char c : caption.toCharArray()) {
            if (c >= ' ' && c != 127 && c != '|' && c != '\u00a7') out.append(c);
        }
        String text = out.toString().strip();
        return text.length() > 80 ? text.substring(0, 80) : text;
    }

    private static String meta(Post post, UUID viewer) {
        return post.id + "|" + post.time + "|" + post.type + "|" + post.likes.size() + "|"
                + (post.likes.contains(viewer) ? 1 : 0) + "|" + post.caption;
    }

    private static Post find(long id) {
        for (Post post : POSTS) {
            if (post.id == id) return post;
        }
        return null;
    }

    public static void handle(ServerPlayer player, Net.ToServer packet) {
        load();
        MinecraftServer server = player.level().getServer();
        try {
            switch (packet.action()) {
                case "feed_list" -> {
                    int from = Math.max(0, POSTS.size() - 60);
                    for (int i = from; i < POSTS.size(); i++) {
                        Post post = POSTS.get(i);
                        Calls.send(player, "feed_item", post.name, meta(post, player.getUUID()));
                    }
                }
                case "feed_get" -> sendPart(player, Long.parseLong(packet.target()), Integer.parseInt(packet.text()));
                case "feed_post" -> receivePart(server, player, packet.text());
                case "feed_like" -> like(server, player, Long.parseLong(packet.target()));
                case "feed_del" -> delete(server, player, Long.parseLong(packet.target()));
                default -> {
                }
            }
        } catch (NumberFormatException e) {
            // a broken request is ignored
        }
    }

    private static void sendPart(ServerPlayer player, long id, int part) {
        if (find(id) == null || part < 0) return;
        try {
            String data = Base64.getEncoder().encodeToString(Files.readAllBytes(file(id)));
            int size = 24000;
            int total = Math.max(1, (data.length() + size - 1) / size);
            if (part >= total) return;
            String chunk = data.substring(part * size, Math.min(data.length(), (part + 1) * size));
            Calls.send(player, "feed_media", "", id + "|" + part + "|" + total + "|" + chunk);
        } catch (IOException e) {
            System.err.println("Dragon Phone could not read a post: " + e.getMessage());
        }
    }

    private static void receivePart(MinecraftServer server, ServerPlayer player, String text) {
        // total|part|type|caption|data
        String[] p = text.split("\\|", 5);
        if (p.length < 5) return;
        int total = Integer.parseInt(p[0]);
        int part = Integer.parseInt(p[1]);
        if (total < 1 || total > MAX_PARTS || part < 0 || part >= total) return;
        if (!p[2].equals("photo") && !p[2].equals("clip")) return;
        UUID id = player.getUUID();
        Upload upload = UPLOADS.get(id);
        if (part == 0) {
            long now = System.currentTimeMillis();
            Long last = LAST_POST.get(id);
            if (last != null && now - last < COOLDOWN) {
                Calls.send(player, "error", "", "Wait a bit before posting again");
                return;
            }
            upload = new Upload();
            upload.type = p[2];
            upload.caption = clean(p[3]);
            upload.parts = new String[total];
            UPLOADS.put(id, upload);
        }
        if (upload == null || upload.parts.length != total || !upload.type.equals(p[2]) || upload.parts[part] != null) return;
        upload.parts[part] = p[4];
        if (++upload.got < total) return;
        UPLOADS.remove(id);
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(String.join("", upload.parts));
        } catch (IllegalArgumentException e) {
            return;
        }
        boolean photo = upload.type.equals("photo");
        boolean looksRight = photo
                ? bytes.length > 4 && (bytes[0] & 255) == 0xFF && (bytes[1] & 255) == 0xD8
                : bytes.length > 4 && bytes[0] == 'D' && bytes[1] == 'C' && bytes[2] == 'L' && bytes[3] == '1';
        if (bytes.length > MAX_BYTES || !looksRight) return;
        long postId = System.currentTimeMillis();
        while (find(postId) != null) postId++;
        try {
            Files.createDirectories(DIR);
            Files.write(file(postId), bytes);
        } catch (IOException e) {
            System.err.println("Dragon Phone could not store a post: " + e.getMessage());
            return;
        }
        LAST_POST.put(id, System.currentTimeMillis());
        Post post = new Post(postId, id, player.getScoreboardName(), postId, upload.type, upload.caption, new LinkedHashSet<>());
        POSTS.add(post);
        while (POSTS.size() > KEEP) {
            try {
                Files.deleteIfExists(file(POSTS.remove(0).id));
            } catch (IOException ignored) {
            }
        }
        save();
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (Calls.hasPhone(other)) Calls.send(other, "feed_item", post.name, meta(post, other.getUUID()));
        }
    }

    private static void like(MinecraftServer server, ServerPlayer player, long id) {
        Post post = find(id);
        if (post == null) return;
        if (!post.likes.remove(player.getUUID())) post.likes.add(player.getUUID());
        save();
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (Calls.hasPhone(other)) Calls.send(other, "feed_item", post.name, meta(post, other.getUUID()));
        }
    }

    private static void delete(MinecraftServer server, ServerPlayer player, long id) {
        Post post = find(id);
        if (post == null || !post.author.equals(player.getUUID())) return;
        POSTS.remove(post);
        try {
            Files.deleteIfExists(file(id));
        } catch (IOException ignored) {
        }
        save();
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (Calls.hasPhone(other)) Calls.send(other, "feed_gone", "", Long.toString(id));
        }
    }
}
