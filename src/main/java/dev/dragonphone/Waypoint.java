package dev.dragonphone;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

/** The spot you picked with "Go": an arrow and the distance stay on screen until you get there. */
public final class Waypoint {
    private static Places.Spot target;
    private static String liveName;

    public static Places.Spot target() {
        return target;
    }

    public static void set(Places.Spot spot) {
        target = spot;
        liveName = null;
    }

    /** Follows a friend who is sharing their live location, and keeps up as they move. */
    public static void follow(String friend) {
        liveName = friend;
        target = PhoneClient.LIVE.get(friend);
    }

    public static String liveName() {
        return liveName;
    }

    public static void clear() {
        target = null;
        liveName = null;
    }

    static String dimensionName(Minecraft client) {
        String full = client.level.dimension().toString();
        int colon = full.lastIndexOf(':');
        return (colon >= 0 ? full.substring(colon + 1) : full).replace("]", "").replace('_', ' ');
    }

    public static void draw(GuiGraphicsExtractor g) {
        Minecraft client = Minecraft.getInstance();
        if (liveName != null) {
            target = PhoneClient.LIVE.get(liveName);
            if (target == null) {
                liveName = null;
                return;
            }
        }
        if (target == null || client.player == null || client.level == null) return;
        if (!target.dimension().equals(dimensionName(client))) return;

        double dx = target.x() + 0.5 - client.player.getX();
        double dz = target.z() + 0.5 - client.player.getZ();
        int distance = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
        if (distance <= 4) {
            client.player.sendOverlayMessage(net.minecraft.network.chat.Component.literal("You arrived at " + target.name()));
            target = null;
            liveName = null;
            return;
        }

        // yaw 0 faces south in the game; the arrow points up when the spot is straight ahead
        float toTarget = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float relative = Mth.wrapDegrees(toTarget - client.player.getYRot());
        int cx = g.guiWidth() / 2;
        int cy = 34;
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().rotate((float) Math.toRadians(relative));
        for (int row = 0; row < 9; row++) {
            g.fill(-row / 2 - 1, row - 6, row / 2 + 2, row - 5, 0xFFFFFFFF);
        }
        g.fill(-1, 3, 2, 9, 0xFFFFFFFF);
        g.pose().popMatrix();
        String label = target.name() + "  " + distance + " blocks";
        g.centeredText(client.font, label, cx, cy + 14, 0xFFFFFFFF);
    }
}
