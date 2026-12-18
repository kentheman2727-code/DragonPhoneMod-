package dev.dragonphone;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** Blockgram on your phone: the list of posts, their pictures, and sending your own. */
public final class Social {
    public static final class Post {
        public long id;
        public String author = "";
        public long time;
        public boolean clip;
        public int likes;
        public boolean liked;
        public String caption = "";
        public Identifier picture;
        public byte[] media;
        public List<Identifier> frames;
        public long playStart;
        boolean asked;
        String[] parts;
        /** Only for the relay: the message this post came from, and where its picture is. */
        String key;
        String url;
    }

    private static long lastFeedDraw;

    /** Whether Blockgram can work here: the server has the mod, or you are on a server the relay can use. */
    public static boolean available() {
        return PhoneClient.videoPossible() || Relay.usable();
    }

    public static boolean relay() {
        return !PhoneClient.videoPossible() && Relay.usable();
    }

    /** Called while the feed is showing, so the relay keeps itself up to date. */
    public static void showing() {
        lastFeedDraw = System.currentTimeMillis();
    }

    /** Newest first. */
    public static final List<Post> POSTS = new ArrayList<>();
    private static final ArrayDeque<Post> QUEUE = new ArrayDeque<>();
    private static Post current;
    private static long askedAt;

    private Social() {
    }

    public static void refresh() {
        if (relay()) {
            Relay.poll();
            return;
        }
        POSTS.clear();
        QUEUE.clear();
        current = null;
        PhoneClient.send("feed_list", "", "");
    }

    /** What the relay holds, oldest first: posts, and the likes and deletes about them. */
    static void relayItems(List<Relay.Message> messages) {
        messages.sort((a, b) -> Long.compare(a.time(), b.time()));
        java.util.Map<String, Post> posts = new java.util.LinkedHashMap<>();
        java.util.Map<String, java.util.Set<String>> likes = new java.util.HashMap<>();
        java.util.Set<String> deleted = new java.util.HashSet<>();
        for (Relay.Message message : messages) {
            if (message.tags().contains("photo") || message.tags().contains("clip")) {
                if (message.url() == null) continue;
                Post post = null;
                for (Post known : POSTS) {
                    if (message.id().equals(known.key)) post = known;
                }
                if (post == null) {
                    post = new Post();
                    post.key = message.id();
                    post.url = message.url();
                }
                post.id = message.time();
                post.time = message.time();
                post.author = message.title().isEmpty() ? "someone" : message.title();
                post.clip = message.tags().contains("clip");
                post.caption = message.message().equals("-") ? "" : message.message();
                posts.put(post.key, post);
            } else if (message.tags().contains("like")) {
                likes.computeIfAbsent(message.message(), k -> new java.util.HashSet<>()).add(message.title());
            } else if (message.tags().contains("unlike")) {
                likes.computeIfAbsent(message.message(), k -> new java.util.HashSet<>()).remove(message.title());
            } else if (message.tags().contains("del")) {
                Post target = posts.get(message.message());
                if (target != null && target.author.equals(message.title())) deleted.add(target.key);
            }
        }
        String me = Minecraft.getInstance().player == null ? "" : Minecraft.getInstance().player.getScoreboardName();
        List<Post> fresh = new ArrayList<>();
        for (Post post : posts.values()) {
            if (deleted.contains(post.key)) continue;
            java.util.Set<String> who = likes.getOrDefault(post.key, java.util.Set.of());
            post.likes = who.size();
            post.liked = who.contains(me);
            fresh.add(post);
        }
        fresh.sort((a, b) -> Long.compare(b.time, a.time));
        if (fresh.size() > 40) fresh = new ArrayList<>(fresh.subList(0, 40));
        POSTS.clear();
        POSTS.addAll(fresh);
    }

    /** A post, new or changed, arrived from the server. */
    public static void item(String author, String text) {
        String[] p = text.split("\\|", 6);
        if (p.length < 6) return;
        try {
            long id = Long.parseLong(p[0]);
            Post post = null;
            for (Post known : POSTS) {
                if (known.id == id) post = known;
            }
            boolean fresh = post == null;
            if (fresh) {
                post = new Post();
                post.id = id;
                POSTS.add(post);
                POSTS.sort((a, b) -> Long.compare(b.id, a.id));
            }
            post.author = author;
            post.time = Long.parseLong(p[1]);
            post.clip = p[2].equals("clip");
            post.likes = Integer.parseInt(p[3]);
            post.liked = p[4].equals("1");
            post.caption = p[5];
        } catch (NumberFormatException ignored) {
        }
    }

    public static void gone(String text) {
        try {
            long id = Long.parseLong(text);
            POSTS.removeIf(post -> post.id == id);
        } catch (NumberFormatException ignored) {
        }
    }

    /** Asks for a post's picture the first time it is wanted. */
    public static void want(Post post) {
        if (post.asked) return;
        post.asked = true;
        QUEUE.add(post);
        pump();
    }

