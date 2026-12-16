package dev.dragonphone;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/** The phone while you keep playing: in your hand on the right, or waiting in its hotbar slot. */
public final class Held {
    /** One phone, so it keeps its page whether it is in your hand or open. */
    private static PhoneScreen phone;
    public static boolean out;
    /** Set for a moment so a picture of the game can be taken without the phone in it (video calls). */
    public static boolean suppress;
    private static long since;
    // sway: how far the phone has drifted and leaned, eased toward where the camera is turning
    private static float lastYaw, lastPitch, lastX, lastZ, swayX, swayY, tilt, bob, bobPhase;
    private static boolean swayReady;

    public static PhoneScreen phone() {
        if (phone == null) phone = new PhoneScreen();
        return phone;
    }

    public static void takeOut() {
        if (!out) since = System.currentTimeMillis();
        out = true;
    }

    public static void reset() {
        swayReady = false;
        swayX = swayY = tilt = bob = 0;
        out = false;
        phone = null;
    }

    public static void draw(GuiGraphicsExtractor g) {
        Minecraft client = Minecraft.getInstance();
        Waypoint.draw(g);
        Camera.draw(g);
        if (suppress) return;
        if (client.player == null || (phone != null && client.gui.screen() == phone)) return;
        if (!out) {
            slot(g);
            return;
        }
        int width = g.guiWidth();
        int height = g.guiHeight();
        float scale = Math.min(1f, height * 0.68f / 230f);
        float rise = 1 - Math.min(1f, (System.currentTimeMillis() - since) / 250f);
        float x = width - 130 * scale - width * 0.13f;
        float y = height - 230 * scale - height * 0.07f + rise * rise * height;

        updateSway(client);
        float breathe = (float) Math.sin(System.currentTimeMillis() / 900.0) * 1.2f;
        // the phone rests at a slight angle, like it is held in a hand
        phone().drawInHand(g, x + swayX * scale, y + (swayY + bob + breathe) * scale, scale, tilt - 5f);
    }

    /** The phone lags a little behind your view and leans into turns, so it feels held. */
    private static void updateSway(Minecraft client) {
        var player = client.player;
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        double dx = player.getX() - lastX;
        double dz = player.getZ() - lastZ;
        float walked = (float) Math.sqrt(dx * dx + dz * dz);
        float turnX = swayReady ? Mth.wrapDegrees(yaw - lastYaw) : 0;
        float turnY = swayReady ? pitch - lastPitch : 0;
        swayReady = true;
        lastYaw = yaw;
        lastPitch = pitch;
        lastX = (float) player.getX();
        lastZ = (float) player.getZ();

        // turning right pushes the phone left, looking up pushes it down
        float wantX = Mth.clamp(-turnX * 1.5f, -14f, 14f);
        float wantY = Mth.clamp(-turnY * 1.5f, -10f, 10f);
        swayX += (wantX - swayX) * 0.18f;
        swayY += (wantY - swayY) * 0.18f;
        tilt += (Mth.clamp(turnX * 0.9f, -9f, 9f) - tilt) * 0.15f;

        bobPhase += walked * 9f;
        float wantBob = Mth.clamp(walked * 40f, 0f, 1f) * (float) Math.sin(bobPhase) * 2.5f;
        bob += (wantBob - bob) * 0.3f;
    }

    /** A slot to the right of the hotbar, like the off hand slot on the left. */
    private static void slot(GuiGraphicsExtractor g) {
        int x = g.guiWidth() / 2 + 98;
        int y = g.guiHeight() - 23;
        g.fill(x, y, x + 22, y + 22, 0xFF8B8B8B);
        g.fill(x + 1, y + 1, x + 21, y + 21, 0xC0101014);
        g.pose().pushMatrix();
        g.pose().translate(x + 3, y + 3);
        g.pose().scale(0.5f, 0.5f);
        g.blit(RenderPipelines.GUI_TEXTURED, Identifier.fromNamespaceAndPath("dragonphone", "textures/item/phone.png"),
                0, 0, 0, 0, 32, 32, 32, 32);
        g.pose().popMatrix();
        // small coloured dots tell you what is new while the phone is put away
        if (!PhoneClient.UNREAD.isEmpty()) g.fill(x + 15, y + 2, x + 19, y + 6, 0xFF4FA8FF);
        if (PhoneClient.missed > 0) g.fill(x + 15, y + 8, x + 19, y + 12, 0xFFD23C46);
    }
}
