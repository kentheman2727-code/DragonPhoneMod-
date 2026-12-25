package dev.dragonphone;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class PhoneClient implements ClientModInitializer {
    public record Message(boolean mine, String text, Identifier picture) {
        public Message(boolean mine, String text) {
            this(mine, text, null);
        }
    }

    public enum CallState {NONE, DIALING, RINGING, ACTIVE}

    public static final Map<String, List<Message>> CHATS = new HashMap<>();
    public static final Map<String, Integer> UNREAD = new HashMap<>();
    public static CallState callState = CallState.NONE;
    public static String callWith = "";
    public static long callStart;
    /** Whether the current call is a video call. */
    public static boolean video;
    /** Calls that rang and were not answered, shown as a dot by the hotbar. */
    public static int missed;
    /** Friends sharing their live location with you: name to their last spot. */
    public static final Map<String, Places.Spot> LIVE = new HashMap<>();
    /** Friends you are sharing your own location with. */
    public static final java.util.Set<String> SHARING = new HashSet<>();
    /** Whether the phone opens by itself when someone calls. */
    public static boolean popOnCall = true;
    public static String notice = "";
    public static long noticeUntil;
    public static boolean sounds = true;
    /** Ticks until the camera app takes its picture, so the phone is off screen first. */
    public static int photoIn;
    /** Other players who have their phone out right now. */
    public static final Set<UUID> PHONES_OUT = new HashSet<>();
    private static boolean toldServer;
    private static int ringTimer;
    private static KeyMapping openKey;
    private static KeyMapping awayKey;

    @Override
    public void onInitializeClient() {
        Contacts.load();
        Wallpaper.load();
        Prefs.load();
        openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.dragonphone.phone", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UP, KeyMapping.Category.MISC));

        awayKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.dragonphone.away", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_DOWN, KeyMapping.Category.MISC));
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("dragonphone", "phone"), (graphics, delta) -> Held.draw(graphics));

        ClientPlayNetworking.registerGlobalReceiver(Net.ToClient.TYPE, (packet, context) -> receive(packet));

        // whispers from other phones are kept out of the chat box
        ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> {
            String text = signed != null ? signed.signedContent() : message.getString();
            if (params.chatType().is(ChatType.MSG_COMMAND_OUTGOING)) return !text.startsWith("[phone");
            if (sender == null || !params.chatType().is(ChatType.MSG_COMMAND_INCOMING)) return true;
            return !Direct.incoming(sender.name(), text);
        });
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || !Direct.system(message.getString()));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            Direct.tick();
            Pictures.tick(client);
            Camera.tick(client);
            videoTick(client);
            Music.tick();
            Web.tick();
            Social.tick();
            walkWithPhoneOpen(client);
            // tell the server when the phone comes out or goes away, so others can see it
            if (Held.out != toldServer && ClientPlayNetworking.canSend(Net.ToServer.TYPE)) {
                toldServer = Held.out;
                send("pose", "", toldServer ? "out" : "away");
            }
            if (photoIn > 0 && --photoIn == 0) {
                Screenshot.grab(client.gameDirectory, client.gameRenderer.mainRenderTarget(),
                        result -> client.execute(() -> popup("Photo saved")));
            }
            // first press puts the phone in your hand, the second lets you click on it
            while (openKey.consumeClick()) {
                if (client.gui.screen() != null) continue;
                if (Held.out) {
                    client.gui.setScreen(Held.phone());
                } else {
                    Held.takeOut();
                }
            }
            while (awayKey.consumeClick()) Held.out = false;
            if (callState == CallState.RINGING && !Prefs.doNotDisturb && ringTimer++ % 20 == 0) playRingtone();
        });

        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (level.isClientSide() && player.getItemInHand(hand).is(PhoneMod.PHONE)) {
                Held.takeOut();
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            CHATS.clear();
            PHONES_OUT.clear();
            LIVE.clear();
            SHARING.clear();
            toldServer = false;
            UNREAD.clear();
            callState = CallState.NONE;
            Direct.reset();
            Pictures.reset();
            Held.reset();
        });
    }

    /** Uses the phone mod on the server if it is there, otherwise goes through /msg. */
    /** Screens normally stop you moving, so read the movement keys ourselves while the phone is open. */
    private static void walkWithPhoneOpen(Minecraft client) {
        if (client.gui.screen() == null || client.gui.screen() != Held.phone() || Held.phone().typing()) return;
        var options = client.options;
        List<KeyMapping> keys = new ArrayList<>(List.of(options.keyUp, options.keyDown, options.keyLeft,
                options.keyRight, options.keyJump));
        if (!options.toggleCrouch().get()) keys.add(options.keyShift);
        if (!options.toggleSprint().get()) keys.add(options.keySprint);
        for (KeyMapping mapping : keys) {
            InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(mapping);
            // the arrows belong to the phone, so ignore anything bound to them
            if (key.getType() == InputConstants.Type.KEYSYM && key.getValue() != GLFW.GLFW_KEY_UP
                    && key.getValue() != GLFW.GLFW_KEY_DOWN) {
                mapping.setDown(InputConstants.isKeyDown(client.getWindow(), key.getValue()));
            }
        }
    }

    public static void send(String action, String target, String text) {
        if (action.equals("call") && callState == CallState.NONE) video = false;
        if (ClientPlayNetworking.canSend(Net.ToServer.TYPE)) {
            ClientPlayNetworking.send(new Net.ToServer(action, target, text));
        } else {
            Direct.send(action, target, text);
        }
    }

    static void receive(Net.ToClient packet) {
        String other = packet.other();
        switch (packet.event()) {
            case "msg" -> {
                if (!Prefs.allows(other, Prefs.whoMessages)) return;
                if (packet.text().startsWith(Pictures.MARK)) {
                    Pictures.piece(other, packet.text());
                    return;
                }
                chat(other).add(new Message(false, packet.text()));
                UNREAD.merge(other, 1, Integer::sum);
                if (Prefs.messageBanners && !Prefs.doNotDisturb) {
                    popup(Prefs.previews ? other + ": " + packet.text() : "New message from " + other);
                    if (Prefs.messageSound) play(SoundEvents.NOTE_BLOCK_CHIME.value());
                }
            }
            case "photo" -> Pictures.whole(other, packet.text());
            case "feed_item" -> Social.item(other, packet.text());
            case "feed_media" -> Social.media(packet.text());
            case "feed_gone" -> Social.gone(packet.text());
            case "cam" -> {
                boolean on = packet.text().equals("on");
                if (on && !remoteCam) popup(other + " turned on their camera");
                remoteCam = on;
                if (!on) dropFrame();
            }
            case "frame" -> {
                final long mine = ++frameCounter;
                final String text = packet.text();
                java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    try {
                        return Pictures.decodeFrame(java.util.Base64.getDecoder().decode(text));
                    } catch (IllegalArgumentException e) {
                        return null;
                    }
                }).thenAccept(image -> Minecraft.getInstance().execute(() -> {
                    if (image == null || mine < shownFrame) return;
                    shownFrame = mine;
                    Identifier made = Pictures.frameFrom(image);
                    dropFrame();
                    remoteFrame = made;
                    remoteCam = true;
                    lastFrameAt = System.currentTimeMillis();
                }));
            }
            case "live" -> {
                String[] part = packet.text().split("\\|");
                if (part.length == 4) {
                    try {
                        LIVE.put(other, new Places.Spot(other, part[0], Integer.parseInt(part[1]), Integer.parseInt(part[2]), Integer.parseInt(part[3])));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            case "livestop" -> {
                LIVE.remove(other);
                if (Waypoint.liveName() != null && Waypoint.liveName().equals(other)) Waypoint.clear();
            }
            case "pose" -> {
                try {
                    UUID who = UUID.fromString(other);
                    if (packet.text().equals("out")) PHONES_OUT.add(who);
                    else PHONES_OUT.remove(who);
                } catch (IllegalArgumentException ignored) {
                }
            }
            case "sent" -> {
                // photo pieces get one bubble of their own once they have all gone
                if (!packet.text().startsWith(Pictures.MARK)) chat(other).add(new Message(true, packet.text()));
            }
            case "dialing" -> setCall(CallState.DIALING, other);
            case "ring" -> {
                if (!Prefs.allows(other, Prefs.whoCalls)) {
                    send("hangup", "", "");
                    return;
                }
                setCall(CallState.RINGING, other);
                video = false;
                if (popOnCall && !Prefs.doNotDisturb) Held.takeOut();
                ringTimer = 0;
                if (!Prefs.doNotDisturb) popup(other + " is calling! Press " + openKey.getTranslatedKeyMessage().getString() + " to answer");
            }
            case "connected" -> {
                setCall(CallState.ACTIVE, other);
                callStart = System.currentTimeMillis();
            }
            case "ended" -> {
                if (callState == CallState.RINGING) missed++;
                if (callState != CallState.NONE) popup("Call ended");
                callState = CallState.NONE;
            }
            case "error" -> popup(other + ": " + packet.text());
            default -> {
            }
        }
    }

    public static List<Message> chat(String name) {
        return CHATS.computeIfAbsent(name, key -> new ArrayList<>());
    }

    /** My camera is on, so my friend sees what I see. */
    public static boolean camOn;
    /** My friend's camera is on. */
    public static boolean remoteCam;
    /** The newest picture from my friend's camera. */
    public static Identifier remoteFrame;
    private static long lastFrameAt;
    private static long frameCounter;
    private static long shownFrame;
    private static int frameTimer = 100;
    private static boolean snapping;

    private static void dropFrame() {
        if (remoteFrame != null) Minecraft.getInstance().getTextureManager().release(remoteFrame);
        remoteFrame = null;
    }

    public static void setCamera(boolean on) {
        camOn = on;
        frameTimer = 100;
        send("cam", "", on ? "on" : "off");
    }

    static boolean videoPossible() {
        return ClientPlayNetworking.canSend(Net.ToServer.TYPE);
    }

    private static void videoTick(Minecraft client) {
        if (callState != CallState.ACTIVE) {
            if (camOn || remoteCam || remoteFrame != null) {
                camOn = false;
                remoteCam = false;
                dropFrame();
            }
            Held.suppress = false;
            Camera.endCallView(client);
            return;
        }
        if (Held.suppress) {
            // the last picture on screen had no phone in it, so take it now
            Held.suppress = false;
            snap(client);
            return;
        }
        if (camOn && !snapping && ++frameTimer >= 4 && videoPossible() && client.player != null) {
            frameTimer = 0;
            Held.suppress = true;
        }
        if (remoteCam && lastFrameAt != 0 && System.currentTimeMillis() - lastFrameAt > 6000) {
            remoteCam = false;
            dropFrame();
        }
    }

    private static final int FRAME_W = 108;
    private static final int FRAME_H = 180;

    /** Shrinks what the game is showing into a small portrait picture and sends it to my friend. */
    private static void snap(Minecraft client) {
        snapping = true;
        net.minecraft.client.Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
            int[] pixels = new int[FRAME_W * FRAME_H];
            try {
                int sw = image.getWidth();
                int sh = image.getHeight();
                int cw = Math.min(sw, (int) (sh * 0.6f));
                int x0 = (sw - cw) / 2;
                for (int ty = 0; ty < FRAME_H; ty++) {
                    for (int tx = 0; tx < FRAME_W; tx++) {
                        int r = 0;
                        int gr = 0;
                        int b = 0;
                        for (int i = 0; i < 2; i++) {
                            for (int j = 0; j < 2; j++) {
                                int sx = x0 + (int) ((tx + (i + 0.5f) / 2f) * cw / FRAME_W);
                                int sy = (int) ((ty + (j + 0.5f) / 2f) * sh / FRAME_H);
                                int argb = image.getPixel(Math.min(sx, sw - 1), Math.min(sy, sh - 1));
                                r += argb >> 16 & 255;
                                gr += argb >> 8 & 255;
                                b += argb & 255;
                            }
                        }
                        pixels[ty * FRAME_W + tx] = (r / 4) << 16 | (gr / 4) << 8 | b / 4;
                    }
                }
            } finally {
                image.close();
            }
            // the slow part (making the JPEG) runs away from the game so it does not stutter
            java.util.concurrent.CompletableFuture.runAsync(() -> {
                byte[] jpeg = null;
                try {
                    java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(FRAME_W, FRAME_H, java.awt.image.BufferedImage.TYPE_INT_RGB);
                    out.setRGB(0, 0, FRAME_W, FRAME_H, pixels, 0, FRAME_W);
                    jpeg = Pictures.jpeg(out, 0.6f);
                    if (jpeg.length > 12000) jpeg = Pictures.jpeg(out, 0.4f);
                } catch (java.io.IOException ignored) {
                }
                byte[] sendable = jpeg;
                client.execute(() -> {
                    snapping = false;
                    if (sendable != null && camOn && callState == CallState.ACTIVE) {
                        send("frame", "", java.util.Base64.getEncoder().encodeToString(sendable));
                    }
                });
            });
        });
    }

    private static void setCall(CallState state, String other) {
        callState = state;
        callWith = other;
    }

    static void playRingtone() {
        var sound = switch (Prefs.ringtone) {
            case 1 -> SoundEvents.NOTE_BLOCK_CHIME.value();
            case 2 -> SoundEvents.NOTE_BLOCK_FLUTE.value();
            case 3 -> SoundEvents.NOTE_BLOCK_PLING.value();
            default -> SoundEvents.NOTE_BLOCK_BELL.value();
        };
        play(sound, Prefs.ringVolume / 100f);
    }

    static void popup(String text) {
        notice = text;
        noticeUntil = System.currentTimeMillis() + 4000;
        Minecraft client = Minecraft.getInstance();
        if (client.player != null && Prefs.banners) client.player.sendOverlayMessage(Component.literal(text));
    }

    /** The name of the key that takes the phone out, like "Up Arrow". */
    static String openKeyName() {
        return openKey.getTranslatedKeyMessage().getString();
    }

    /** The name of the key that puts the phone away. */
    static String awayKeyName() {
        return awayKey.getTranslatedKeyMessage().getString();
    }

    private static void play(SoundEvent sound) {
        play(sound, 1f);
    }

    /** Plays a phone sound; the ring uses its own volume on top of the main one. */
    private static void play(SoundEvent sound, float extra) {
        if (sounds) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, Prefs.STYLE_PITCH[Prefs.style], Prefs.volume / 100f * extra));
    }
}
