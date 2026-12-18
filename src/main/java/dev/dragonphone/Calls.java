package dev.dragonphone;

import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Server side: passes texts along and runs phone calls. */
public final class Calls {
    private static final int RING_TICKS = 20 * 30;

    private static final class Call {
        final UUID caller;
        final UUID callee;
        boolean active;
        int ringing;
        Group group;
        Group callerOld;
        Group calleeOld;

        Call(UUID caller, UUID callee) {
            this.caller = caller;
            this.callee = callee;
        }
    }

    private static final Map<UUID, Call> CALLS = new HashMap<>();
    /** Players who currently have their phone out, so everyone nearby can see it in their hand. */
    private static final java.util.Set<UUID> OUT = new java.util.HashSet<>();

    /** Who is sharing their live location with whom, and until when. */
    private record Share(UUID with, long until) {
    }

    private static final Map<UUID, Share> SHARES = new HashMap<>();
    private static int liveTimer;

    private static String dimensionOf(ServerPlayer player) {
        String full = player.level().dimension().toString();
        int colon = full.lastIndexOf(':');
        return (colon >= 0 ? full.substring(colon + 1) : full).replace("]", "").replace('_', ' ');
    }

    private static final Map<UUID, Long> LAST_FRAME = new HashMap<>();

    /** Passes camera on/off and camera pictures to the other person in the call. */
    private static void toPartner(MinecraftServer server, UUID id, Call call, String event, String text) {
        if (call == null || !call.active || text.length() > 20000) return;
        if (event.equals("frame")) {
            long now = System.currentTimeMillis();
            Long last = LAST_FRAME.get(id);
            if (last != null && now - last < 150) return;
            LAST_FRAME.put(id, now);
        }
        UUID other = call.caller.equals(id) ? call.callee : call.caller;
        ServerPlayer from = server.getPlayerList().getPlayer(id);
        ServerPlayer to = server.getPlayerList().getPlayer(other);
        if (from != null && to != null) send(to, event, from.getScoreboardName(), text);
    }

    private static final Map<UUID, Long> LAST_PHOTO = new HashMap<>();

    /** Passes a photo on to a friend. Photos are limited in size and in how often they can be sent. */
    private static void photo(ServerPlayer player, String friend, String data) {
        if (data.length() > 30000) return;
        long now = System.currentTimeMillis();
        Long last = LAST_PHOTO.get(player.getUUID());
        if (last != null && now - last < 3000) {
            send(player, "error", friend, "Slow down, wait a few seconds between photos");
            return;
        }
        ServerPlayer to = player.level().getServer().getPlayerList().getPlayerByName(friend);
        if (!hasPhone(to) || to == player) {
            send(player, "error", friend, "Not reachable");
            return;
        }
        LAST_PHOTO.put(player.getUUID(), now);
        send(to, "photo", player.getScoreboardName(), data);
    }

    private static void live(ServerPlayer player, String friend, String minutes) {
        MinecraftServer server = player.level().getServer();
        UUID id = player.getUUID();
        Share old = SHARES.remove(id);
        if (old != null) {
            ServerPlayer before = server.getPlayerList().getPlayer(old.with());
            if (before != null) send(before, "livestop", player.getGameProfile().name(), "");
        }
        if (minutes.equals("stop")) return;
        ServerPlayer to = server.getPlayerList().getPlayerByName(friend);
        if (!hasPhone(to) || to == player) {
            send(player, "error", friend, "Not reachable");
            return;
        }
        int length;
        try {
            length = Math.max(1, Math.min(480, Integer.parseInt(minutes)));
        } catch (NumberFormatException e) {
            return;
        }
        SHARES.put(id, new Share(to.getUUID(), System.currentTimeMillis() + length * 60_000L));
        shareNow(player, to);
    }

    private static void shareNow(ServerPlayer from, ServerPlayer to) {
        send(to, "live", from.getGameProfile().name(), dimensionOf(from) + "|" + from.getBlockX() + "|" + from.getBlockY() + "|" + from.getBlockZ());
    }

    private static void liveTick(MinecraftServer server) {
        if (++liveTimer < 100) return;
        liveTimer = 0;
        long now = System.currentTimeMillis();
        for (var entry : new ArrayList<>(SHARES.entrySet())) {
            ServerPlayer from = server.getPlayerList().getPlayer(entry.getKey());
            ServerPlayer to = server.getPlayerList().getPlayer(entry.getValue().with());
            if (from == null || to == null || now > entry.getValue().until()) {
                SHARES.remove(entry.getKey());
                if (to != null && from != null) send(to, "livestop", from.getGameProfile().name(), "");
                continue;
            }
            shareNow(from, to);
        }
    }

