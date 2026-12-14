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
        CALLS.clear();
    }

    private static VoicechatConnection voice(UUID id) {
        if (VoicePlugin.api == null) return null;
        VoicechatConnection connection = VoicePlugin.api.getConnectionOf(id);
        return connection != null && connection.isInstalled() ? connection : null;
    }

    private static boolean hasPhone(ServerPlayer player) {
        return player != null && ServerPlayNetworking.canSend(player, Net.ToClient.TYPE);
    }

    private static void send(ServerPlayer player, String event, String other, String text) {
        ServerPlayNetworking.send(player, new Net.ToClient(event, other, text));
    }
}