    private static void pump() {
        if (current != null) return;
        current = QUEUE.poll();
        if (current == null) return;
        current.parts = null;
        askedAt = System.currentTimeMillis();
        if (current.url != null) {
            Post post = current;
            Relay.download(post.url, bytes -> {
                if (bytes == null) {
                    post.asked = false;
                } else {
                    finish(post, bytes);
                }
                if (current == post) current = null;
                pump();
            });
            return;
        }
        PhoneClient.send("feed_get", Long.toString(current.id), "0");
    }

    /** A post's picture or clip is complete: make something the phone can draw. */
    private static void finish(Post post, byte[] bytes) {
        post.media = bytes;
        if (post.clip) {
            List<byte[]> frames = Clips.unpack(bytes);
            if (!frames.isEmpty()) post.picture = Pictures.frame(frames.get(0));
        } else {
            post.picture = Pictures.frame(bytes);
        }
    }

    public static void tick() {
        if (relay() && System.currentTimeMillis() - lastFeedDraw < 1500 && System.currentTimeMillis() - Relay.lastPoll > 30000) {
            Relay.poll();
        }
        if (current != null && System.currentTimeMillis() - askedAt > 12000) {
            current.asked = false;
            current = null;
            pump();
        }
    }

    /** One part of a post's picture or clip arrived. */
    public static void media(String text) {
        String[] p = text.split("\\|", 4);
        if (p.length < 4 || current == null) return;
        try {
            long id = Long.parseLong(p[0]);
            int part = Integer.parseInt(p[1]);
            int total = Integer.parseInt(p[2]);
            Post post = current;
            if (post.id != id || total < 1 || total > 30 || part < 0 || part >= total) return;
            if (post.parts == null) post.parts = new String[total];
            if (post.parts.length != total) return;
            post.parts[part] = p[3];
            askedAt = System.currentTimeMillis();
            for (int i = 0; i < total; i++) {
                if (post.parts[i] == null) {
                    PhoneClient.send("feed_get", Long.toString(id), Integer.toString(i));
                    return;
                }
            }
            byte[] bytes = Base64.getDecoder().decode(String.join("", post.parts));
            post.parts = null;
            finish(post, bytes);
            current = null;
            pump();
        } catch (IllegalArgumentException ignored) {
            current = null;
            pump();
        }
    }

    /** The picture to show for a post right now: a clip plays, a photo stays. */
    public static Identifier shown(Post post) {
        if (post.clip && post.media != null) {
            if (post.frames == null) {
                post.frames = new ArrayList<>();
                for (byte[] jpeg : Clips.unpack(post.media)) {
                    Identifier frame = Pictures.frame(jpeg);
                    if (frame != null) post.frames.add(frame);
                }
                post.playStart = System.currentTimeMillis();
            }
            if (!post.frames.isEmpty()) {
                long step = (System.currentTimeMillis() - post.playStart) * Clips.fps(post.media) / 1000;
                return post.frames.get((int) (step % post.frames.size()));
            }
        }
        return post.picture;
    }

    /** Frees the playing pictures of a clip when you scroll away from it. */
    public static void stop(Post post) {
        if (post.frames == null) return;
        for (Identifier frame : post.frames) Minecraft.getInstance().getTextureManager().release(frame);
        post.frames = null;
    }

    public static void like(Post post) {
        if (relay()) {
            post.liked = !post.liked;
            post.likes = Math.max(0, post.likes + (post.liked ? 1 : -1));
            Relay.note(post.liked ? "like" : "unlike", post.key);
            return;
        }
        PhoneClient.send("feed_like", Long.toString(post.id), "");
    }

    public static void delete(Post post) {
        if (relay()) {
            POSTS.remove(post);
            Relay.note("del", post.key);
            return;
        }
        PhoneClient.send("feed_del", Long.toString(post.id), "");
    }

    /** Sends a picture or clip to the server in pieces small enough for one packet each. */
    public static void upload(byte[] bytes, boolean clip, String caption) {
        if (relay()) {
            Relay.publish(bytes, clip, caption);
            return;
        }
        String data = Base64.getEncoder().encodeToString(bytes);
        int size = 24000;
        int total = Math.max(1, (data.length() + size - 1) / size);
        String text = caption.replace('|', '/');
        for (int i = 0; i < total; i++) {
            PhoneClient.send("feed_post", "", total + "|" + i + "|" + (clip ? "clip" : "photo") + "|" + text + "|"
                    + data.substring(i * size, Math.min(data.length(), (i + 1) * size)));
        }
    }

    public static String ago(long time) {
        long seconds = Math.max(0, (System.currentTimeMillis() - time) / 1000);
        if (seconds < 60) return "now";
        if (seconds < 3600) return seconds / 60 + "m ago";
        if (seconds < 86400) return seconds / 3600 + "h ago";
        return seconds / 86400 + "d ago";
    }
}