    private static void pose(MinecraftServer server, UUID who, boolean out) {
        if (out ? !OUT.add(who) : !OUT.remove(who)) return;
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            send(other, "pose", who.toString(), out ? "out" : "away");
        }
    }

    /** A player who just joined learns who already has a phone out. */
    public static void join(ServerPlayer player) {
        for (UUID who : OUT) send(player, "pose", who.toString(), "out");
    }

    public static void left(MinecraftServer server, UUID who) {
        SHARES.remove(who);
        pose(server, who, false);
    }

    public static void handle(ServerPlayer player, Net.ToServer packet) {
        MinecraftServer server = player.level().getServer();
        UUID id = player.getUUID();
        Call call = CALLS.get(id);

        switch (packet.action()) {
            case "msg" -> {
                String text = packet.text().strip();
                if (text.isEmpty()) return;
                if (text.length() > 200) text = text.substring(0, 200);
                ServerPlayer to = server.getPlayerList().getPlayerByName(packet.target());
                if (!hasPhone(to)) {
                    send(player, "error", packet.target(), "Not reachable");
                    return;
                }
                send(to, "msg", player.getScoreboardName(), text);
                send(player, "sent", to.getScoreboardName(), text);
            }
            case "call" -> {
                ServerPlayer to = server.getPlayerList().getPlayerByName(packet.target());
                if (to == player) return;
                if (!hasPhone(to)) {
                    send(player, "error", packet.target(), "Not reachable");
                } else if (call != null || CALLS.containsKey(to.getUUID())) {
                    send(player, "error", packet.target(), "Line busy");
                } else if (voice(id) == null || voice(to.getUUID()) == null) {
                    send(player, "error", packet.target(), "Voice chat not connected");
                } else {
                    Call fresh = new Call(id, to.getUUID());
                    CALLS.put(fresh.caller, fresh);
                    CALLS.put(fresh.callee, fresh);
                    send(player, "dialing", to.getScoreboardName(), "");
                    send(to, "ring", player.getScoreboardName(), packet.text().equals("video") ? "video" : "");
                }
            }
            case "answer" -> {
                if (call != null && !call.active && call.callee.equals(id)) connect(server, call);
            }
            case "hangup" -> end(server, id);
            case "live" -> live(player, packet.target(), packet.text());
            case "photo" -> photo(player, packet.target(), packet.text());
            case "feed_list", "feed_get", "feed_post", "feed_like", "feed_del" -> {
                if (hasPhone(player)) Feed.handle(player, packet);
            }
            case "cam", "frame" -> toPartner(server, id, call, packet.action(), packet.text());
            case "pose" -> pose(server, id, packet.text().equals("out"));
            default -> {
            }
        }
    }

    private static void connect(MinecraftServer server, Call call) {
        VoicechatConnection a = voice(call.caller);
        VoicechatConnection b = voice(call.callee);
        ServerPlayer caller = server.getPlayerList().getPlayer(call.caller);
        ServerPlayer callee = server.getPlayerList().getPlayer(call.callee);
        if (a == null || b == null || caller == null || callee == null) {
            end(server, call.caller);
            return;
        }
        call.group = VoicePlugin.api.groupBuilder()
                .setName("Phone call")
                .setPassword(UUID.randomUUID().toString())
                .setHidden(true)
                .setPersistent(false)
                .setType(Group.Type.NORMAL)
                .build();
        call.callerOld = a.getGroup();
        call.calleeOld = b.getGroup();
        a.setGroup(call.group);
        b.setGroup(call.group);
        call.active = true;
        send(caller, "connected", callee.getScoreboardName(), "");
        send(callee, "connected", caller.getScoreboardName(), "");
    }

    public static void end(MinecraftServer server, UUID who) {
        Call call = CALLS.get(who);
        if (call == null) return;
        CALLS.remove(call.caller);
        CALLS.remove(call.callee);
        if (call.active) {
            VoicechatConnection a = voice(call.caller);
            VoicechatConnection b = voice(call.callee);
            if (a != null) a.setGroup(call.callerOld);
            if (b != null) b.setGroup(call.calleeOld);
        }
        for (UUID id : new UUID[]{call.caller, call.callee}) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) send(player, "ended", "", "");
        }
    }

    public static void tick(MinecraftServer server) {
        liveTick(server);
        List<UUID> missed = new ArrayList<>();
        for (Map.Entry<UUID, Call> entry : CALLS.entrySet()) {
            Call call = entry.getValue();
            if (!call.active && entry.getKey().equals(call.caller) && ++call.ringing > RING_TICKS) {
                missed.add(call.caller);
            }
        }
        missed.forEach(id -> end(server, id));
    }

    public static void clear() {
        OUT.clear();
        SHARES.clear();
        CALLS.clear();
    }

    private static VoicechatConnection voice(UUID id) {
        if (VoicePlugin.api == null) return null;
        VoicechatConnection connection = VoicePlugin.api.getConnectionOf(id);
        return connection != null && connection.isInstalled() ? connection : null;
    }

    static boolean hasPhone(ServerPlayer player) {
        return player != null && ServerPlayNetworking.canSend(player, Net.ToClient.TYPE);
    }

    static void send(ServerPlayer player, String event, String other, String text) {
        ServerPlayNetworking.send(player, new Net.ToClient(event, other, text));
    }
}
