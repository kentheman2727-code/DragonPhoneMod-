package dev.dragonphone;

import net.dimaskama.mcef.api.MCEFApi;
import net.dimaskama.mcef.api.MCEFBrowser;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import org.joml.Matrix3x2f;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * The real web browser inside the phone, from the MCEF Modern mod. Only used through {@link Web},
 * which makes sure that mod is installed first.
 */
final class WebView {
    /** The page is drawn this many times bigger than it is on the phone, so text stays readable. */
    static final int SCALE = 3;
    private static MCEFBrowser browser;
    private static long lastDraw;
    private static boolean focused;

    private WebView() {
    }

    /** Null when the browser is ready, otherwise what it is busy doing. */
    static String status() {
        MCEFApi.Initialization init = MCEFApi.initialize();
        CompletableFuture<MCEFApi> future = init.getFuture();
        if (future.isCompletedExceptionally()) return "The browser could not start. See the game log.";
        if (future.isDone()) return null;
        String stage = switch (init.getStage()) {
            case DOWNLOADING -> "Downloading the browser";
            case EXTRACTING -> "Unpacking the browser";
            case INSTALL -> "Installing the browser";
            default -> "Starting the browser";
        };
        float percent = init.getPercentage();
        return percent >= 0 ? String.format(Locale.ROOT, "%s %.0f%%", stage, percent) : stage;
    }

    static boolean failed() {
        return MCEFApi.initialize().getFuture().isCompletedExceptionally();
    }

    /** Why the browser could not start, in plain words from the error. */
    static String error() {
        try {
            MCEFApi.initialize().getFuture().join();
            return "";
        } catch (RuntimeException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            String message = cause.getMessage();
            return cause.getClass().getSimpleName() + (message == null ? "" : ": " + message);
        }
    }

    static boolean ready() {
        return browser != null;
    }

    static void ensure(String url, int width, int height) {
        if (browser != null) return;
        CompletableFuture<MCEFApi> future = MCEFApi.getInstanceFuture();
        if (future.isDone() && !future.isCompletedExceptionally()) {
            browser = future.join().createBrowser(url, false);
            browser.resize(width, height);
            browser.setFocus(false);
        }
    }

    static void draw(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        lastDraw = System.currentTimeMillis();
        if (browser == null) return;
        GpuTextureView view = browser.getTextureView();
        if (view == null) return;
        g.guiRenderState.addGuiElement(new BlitRenderState(
                RenderPipelines.GUI_TEXTURED,
                TextureSetup.singleTexture(view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)),
                new Matrix3x2f(g.pose()),
                x, y, x + w, y + h,
                0.0F, 1.0F, 0.0F, 1.0F,
                0xFFFFFFFF,
                g.scissorStack.peek()));
    }

    static boolean focused() {
        return focused && browser != null;
    }

    static void focus(boolean on) {
        focused = on;
        if (browser != null) browser.setFocus(on);
    }

    private static MouseButtonEvent moved(MouseButtonEvent event, int x, int y) {
        return new MouseButtonEvent((x) * SCALE, (y) * SCALE, new MouseButtonInfo(event.button(), event.modifiers()));
    }

    static void click(MouseButtonEvent event, boolean doubled, int x, int y) {
        if (browser != null) browser.onMouseClicked(moved(event, x, y), doubled);
    }

    static void release(MouseButtonEvent event, int x, int y) {
        if (browser != null) browser.onMouseReleased(moved(event, x, y));
    }

    static void move(int x, int y) {
        if (browser != null) browser.onMouseMoved(x * SCALE, y * SCALE);
    }

    static void scroll(int x, int y, double amount) {
        if (browser != null) browser.onMouseScrolled(x * SCALE, y * SCALE, amount);
    }

    static void keyDown(KeyEvent event) {
        if (browser != null) browser.onKeyPressed(event);
    }

    static void keyUp(KeyEvent event) {
        if (browser != null) browser.onKeyReleased(event);
    }

    static void type(CharacterEvent event) {
        if (browser != null) browser.onCharTyped(event);
    }

    static void load(String url) {
        if (browser != null) browser.getCefBrowser().loadURL(url);
    }

    static void back() {
        if (browser != null) browser.getCefBrowser().goBack();
    }

    static void reload() {
        if (browser != null) browser.getCefBrowser().reload();
    }

    static long lastDraw() {
        return lastDraw;
    }

    static void close() {
        focused = false;
        if (browser != null) {
            browser.close();
            browser = null;
        }
    }
}
