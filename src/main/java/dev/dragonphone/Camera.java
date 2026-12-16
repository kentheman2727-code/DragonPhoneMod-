package dev.dragonphone;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.Screenshot;

/** The phone's camera: zoom, a grid while you frame the shot, a self-timer and a selfie view. Photos have no HUD. */
public final class Camera {
    public static final float[] ZOOMS = {1f, 1.5f, 2f, 3f};
    public static final int[] TIMERS = {0, 3, 10};
    public static int zoomIndex;
    public static int timerIndex;
    public static boolean grid = true;
    public static boolean selfie;

    private static int countdown = -1;
    private static int shot;
    private static int waiting;
    private static boolean active;
    private static int savedFov;
    private static CameraType savedView;
    private static boolean savedHide;

    private static boolean previewing;
    private static int previewFov;
    private static CameraType previewView;

    /** The normal field of view, even while the camera app is zoomed. */
    public static int previewBase(int current) {
        return previewing ? previewFov : current;
    }

    /** While the camera app is open: shows the zoom and the selfie view live, so the viewfinder is what you will get. */
    public static void preview(Minecraft client) {
        if (active || client.player == null) return;
        if (!previewing) {
            previewing = true;
            previewFov = client.options.fov().get();
            previewView = client.options.getCameraType();
        }
        client.options.fov().set(Math.max(30, Math.round(previewFov / ZOOMS[zoomIndex])));
        client.options.setCameraType(selfie ? CameraType.THIRD_PERSON_FRONT : previewView);
    }

    /** Puts the view back how it was when the camera app is left. */
    public static void endPreview(Minecraft client) {
        if (!previewing) return;
        previewing = false;
        client.options.fov().set(previewFov);
        client.options.setCameraType(previewView);
    }

    private static CameraType callSaved;

    /** Turns the view round so the game camera faces you, for the phone's video call. */
    public static void callSelfie(Minecraft client) {
        if (callSaved == null) callSaved = client.options.getCameraType();
        client.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
    }

    public static boolean callSelfieOn() {
        return callSaved != null;
    }

    public static void endCallView(Minecraft client) {
        if (callSaved == null) return;
        client.options.setCameraType(callSaved);
        callSaved = null;
    }

    public static boolean busy() {
        return active;
    }

    /** The zoom you really get: the game only lets the field of view go down to 30. */
    public static float effectiveZoom(int base) {
        return base / (float) Math.max(30, Math.round(base / ZOOMS[zoomIndex]));
    }

    /** Starts the shot. The phone should already be put away. */
    public static void start(Minecraft client) {
        if (active || client.player == null) return;
        savedFov = client.options.fov().get();
        savedView = client.options.getCameraType();
        savedHide = client.gui.hud.isHidden();
        active = true;
        client.options.fov().set(Math.max(30, Math.round(savedFov / ZOOMS[zoomIndex])));
        if (selfie) client.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        countdown = Math.max(5, TIMERS[timerIndex] * 20);
    }

    public static void tick(Minecraft client) {
        if (!active) return;
        if (client.player == null) {
            restore(client);
            return;
        }
        if (countdown > 0) {
            if (--countdown == 0) {
                countdown = -1;
                if (!client.gui.hud.isHidden()) client.gui.hud.toggle();
                shot = 3;
            }
        } else if (shot > 0) {
            if (--shot == 0) {
                waiting = 100;
                Screenshot.grab(client.gameDirectory, client.gameRenderer.mainRenderTarget(), result -> client.execute(() -> {
                    restore(client);
                    PhoneClient.popup("Photo saved");
                }));
            }
        } else if (waiting > 0 && --waiting == 0) {
            // the screenshot never came back, so do not leave the screen stuck
            restore(client);
        }
    }

    private static void restore(Minecraft client) {
        if (!active) return;
        active = false;
        client.options.fov().set(savedFov);
        client.options.setCameraType(savedView);
        if (client.gui.hud.isHidden() != savedHide) client.gui.hud.toggle();
        countdown = -1;
        shot = 0;
        waiting = 0;
    }

    /** Grid and countdown while you get ready for the photo. */
    public static void draw(GuiGraphicsExtractor g) {
        if (countdown <= 0) return;
        Minecraft client = Minecraft.getInstance();
        int w = g.guiWidth();
        int h = g.guiHeight();
        if (grid) {
            for (int i = 1; i < 3; i++) {
                g.fill(w * i / 3, 0, w * i / 3 + 1, h, 0x80FFFFFF);
                g.fill(0, h * i / 3, w, h * i / 3 + 1, 0x80FFFFFF);
            }
        }
        if (countdown > 20) {
            String text = Integer.toString((countdown + 19) / 20);
            g.pose().pushMatrix();
            g.pose().translate(w / 2f, h / 2f);
            g.pose().scale(4f, 4f);
            g.centeredText(client.font, text, 0, -4, 0xFFFFFFFF);
            g.pose().popMatrix();
        }
    }
}
