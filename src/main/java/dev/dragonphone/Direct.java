package dev.dragonphone;

import dev.dragonphone.PhoneClient.CallState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Texts and calls on servers without the phone mod. Everything travels as /msg whispers with a
 * hidden tag, and calls use a password protected Simple Voice Chat group.
 */
public final class Direct {
    private static final String TEXT = "[phone] ";
    private static final String CALL = "[phone-call] ";
    private static final Pattern PRIVATE = Pattern.compile("(?i)(->|→|whisper|\\bfrom\\b|\\bto\\b|\\bme\\b|\\byou\\b)");
    private static final List<String> SENT = new ArrayList<>();
    private static boolean caller;
    private static boolean inGroup;
    private static long ringStart;

    public static void send(String action, String target, String text) {
        switch (action) {
            case "msg" -> {
                String line = text.strip();
                if (line.isEmpty()) return;
                if (online(target) == null) {
                    PhoneClient.popup(target + " is offline");
                    return;
                }
                whisper(target, TEXT + line);
                PhoneClient.receive(new Net.ToClient("sent", target, line));
            }
            case "call" -> {
                if (!VoicePlugin.connected) {
                    PhoneClient.popup("No voice chat on this server");
                } else if (online(target) == null) {
                    PhoneClient.popup(target + " is offline");
                } else if (PhoneClient.callState == CallState.NONE) {
                    caller = true;
                    ringStart = System.currentTimeMillis();
                    whisper(target, CALL + (text.equals("video") ? "ring video" : "ring"));
                    PhoneClient.receive(new Net.ToClient("dialing", target, ""));
                }
            }
            case "answer" -> {
                if (!VoicePlugin.connected) {
                    PhoneClient.popup("No voice chat on this server");
                } else if (PhoneClient.callState == CallState.RINGING) {
                    whisper(PhoneClient.callWith, CALL + "answer");
                }
            }
            case "hangup" -> {
                if (PhoneClient.callState != CallState.NONE) whisper(PhoneClient.callWith, CALL + "end");
                finish();
            }
            default -> {
            }
        }
    }

    /** Handles a whisper. Returns true if it belongs to the phone and should stay out of chat. */
    public static boolean incoming(String from, String text) {
        if (text.startsWith(TEXT)) {
            PhoneClient.receive(new Net.ToClient("msg", from, text.substring(TEXT.length())));
            return true;
        }
        if (!text.startsWith(CALL)) return false;
        String[] parts = text.substring(CALL.length()).strip().split(" ");
        boolean partner = from.equalsIgnoreCase(PhoneClient.callWith) && PhoneClient.callState != CallState.NONE;
        switch (parts[0]) {
            case "ring" -> {
                if (PhoneClient.callState == CallState.NONE) {
                    caller = false;
                    ringStart = System.currentTimeMillis();
                    PhoneClient.receive(new Net.ToClient("ring", from, parts.length > 1 && parts[1].equals("video") ? "video" : ""));
                } else {
                    whisper(from, CALL + "busy");
                }
            }
            case "answer" -> {
                if (partner && caller && PhoneClient.callState == CallState.DIALING) startGroup(from);
            }
            case "join" -> {
                // only letters, numbers and dashes, so nothing else can be slipped into the command
                if (partner && !caller && PhoneClient.callState == CallState.RINGING && parts.length == 3
                        && parts[1].matches("[A-Za-z0-9-]{1,24}") && parts[2].matches("[A-Za-z0-9-]{1,24}")) {
                    command("voicechat join " + parts[1] + " " + parts[2]);
                    inGroup = true;
                    PhoneClient.receive(new Net.ToClient("connected", from, ""));
                }
            }
            case "busy" -> {
                if (partner) {
                    finish();
                    PhoneClient.popup(from + " is busy");
                }
            }
            case "end" -> {
                if (partner) finish();
            }
            default -> {
            }
        }
        return true;
    }

    /** Server plugins often send whispers as plain system messages. */
    public static boolean system(String line) {
        int at = line.indexOf(CALL);
        if (at < 0) at = line.indexOf(TEXT);
        if (at < 0) return false;
        String before = line.substring(0, at);
        String payload = line.substring(at);
        if (SENT.remove(payload)) return true; // the server showing us our own message
        Minecraft client = Minecraft.getInstance();
        if (!PRIVATE.matcher(before).find() || client.player == null) return false;
        for (PlayerInfo info : client.getConnection().getOnlinePlayers()) {
            String name = info.getProfile().name();
            if (!name.equals(client.player.getScoreboardName())
                    && Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(name) + "(?![A-Za-z0-9_])").matcher(before).find()) {
                return incoming(name, payload);
            }
        }
        return false;
    }

    public static void tick() {
        boolean waiting = PhoneClient.callState == CallState.DIALING || PhoneClient.callState == CallState.RINGING;
        if (waiting && ringStart > 0 && System.currentTimeMillis() - ringStart > 30_000) {
            send("hangup", "", "");
        }
    }

    public static void reset() {
        SENT.clear();
        inGroup = false;
        ringStart = 0;
    }

    private static void finish() {
        if (inGroup) command("voicechat leave");
        inGroup = false;
        ringStart = 0;
        if (PhoneClient.callState != CallState.NONE) PhoneClient.receive(new Net.ToClient("ended", "", ""));
    }

    /** Makes a hidden voice chat group (which joins us to it) and invites the other phone. */
    private static void startGroup(String other) {
        String name = "Phone-" + UUID.randomUUID().toString().substring(0, 8);
        String password = UUID.randomUUID().toString().substring(0, 12);
        try {
            Class<?> type = Class.forName("de.maxhenkel.voicechat.api.Group$Type");
            Object normal = type.getField("NORMAL").get(null);
            Object packet = Class.forName("de.maxhenkel.voicechat.net.CreateGroupPacket")
                    .getConstructor(String.class, String.class, type).newInstance(name, password, normal);
            for (Method method : Class.forName("de.maxhenkel.voicechat.net.ClientServerNetManager").getMethods()) {
                if (method.getName().equals("sendToServer") && method.getParameterCount() == 1) {
                    method.invoke(null, packet);
                    inGroup = true;
                    whisper(other, CALL + "join " + name + " " + password);
                    PhoneClient.receive(new Net.ToClient("connected", other, ""));
                    return;
                }
            }
            throw new NoSuchMethodException("sendToServer");
        } catch (ReflectiveOperationException e) {
            System.err.println("Phone Mod could not start a call: " + e);
            send("hangup", "", "");
            PhoneClient.popup("This voice chat version can't call");
        }
    }

    private static PlayerInfo online(String name) {
        var connection = Minecraft.getInstance().getConnection();
        return connection == null ? null : connection.getPlayerInfo(name);
    }

    private static void whisper(String name, String payload) {
        SENT.add(payload);
        if (SENT.size() > 30) SENT.remove(0);
        command("msg " + name + " " + payload);
    }

    private static void command(String command) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.connection.sendCommand(command);
    }
}
