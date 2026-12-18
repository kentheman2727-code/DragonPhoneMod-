package dev.dragonphone;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Blockgram for servers that do not have this mod. Posts go through ntfy.sh, a free public message
 * service: everyone who plays on the same server address reads and writes the same hidden topic.
 * Pictures there are deleted by ntfy.sh after about three hours.
 */
final class Relay {
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static final String HOST = "https://ntfy.sh/";
    private static long lastPost;
    static long lastPoll;

    record Message(String id, long time, String title, String message, List<String> tags, String url) {
    }

    private Relay() {
    }

    /** The shared topic for the server you are on, or null if you are not on a server. */
    static String topic() {
        ServerData server = Minecraft.getInstance().getCurrentServer();
        if (server == null || server.ip == null || server.ip.isBlank()) return null;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(("blockgram|" + server.ip.strip().toLowerCase(java.util.Locale.ROOT)).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) hex.append(String.format("%02x", b));
            return "dragonphone-" + hex.substring(0, 32);
        } catch (NoSuchAlgorithmException e) {
            return null;
        }
    }

    static boolean usable() {
        return topic() != null;
    }

    private static String plain(String text, int max) {
        StringBuilder out = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (c >= ' ' && c < 127) out.append(c);
        }
        String clean = out.toString().strip();
        return clean.length() > max ? clean.substring(0, max) : clean;
    }

    /** Asks for everything posted in the last few hours. */
    static void poll() {
        String topic = topic();
        if (topic == null) return;
        lastPoll = System.currentTimeMillis();
        HttpRequest request = HttpRequest.newBuilder(URI.create(HOST + topic + "/json?poll=1&since=3h"))
                .timeout(Duration.ofSeconds(15)).header("User-Agent", "DragonPhoneMod").GET().build();
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenAccept(response -> {
            List<Message> messages = new ArrayList<>();
            for (String line : response.body().split("\n")) {
                try {
                    JsonObject json = JsonParser.parseString(line).getAsJsonObject();
                    if (!"message".equals(string(json, "event"))) continue;
                    List<String> tags = new ArrayList<>();
                    if (json.has("tags") && json.get("tags").isJsonArray()) {
                        JsonArray array = json.getAsJsonArray("tags");
                        for (JsonElement tag : array) tags.add(tag.getAsString());
                    }
                    String url = null;
                    if (json.has("attachment") && json.get("attachment").isJsonObject()) {
                        url = string(json.getAsJsonObject("attachment"), "url");
                    }
                    messages.add(new Message(string(json, "id"), json.get("time").getAsLong() * 1000,
                            string(json, "title"), string(json, "message"), tags, url));
                } catch (RuntimeException ignored) {
                    // a line that is not a message is skipped
                }
            }
            Minecraft.getInstance().execute(() -> Social.relayItems(messages));
        }).exceptionally(error -> {
            System.err.println("Blockgram could not reach the relay: " + error.getMessage());
            return null;
        });
    }

    private static String string(JsonObject json, String key) {
        return json.has(key) && !json.get(key).isJsonNull() ? json.get(key).getAsString() : "";
    }

    /** Downloads a post's picture or clip. Only the relay's own address is allowed. */
    static void download(String url, java.util.function.Consumer<byte[]> done) {
        if (!url.startsWith(HOST)) {
            done.accept(null);
            return;
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20))
                .header("User-Agent", "DragonPhoneMod").GET().build();
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray()).thenAccept(response -> {
            byte[] body = response.statusCode() == 200 && response.body().length <= 240_000 ? response.body() : null;
            Minecraft.getInstance().execute(() -> done.accept(body));
        }).exceptionally(error -> {
            Minecraft.getInstance().execute(() -> done.accept(null));
            return null;
        });
    }

    private static void send(HttpRequest.Builder builder, byte[] body, String title, String message, String tag, String file) {
        String topic = topic();
        if (topic == null) return;
        HttpRequest.Builder request = builder.uri(URI.create(HOST + topic)).timeout(Duration.ofSeconds(30))
                .header("User-Agent", "DragonPhoneMod").header("Title", plain(title, 30))
                .header("Message", message.isEmpty() ? "-" : message).header("Tags", tag);
        if (file != null) request.header("Filename", file);
        HTTP.sendAsync(request.PUT(HttpRequest.BodyPublishers.ofByteArray(body)).build(), HttpResponse.BodyHandlers.discarding())
                .thenAccept(response -> Minecraft.getInstance().execute(() -> {
                    if (response.statusCode() / 100 != 2) PhoneClient.popup("The post did not go through");
                    else Social.refresh();
                }))
                .exceptionally(error -> {
                    Minecraft.getInstance().execute(() -> PhoneClient.popup("Could not reach the relay"));
                    return null;
                });
    }

    static void publish(byte[] bytes, boolean clip, String caption) {
        long now = System.currentTimeMillis();
        if (now - lastPost < 30_000) {
            PhoneClient.popup("Wait a bit before posting again");
            return;
        }
        lastPost = now;
        send(HttpRequest.newBuilder(), bytes, Minecraft.getInstance().player.getScoreboardName(),
                plain(caption, 80), clip ? "clip" : "photo", clip ? "clip.dcl" : "photo.jpg");
    }

    /** A like, an unlike or a delete is a small message about another message. */
    static void note(String kind, String target) {
        send(HttpRequest.newBuilder(), new byte[0], Minecraft.getInstance().player.getScoreboardName(), target, kind, null);
    }
}
