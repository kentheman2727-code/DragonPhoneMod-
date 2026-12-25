package dev.dragonphone;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/**
 * The browser in the phone. It needs the free "MCEF Modern" mod; without it everything here does
 * nothing and the phone falls back to opening YouTube in your normal browser.
 */
public final class Web {
    public static final String YOUTUBE = "https://www.youtube.com/";
    public static final String GOOGLE = "https://www.google.com/";
    /** Where the browser starts, and where its Home button goes: it depends on the app that is open. */
    public static String home = YOUTUBE;
    /** How zoomed out the page is: a bigger number fits more of it on the phone. */
    public static int scale = 3;
    private static final boolean AVAILABLE = FabricLoader.getInstance().isModLoaded("mcef-modern");

    private Web() {
    }

    public static boolean available() {
        return AVAILABLE;
    }

    /** What the browser is busy doing, or null once it is ready. */
    public static String status() {
        return AVAILABLE ? WebView.status() : "MCEF Modern is not installed";
    }

    public static void show(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        if (!AVAILABLE) return;
        WebView.ensure(home, w * scale, h * scale);
        WebView.draw(g, x, y, w, h);
    }

    public static boolean failed() {
        return AVAILABLE && WebView.failed();
    }

    public static String error() {
        return AVAILABLE ? WebView.error() : "";
    }

    public static boolean ready() {
        return AVAILABLE && WebView.ready();
    }

    public static boolean focused() {
        return AVAILABLE && WebView.focused();
    }

    public static void focus(boolean on) {
        if (AVAILABLE) WebView.focus(on);
    }

    public static void click(MouseButtonEvent event, boolean doubled, int x, int y) {
        if (AVAILABLE) WebView.click(event, doubled, x, y);
    }

    public static void release(MouseButtonEvent event, int x, int y) {
        if (AVAILABLE) WebView.release(event, x, y);
    }

    public static void move(int x, int y) {
        if (AVAILABLE) WebView.move(x, y);
    }

    public static void scroll(int x, int y, double amount) {
        if (AVAILABLE) WebView.scroll(x, y, amount);
    }

    public static void keyDown(KeyEvent event) {
        if (AVAILABLE) WebView.keyDown(event);
    }

    public static void keyUp(KeyEvent event) {
        if (AVAILABLE) WebView.keyUp(event);
    }

    public static void type(CharacterEvent event) {
        if (AVAILABLE) WebView.type(event);
    }

    public static void load(String url) {
        if (AVAILABLE) WebView.load(url);
    }

    public static void back() {
        if (AVAILABLE) WebView.back();
    }

    public static void reload() {
        if (AVAILABLE) WebView.reload();
    }

    public static void close() {
        if (AVAILABLE) WebView.close();
    }

    /** Called every tick: closes the browser when the phone has not shown it for a while, to save memory. */
    public static void tick() {
        if (AVAILABLE && WebView.ready() && System.currentTimeMillis() - WebView.lastDraw() > 20000) WebView.close();
    }
}
