package dev.dragonphone;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** The phone while you keep playing: in your hand on the right, or waiting in its hotbar slot. */
public final class Held {
    /** One phone, so it keeps its page whether it is in your hand or open. */
    private static PhoneScreen phone;
    public static boolean out;
    private static long since;

    public static PhoneScreen phone() {
        if (phone == null) phone = new PhoneScreen();
        return phone;
    }

    public static void takeOut() {
        if (!out) since = System.currentTimeMillis();
        out = true;
    }

    public static void reset() {
        out = false;
        phone = null;
    }

    public static void draw(GuiGraphicsExtractor g) {
        Minecraft client = Minecraft.getInstance();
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

        phone().drawInHand(g, x, y, scale);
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
        if (!PhoneClient.UNREAD.isEmpty()) g.fill(x + 16, y + 2, x + 20, y + 6, 0xFFD23C46);
    }
}
