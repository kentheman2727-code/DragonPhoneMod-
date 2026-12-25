package dev.dragonphone;

import dev.dragonphone.PhoneClient.CallState;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import net.fabricmc.loader.api.FabricLoader;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Locale;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

public class PhoneScreen extends Screen {
    private static final int W = 130;
    private static final int H = 230;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREY = 0xFFA096BE;
    private static final int GREEN = 0xFF2EAA5A;
    private static final int BLUE = 0xFF288CD2;
    private static final int ORANGE = 0xFFD7822D;
    private static final int SLATE = 0xFF686478;
    private static final int RED = 0xFFD23C46;

    private enum Page {HOME, PEOPLE, CHAT, SETTINGS, CLOCK, COMPASS, LOCK, PICKER, VIEW, GAME, DASH, STORE, SNAKE, HOP, CHESS, WATCH, FEED, COMPOSE, SETUP, MUSIC, ABOUT, CAMERA, GALLERY, CALCULATOR, CALENDAR, NOTES, WEATHER, DIALER, BROWSER, BLOCKED}

    private record Button(int x, int y, int w, int h, Runnable action) {
    }

    private final List<Button> buttons = new ArrayList<>();
    private Page page = Page.LOCK;
    private final long openedAt = System.currentTimeMillis();
    /** True while it is drawn in your hand rather than open. */
    private boolean inHand;
    private float handX;
    private float handY;
    private float handScale;
    private String chatWith = "";
    private int setupStep;
    private EditBox input;
    private Identifier viewing;
    private Page viewBack = Page.CHAT;
    private File viewingFile;
    private int scroll;
    private int left;
    private int top;
    /** The number typed on the keypad. */
    private String dialled = "";
    /** The month the calendar is showing and the day that is picked. */
    private YearMonth month = YearMonth.now();
    private LocalDate day = LocalDate.now();

    public PhoneScreen() {
        super(Component.literal("Phone"));
        if (!Prefs.setupDone) page = Page.SETUP;
    }

    @Override
    protected void init() {
        inHand = false;
        left = (width - W) / 2;
        top = (height - H) / 2;
        input = null;
        if (wantsInput()) {
            input = new EditBox(font, left + 10, top + H - 30, page == Page.CHAT ? W - 40 : W - 20, 16, Component.literal("Type here"));
            input.setMaxLength(page == Page.CHAT || page == Page.WATCH ? 200 : page == Page.COMPOSE ? 80
                    : page == Page.NOTES || page == Page.CALENDAR ? 60 : 17);
            input.setHint(Component.literal(page == Page.CHAT ? "Message" : page == Page.WATCH ? "Search or paste a link"
                    : page == Page.COMPOSE ? "Write a caption" : page == Page.NOTES ? "New note, then Enter"
                    : page == Page.CALENDAR ? "New event, then Enter" : "Add a name"));
            addRenderableWidget(input);
        }
    }

    private boolean wantsInput() {
        return page == Page.CHAT && !callShowing() || page == Page.COMPOSE || page == Page.WATCH && !Web.available() || page == Page.PEOPLE && PhoneClient.callState == CallState.NONE
                || (page == Page.NOTES || page == Page.CALENDAR) && !callShowing();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void open(Page next) {
        zoomPhoto = false;
        dash.release();
        if (webPage() && next != page) Web.close();
        if (next == Page.WATCH) {
            Web.home = Web.YOUTUBE;
            Web.scale = 3;
        }
        if (next == Page.BROWSER) {
            Web.home = Web.GOOGLE;
            Web.scale = 10;
        }
        if (next == Page.FEED && page != Page.COMPOSE) Social.refresh();
        if (next == Page.COMPOSE) {
            composeFile = null;
            composeClip = false;
            Pictures.loadRecent();
        }
        if (next == Page.DASH) dashMenu = true;
        if (page == Page.CAMERA && next != Page.CAMERA) Camera.endPreview(minecraft);
        if (next == Page.CAMERA) {
            Camera.preview(minecraft);
            Pictures.loadRecent();
        }
        if (next == Page.PEOPLE) PhoneClient.missed = 0;
        if (next == Page.CALENDAR) {
            month = YearMonth.now();
            day = LocalDate.now();
        }
        page = next;
        scroll = 0;
        rebuildWidgets();
    }

    /** Draws the phone itself from its picture, at double size. */
    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        if (Held.suppress) return;
        float left1 = 1 - Math.min(1f, (System.currentTimeMillis() - openedAt) / 250f);
        int rest = (height - H) / 2;
        top = rest + (int) (left1 * left1 * (height - rest));
        g.fill(left - 2, top + 48, left, top + 62, 0xFF6E707C);
        g.fill(left - 2, top + 70, left, top + 94, 0xFF6E707C);
        g.fill(left + W + 2, top + 66, left + W + 5, top + 100, 0xFF6E707C);
        drawBody(g);
    }

    @Override
    public void removed() {
        Camera.endPreview(minecraft);
        super.removed();
    }

    boolean typing() {
        return input != null && getFocused() == input;
    }

    private void drawBody(GuiGraphicsExtractor g) {
        // a smooth edge behind the phone gives it some thickness
        g.pose().pushMatrix();
        g.pose().translate(left + 3, top + 1);
        g.pose().scale(1 / 3f, 1 / 3f);
        g.blit(RenderPipelines.GUI_TEXTURED, art(seeThrough() ? "side_ring" : "side"), 0, 0, 0, 0, 390, 690, 390, 690);
        g.pose().popMatrix();
        g.pose().pushMatrix();
        g.pose().translate(left, top);
        g.pose().scale(1 / 3f, 1 / 3f);
        g.blit(RenderPipelines.GUI_TEXTURED, art(seeThrough() ? "frame" : Wallpaper.FILES[Wallpaper.chosen]), 0, 0, 0, 0, 390, 690, 390, 690);
        g.pose().popMatrix();
    }

    private static Identifier art(String name) {
        return Identifier.fromNamespaceAndPath("dragonphone", "textures/gui/" + name + ".png");
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        if (Held.suppress) return;
        hoverX = mouseX - left;
        hoverY = mouseY - top;
        buttons.clear();
        // the selfie view stays when the phone goes from open to your hand; it only ends with the call or Flip
        if (flipped && !Camera.callSelfieOn()) flipped = false;
        if (flipped && PhoneClient.callState != CallState.ACTIVE) {
            flipped = false;
            Camera.endCallView(minecraft);
        }
        if (page == Page.CAMERA && !callShowing()) {
            screenFill(g, 0, 36, 0xFF0B0B10, 0xFF0B0B10);
            screenFill(g, 150, H, 0xFF0B0B10, 0xFF0B0B10);
        }
        String time = LocalTime.now().format(DateTimeFormatter.ofPattern(Prefs.clock24 ? "H:mm" : "h:mm", Locale.ENGLISH));
        g.text(font, styled(SMALL_FONT, time), left + 10, top + 8, WHITE, false);
        // pill in the middle, green with a timer while on a call
        boolean onCall = PhoneClient.callState == CallState.ACTIVE;
        round(g, left + 41, top + 5, 46, 13, onCall ? GREEN : 0xFF050507);
        if (onCall) {
            long seconds = (System.currentTimeMillis() - PhoneClient.callStart) / 1000;
            g.centeredText(font, String.format("%d:%02d", seconds / 60, seconds % 60), left + 64, top + 8, WHITE);
        }
        for (int i = 0; i < 4; i++) {
            g.fill(left + 91 + i * 3, top + 13 - i * 2, left + 93 + i * 3, top + 15, WHITE);
        }
        g.fill(left + 106, top + 8, left + 119, top + 15, WHITE);
        g.fill(left + 119, top + 10, left + 121, top + 13, WHITE);

        if (callShowing()) {
            drawCall(g);
        } else {
            switch (page) {
                case LOCK -> drawLock(g);
                case HOME -> drawHome(g);
                case CLOCK -> drawClock(g);
                case COMPASS -> drawCompass(g);
                case PEOPLE -> drawPeople(g);
                case CHAT -> drawChat(g);
                case PICKER -> drawPicker(g);
                case VIEW -> drawView(g);
                case GAME -> drawGame(g);
                case DASH -> drawDash(g);
                case STORE -> drawStore(g);
                case SNAKE -> drawSnake(g);
                case HOP -> drawHop(g);
                case CHESS -> drawChess(g);
                case WATCH -> drawWatch(g);
                case FEED -> drawFeed(g);
                case COMPOSE -> drawCompose(g);
                case SETTINGS -> drawSettings(g);
                case SETUP -> drawSetup(g);
                case MUSIC -> drawMusic(g);
                case ABOUT -> drawAbout(g);
                case CAMERA -> drawCamera(g);
                case GALLERY -> drawGallery(g);
                case CALCULATOR -> drawCalculator(g);
                case CALENDAR -> drawCalendar(g);
                case NOTES -> drawNotes(g);
                case WEATHER -> drawWeather(g);
                case DIALER -> drawDialer(g);
                case BROWSER -> drawBrowser(g);
                case BLOCKED -> drawBlocked(g);
            }
        }

        if (System.currentTimeMillis() < PhoneClient.noticeUntil) {
            round(g, left + 8, top + 58, W - 16, 24, 0xF0141022);
            g.centeredText(font, font.plainSubstrByWidth(PhoneClient.notice, W - 22), left + W / 2, top + 66, WHITE);
        }

        // home bar
        g.fill(left + 45, top + H - 7, left + W - 45, top + H - 5, 0xFFC8C4DC);
        if (page != Page.LOCK) button(left + 35, top + H - 12, 60, 12, () -> open(Page.HOME));
        if (!inHand) super.extractRenderState(g, mouseX, mouseY, delta);
    }

    private static Page pageOf(String game) {
        return switch (game) {
            case "gemgrid" -> Page.GAME;
            case "cubedash" -> Page.DASH;
            case "snake" -> Page.SNAKE;
            case "chess" -> Page.CHESS;
            case "watch" -> Page.WATCH;
            case "blockgram" -> Page.FEED;
            default -> Page.HOP;
        };
    }

    private static final int[] GRID_X = {9, 38, 68, 97};
    private static final int[] GRID_Y = {79, 110, 141};

    private record Tile(String icon, String label, Runnable action) {
    }

    private static int accent() {
        return Prefs.accentColour();
    }

    private static String timeText() {
        return LocalTime.now().format(DateTimeFormatter.ofPattern(Prefs.clock24 ? "HH:mm" : "hh:mm", Locale.ENGLISH));
    }

    private static String version() {
        return FabricLoader.getInstance().getModContainer("dragonphone")
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("dev");
    }

    private void heading(GuiGraphicsExtractor g, String text, int y) {
        g.pose().pushMatrix();
        g.pose().translate(left + W / 2f, top + y);
        g.pose().scale(1.4f, 1.4f);
        g.centeredText(font, text, 0, 0, WHITE);
        g.pose().popMatrix();
    }

    /** Wraps text to a width and returns the y below its last line. */
    private int paragraph(GuiGraphicsExtractor g, String text, int x, int y, int width, int colour) {
        for (FormattedCharSequence line : font.split(Component.literal(text), width)) {
            g.text(font, line, left + x, top + y, colour, false);
            y += 10;
        }
        return y;
    }

    private void toggle(GuiGraphicsExtractor g, int y, String label, boolean on, Runnable change) {
        small(g, left + 10, top + y, W - 20, label + ": " + (on ? "On" : "Off"), on ? accent() : SLATE, () -> {
            change.run();
            Prefs.save();
        });
    }

    /** Snowflakes drifting down and a string of lights along the top, when holiday decorations are on. */
    private void holidayDecorations(GuiGraphicsExtractor g) {
        double now = System.currentTimeMillis() / 1000.0;
        for (int i = 0; i < 30; i++) {
            double speed = 8 + (i * 7) % 11;
            double y = (now * speed + i * 37) % 230;
            double x = (i * 53) % 126 + Math.sin(now * 0.8 + i) * 3 + 2;
            int px = left + (int) x;
            int py = top + (int) y;
            if (py > top + 176) continue;
            g.fill(px, py, px + 1 + i % 2, py + 1 + i % 2, 0xCCFFFFFF);
        }
        int[] colours = {0xFFFF5A5A, 0xFFFFD23C, 0xFF5AB4FF, 0xFF6CE07A};
        for (int i = 0; i < 9; i++) {
            int x = 8 + i * 14;
            int y = 14 + (int) Math.round(Math.sin(i / 8.0 * Math.PI) * 3);
            boolean lit = ((int) (now * 2) + i) % 3 != 0;
            g.fill(left + x, top + y, left + x + 3, top + y + 4, lit ? colours[i % 4] : 0xFF404860);
        }
    }

    private void drawHome(GuiGraphicsExtractor g) {
        if (Prefs.holiday) holidayDecorations(g);
        List<Tile> tiles = new ArrayList<>();
        tiles.add(new Tile("person", "Contacts", () -> open(Page.PEOPLE)));
        tiles.add(new Tile("compass", "Maps", () -> open(Page.COMPASS)));
        tiles.add(new Tile("music", "Music", () -> open(Page.MUSIC)));
        tiles.add(new Tile("clock", "Clock", () -> open(Page.CLOCK)));
        tiles.add(new Tile("calculator", "Calculator", () -> open(Page.CALCULATOR)));
        tiles.add(new Tile("calendar", "Calendar", () -> open(Page.CALENDAR)));
        tiles.add(new Tile("notes", "Notes", () -> open(Page.NOTES)));
        tiles.add(new Tile("weather", "Weather", () -> open(Page.WEATHER)));
        tiles.add(new Tile("browser", "Browser", () -> open(Page.BROWSER)));
        tiles.add(new Tile("gear", "Settings", () -> open(Page.SETTINGS)));
        tiles.add(new Tile("about", "About", () -> open(Page.ABOUT)));
        tiles.add(new Tile("store", "App Store", () -> open(Page.STORE)));
        // games you have installed from the App Store, in the order you got them
        for (Apps.Game game : Apps.installedGames()) {
            tiles.add(new Tile(game.icon(), game.name(), () -> open(pageOf(game.id()))));
        }

        // scrolling turns the pages
        int perPage = GRID_X.length * GRID_Y.length;
        int appPages = (tiles.size() + perPage - 1) / perPage;
        scroll = Math.max(0, Math.min(scroll, appPages - 1));
        String now = LocalTime.now().format(DateTimeFormatter.ofPattern(Prefs.clock24 ? "H:mm" : "h:mm", Locale.ENGLISH));
        smooth(g, CLOCK_FONT, now, W / 2, 37, WHITE);
        smooth(g, SMALL_FONT, LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)), W / 2, 46, 0xFFE4E4EE);
        drawWidgets(g);
        for (int i = scroll * perPage; i < tiles.size() && i < (scroll + 1) * perPage; i++) {
            Tile tile = tiles.get(i);
            int slot = i % perPage;
            icon(g, tile.icon(), tile.label(), GRID_X[slot % GRID_X.length], GRID_Y[slot / GRID_X.length], tile.action());
        }
        for (int i = 0; i < appPages; i++) {
            int x = W / 2 - appPages * 4 + i * 8 + 2;
            g.fill(left + x, top + 173, left + x + 4, top + 175, i == scroll ? WHITE : 0x60FFFFFF);
            int target = i;
            button(left + x - 2, top + 171, 8, 6, () -> scroll = target);
        }

        // the dock keeps the everyday apps in reach
        switch (Prefs.style) {
            case 0 -> round(g, left + 5, top + 176, W - 10, 44, 0xB0202840);
            case 1 -> {
                round(g, left + 5, top + 176, W - 10, 44, 0x60FFFFFF);
                g.fill(left + 9, top + 177, left + W - 9, top + 178, 0x90FFFFFF);
            }
            case 2 -> {
            }
            default -> round(g, left + 12, top + 178, W - 24, 40, 0xA0101830);
        }
        icon(g, "call", "Phone", 9, 180, () -> open(Page.DIALER));
        icon(g, "msg", "Messages", 38, 180, () -> open(Page.PEOPLE));
        icon(g, "camera", "Camera", 68, 180, () -> open(Page.CAMERA));
        icon(g, "photos", "Gallery", 97, 180, () -> {
            galleryOffset = 0;
            selecting = false;
            selected.clear();
            confirmDelete = false;
            open(Page.GALLERY);
        });
        int unread = PhoneClient.UNREAD.values().stream().mapToInt(Integer::intValue).sum();
        if (unread > 0) {
            round(g, left + 53, top + 178, 11, 11, RED);
            g.centeredText(font, String.valueOf(Math.min(unread, 9)), left + 58, top + 180, WHITE);
        }
    }

    /** Smooth thin lettering for the top of the phone, in place of the blocky game font. */
    private static final FontDescription CLOCK_FONT = new FontDescription.Resource(Identifier.fromNamespaceAndPath("dragonphone", "clock"));
    private static final FontDescription SMALL_FONT = new FontDescription.Resource(Identifier.fromNamespaceAndPath("dragonphone", "smooth"));

    private static Component styled(FontDescription face, String text) {
        return Component.literal(text).withStyle(style -> style.withFont(face));
    }

    /** Centred on cx, with no drop shadow. */
    private void smooth(GuiGraphicsExtractor g, FontDescription face, String text, int cx, int y, int colour) {
        Component line = styled(face, text);
        g.text(font, line, left + cx - font.width(line) / 2, top + y, colour, false);
    }

    private void drawWidgets(GuiGraphicsExtractor g) {
        int unread = PhoneClient.UNREAD.values().stream().mapToInt(Integer::intValue).sum();
        round(g, left + 8, top + 57, W - 16, 19, 0xD0E8E8F0);
        tiny(g, "Messages", W / 2, 59, 0xFF202030);
        tiny(g, unread == 0 ? "All read" : unread + " unread", W / 2, 68, 0xFF505068);
        button(left + 8, top + 57, W - 16, 19, () -> open(Page.PEOPLE));
    }

    private String weatherName() {
        if (minecraft.level.isThundering()) return "Storm";
        return minecraft.level.isRaining() ? "Rain or snow" : "Clear";
    }

    private void appHeader(GuiGraphicsExtractor g, String name) {
        small(g, left + 6, top + 19, 18, "<", SLATE, () -> open(Page.HOME));
        g.text(font, name, left + 30, top + 23, WHITE, false);
    }

    private void drawWeather(GuiGraphicsExtractor g) {
        appHeader(g, "Weather");
        heading(g, weatherName(), 70);
        g.centeredText(font, dimensionName(), left + W / 2, top + 92, GREY);
        var pos = minecraft.player.blockPosition();
        g.centeredText(font, "Height " + pos.getY(), left + W / 2, top + 106, GREY);
    }

    private void drawCalculator(GuiGraphicsExtractor g) {
        appHeader(g, "Calculator");
        round(g, left + 8, top + 40, W - 16, 30, 0xE0141022);
        String shown = Calculator.shown();
        g.text(font, shown, left + W - 13 - font.width(shown), top + 51, WHITE, false);
        String keys = "C~%/789x456-123+0.=";
        int column = 0;
        int row = 0;
        for (char key : keys.toCharArray()) {
            // zero is twice as wide as the others
            int span = key == '0' ? 2 : 1;
            int x = left + 9 + column * 29;
            int y = top + 76 + row * 27;
            int width = span * 29 - 3;
            boolean operator = "/x-+=".indexOf(key) >= 0;
            round(g, x, y, width, 24, operator ? accent() : "C~%".indexOf(key) >= 0 ? SLATE : 0xF02A2740);
            g.centeredText(font, key == '~' ? "+/-" : String.valueOf(key), x + width / 2, y + 8, WHITE);
            button(x, y, width, 24, () -> Calculator.press(key));
            column += span;
            if (column >= 4) {
                column = 0;
                row++;
            }
        }
    }

    private void drawCalendar(GuiGraphicsExtractor g) {
        appHeader(g, "Calendar");
        g.text(font, month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)), left + 8, top + 40, WHITE, false);
        small(g, left + W - 42, top + 36, 16, "<", SLATE, () -> month = month.minusMonths(1));
        small(g, left + W - 24, top + 36, 16, ">", SLATE, () -> month = month.plusMonths(1));
        String[] names = {"S", "M", "T", "W", "T", "F", "S"};
        for (int i = 0; i < 7; i++) tiny(g, names[i], 13 + i * 17, 55, GREY);
        int first = month.atDay(1).getDayOfWeek().getValue() % 7;
        for (int n = 1; n <= month.lengthOfMonth(); n++) {
            LocalDate date = month.atDay(n);
            int cell = first + n - 1;
            int x = 6 + cell % 7 * 17;
            int y = 63 + cell / 7 * 14;
            if (date.equals(day)) round(g, left + x, top + y, 15, 13, accent());
            else if (date.equals(LocalDate.now())) round(g, left + x, top + y, 15, 13, SLATE);
            tiny(g, String.valueOf(n), x + 8, y + 3, WHITE);
            if (!Planner.events(date).isEmpty()) g.fill(left + x + 6, top + y + 10, left + x + 9, top + y + 12, 0xFFFFD25A);
            button(left + x, top + y, 15, 13, () -> {
                day = date;
                scroll = 0;
            });
        }
        g.text(font, day.format(DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)), left + 8, top + 149, GREY, false);
        entries(g, Planner.events(day), 159, 2, "Nothing planned");
    }

    private void drawNotes(GuiGraphicsExtractor g) {
        appHeader(g, "Notes");
        entries(g, Planner.notes(), 40, 8, "No notes yet");
    }

    /** A scrolling list of notes or events, each with a button to delete it. */
    private void entries(GuiGraphicsExtractor g, List<Planner.Entry> list, int from, int rows, String empty) {
        scroll = Math.max(0, Math.min(scroll, list.size() - rows));
        if (list.isEmpty()) g.centeredText(font, empty, left + W / 2, top + from + 8, GREY);
        for (int row = 0; row < rows && scroll + row < list.size(); row++) {
            Planner.Entry entry = list.get(scroll + row);
            int y = top + from + row * 20;
            round(g, left + 6, y, W - 12, 18, 0xE0141022);
            g.text(font, font.plainSubstrByWidth(entry.text(), W - 36), left + 10, y + 5, WHITE, false);
            small(g, left + W - 24, y + 1, 16, "x", SLATE, () -> Planner.remove(entry));
        }
    }

    private void drawDialer(GuiGraphicsExtractor g) {
        appHeader(g, "Phone");
        small(g, left + W - 52, top + 19, 46, "Contacts", SLATE, () -> open(Page.PEOPLE));
        heading(g, dialled.isEmpty() ? "555-...." : dialled, 44);
        String keys = "123456789<0";
        for (int i = 0; i < keys.length(); i++) {
            char key = keys.charAt(i);
            int x = left + 22 + i % 3 * 30;
            int y = top + 62 + i / 3 * 27;
            round(g, x, y, 26, 24, 0xF02A2740);
            g.centeredText(font, String.valueOf(key), x + 13, y + 8, WHITE);
            button(x, y, 26, 24, () -> dial(key));
        }
        small(g, left + 35, top + 174, 60, "Call", GREEN, this::callDialled);
        g.centeredText(font, "Yours: " + Prefs.phoneNumber(minecraft.player.getUUID()), left + W / 2, top + 198, GREY);
    }

    private void dial(char key) {
        if (key == '<') {
            if (!dialled.isEmpty()) dialled = dialled.substring(0, dialled.length() - 1);
            if (dialled.endsWith("-")) dialled = dialled.substring(0, dialled.length() - 1);
        } else if (dialled.length() < 8) {
            if (dialled.length() == 3) dialled += "-";
            dialled += key;
        }
    }

    private void callDialled() {
        for (PlayerInfo info : minecraft.getConnection().getOnlinePlayers()) {
            String name = info.getProfile().name();
            if (!name.equals(minecraft.player.getScoreboardName())
                    && Prefs.phoneNumber(info.getProfile().id()).equals(dialled)) {
                PhoneClient.send("call", name, "");
                return;
            }
        }
        PhoneClient.popup("No one has that number");
    }

    /** An app with its name under it in small letters. */
    private void icon(GuiGraphicsExtractor g, String texture, String label, int x, int y, Runnable action) {
        app(g, texture, x, y, 24, action);
        g.pose().pushMatrix();
        g.pose().translate(left + x + 12, top + y + 26);
        g.pose().scale(0.6f, 0.6f);
        g.centeredText(font, label, 0, 0, WHITE);
        g.pose().popMatrix();
    }

    /** Draws the phone small and out of the way while you keep playing. */
    void drawInHand(GuiGraphicsExtractor g, float x, float y, float scale, float tilt) {
        inHand = true;
        handX = x;
        handY = y;
        handScale = scale;
        left = 0;
        top = 0;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        // swing the phone about its middle, so it leans into a turn
        g.pose().translate(W / 2f, H / 2f);
        g.pose().rotate((float) Math.toRadians(tilt));
        g.pose().translate(-W / 2f, -H / 2f);
        drawBody(g);
        extractRenderState(g, -1, -1, 0);
        g.pose().popMatrix();
        inHand = false;
    }

    private void drawLock(GuiGraphicsExtractor g) {
        String date = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.ENGLISH));
        g.centeredText(font, date, left + W / 2, top + 38, WHITE);
        bigClock(g, timeText(), left + 29, top + 54);
        int unread = PhoneClient.UNREAD.values().stream().mapToInt(Integer::intValue).sum();
        if (unread > 0) {
            round(g, left + 14, top + 92, W - 28, 20, 0xC0141022);
            g.centeredText(font, unread + (unread == 1 ? " new message" : " new messages"), left + W / 2, top + 98, WHITE);
        }
        g.centeredText(font, inHand ? "Up arrow to use" : "Click to unlock", left + W / 2, top + H - 26, 0xFFD0D0DC);
        button(left, top, W, H, () -> open(Page.HOME));
    }

    private void drawClock(GuiGraphicsExtractor g) {
        g.centeredText(font, "Your time", left + W / 2, top + 50, GREY);
        bigClock(g, timeText(), left + 29, top + 66);
    }

    private String dimensionName() {
        String full = minecraft.level.dimension().toString();
        int colon = full.lastIndexOf(':');
        return (colon >= 0 ? full.substring(colon + 1) : full).replace("]", "").replace('_', ' ');
    }

    private void drawCompass(GuiGraphicsExtractor g) {
        var player = minecraft.player;
        var pos = player.blockPosition();
        g.text(font, "Maps", left + 10, top + 20, WHITE, false);
        small(g, left + W - 44, top + 17, 16, "^", SLATE, () -> scroll--);
        small(g, left + W - 26, top + 17, 16, "v", SLATE, () -> scroll++);

        // a dial that turns as you do: N stays pointing north
        int cx = left + W / 2;
        int cy = top + 68;
        int radius = 26;
        for (int i = 0; i < 48; i++) {
            double angle = i * Math.PI / 24;
            int x = cx + (int) Math.round(Math.sin(angle) * radius);
            int y = cy - (int) Math.round(Math.cos(angle) * radius);
            g.fill(x - 1, y - 1, x + 1, y + 1, 0x80FFFFFF);
        }
        double heading = (player.getYRot() + 180.0) % 360.0;
        String[] letters = {"N", "E", "S", "W"};
        for (int k = 0; k < 4; k++) {
            double angle = Math.toRadians(k * 90 - heading);
            int x = cx + (int) Math.round(Math.sin(angle) * (radius - 9));
            int y = cy - (int) Math.round(Math.cos(angle) * (radius - 9));
            g.centeredText(font, letters[k], x, y - 4, k == 0 ? RED : WHITE);
        }
        for (int row = 0; row < 9; row++) {
            g.fill(cx - row / 2, cy - 5 + row, cx + row / 2 + 1, cy - 4 + row, accent());
        }
        g.centeredText(font, "X " + pos.getX() + "   Y " + pos.getY() + "   Z " + pos.getZ(), left + W / 2, top + 100, WHITE);
        g.centeredText(font, dimensionName() + ", facing " + player.getDirection().getName(), left + W / 2, top + 111, GREY);
        small(g, left + 10, top + 124, W - 20, "Save this spot", accent(), () -> {
            if (!Places.add(dimensionName(), pos.getX(), pos.getY(), pos.getZ())) PhoneClient.popup("Your spot list is full");
        });

        // friends sharing their location come first, then your saved spots
        List<Places.Spot> spots = new ArrayList<>(PhoneClient.LIVE.values());
        int liveCount = spots.size();
        spots.addAll(Places.all());
        scroll = Math.max(0, Math.min(scroll, Math.max(0, spots.size() - 3)));
        if (spots.isEmpty()) g.centeredText(font, "No saved spots yet", left + W / 2, top + 160, GREY);
        for (int row = 0; row < 3 && scroll + row < spots.size(); row++) {
            Places.Spot spot = spots.get(scroll + row);
            boolean friend = scroll + row < liveCount;
            int y = top + 146 + row * 23;
            round(g, left + 8, y, W - 16, 21, friend ? 0xC02A1A4A : 0xC0141022);
            g.text(font, font.plainSubstrByWidth(friend ? spot.name() + " (live)" : spot.name(), W - 78), left + 13, y + 2, WHITE, false);
            String where;
            if (spot.dimension().equals(dimensionName())) {
                double dx = spot.x() + 0.5 - player.getX();
                double dz = spot.z() + 0.5 - player.getZ();
                where = Places.direction(dx, dz) + ", " + Places.distance(dx, dz) + " blocks";
            } else {
                where = "In " + spot.dimension();
            }
            g.text(font, font.plainSubstrByWidth(where, W - 28), left + 13, y + 11, GREY, false);
            if (!friend) {
                small(g, left + W - 28, y + 2, 16, "x", RED, () -> {
                    if (Waypoint.target() != null && Waypoint.target().name().equals(spot.name())) Waypoint.clear();
                    Places.remove(spot);
                });
            }
            boolean going = Waypoint.target() != null && Waypoint.target().name().equals(spot.name());
            small(g, left + W - (friend ? 34 : 56), y + 2, 26, going ? "Stop" : "Go", going ? SLATE : accent(), () -> {
                if (going) Waypoint.clear();
                else if (friend) Waypoint.follow(spot.name());
                else Waypoint.set(spot);
            });
        }
    }

    private void bigClock(GuiGraphicsExtractor g, String time, int x, int y) {
        String[] digits = {"111101101101111", "010110010010111", "111001111100111", "111001111001111",
                "101101111001001", "111100111001111", "111100111101111", "111001001001001",
                "111101111101111", "111101111001111"};
        for (char c : time.toCharArray()) {
            if (c == ':') {
                g.fill(x, y + 4, x + 4, y + 8, WHITE);
                g.fill(x, y + 12, x + 4, y + 16, WHITE);
                x += 8;
                continue;
            }
            String shape = digits[Character.digit(c, 10)];
            for (int i = 0; i < 15; i++) {
                if (shape.charAt(i) == '1') {
                    g.fill(x + i % 3 * 4, y + i / 3 * 4, x + i % 3 * 4 + 4, y + i / 3 * 4 + 4, WHITE);
                }
            }
            x += 16;
        }
    }

    private void app(GuiGraphicsExtractor g, String icon, int x, int y, int size, Runnable action) {
        g.pose().pushMatrix();
        g.pose().translate(left + x, top + y);
        g.pose().scale(size / 96f, size / 96f);
        g.blit(RenderPipelines.GUI_TEXTURED, art(icon), 0, 0, 0, 0, 96, 96, 96, 96);
        g.pose().popMatrix();
        button(left + x, top + y, size, size, action);
    }

    private void drawPeople(GuiGraphicsExtractor g) {
        g.text(font, "Chats", left + 10, top + 22, WHITE, false);
        String me = minecraft.player.getScoreboardName();
        // added names first come from the contact list, then anyone else online or who texted
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        names.addAll(Contacts.NAMES);
        PhoneClient.CHATS.forEach((name, chat) -> {
            if (!chat.isEmpty()) names.add(name);
        });
        for (PlayerInfo info : minecraft.getConnection().getOnlinePlayers()) {
            names.add(info.getProfile().name());
        }
        names.remove(me);
        List<String> people = new ArrayList<>(names);
        if (people.isEmpty()) {
            g.centeredText(font, "Add a friend below", left + W / 2, top + 90, GREY);
        }
        scroll = Math.max(0, Math.min(scroll, people.size() - 6));
        int y = top + 34;
        for (int i = scroll; i < people.size() && i < scroll + 6; i++) {
            String name = people.get(i);
            PlayerInfo info = minecraft.getConnection().getPlayerInfo(name);
            round(g, left + 6, y, W - 12, 24, 0xE0141022);
            face(g, name, left + 10, y + 4, 16);
            int unread = PhoneClient.UNREAD.getOrDefault(name, 0);
            int colour = unread > 0 ? 0xFFFFD25A : info != null ? WHITE : GREY;
            // shrink long names so the whole thing fits
            float fit = Math.min(1f, 36f / font.width(name));
            g.pose().pushMatrix();
            g.pose().translate(left + 29, y + 12 - 4 * fit);
            g.pose().scale(fit, fit);
            g.text(font, name, 0, 0, colour, false);
            g.pose().popMatrix();
            small(g, left + 68, y + 4, 16, "C", GREEN, () -> {
                chatWith = name;
                open(Page.CHAT);
            });
            if (info != null) {
                app(g, "call", 86, y - top + 4, 16, () -> PhoneClient.send("call", name, ""));
            } else {
                small(g, left + 104, y + 4, 16, "x", SLATE, () -> {
                    // forget the contact and its chat, so the row really goes away
                    Contacts.NAMES.removeIf(name::equalsIgnoreCase);
                    PhoneClient.CHATS.keySet().removeIf(name::equalsIgnoreCase);
                    PhoneClient.UNREAD.keySet().removeIf(name::equalsIgnoreCase);
                    Contacts.save();
                });
            }
            y += 26;
        }
    }

    private void picture(GuiGraphicsExtractor g, Identifier id, int x, int y, int w, int h) {
        g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0, 0, w, h, w, h);
    }

    private void drawPicker(GuiGraphicsExtractor g) {
        small(g, left + 6, top + 21, 16, "<", SLATE, () -> open(Page.CHAT));
        g.text(font, "Send a photo", left + 28, top + 25, WHITE, false);
        if (Pictures.RECENT.isEmpty()) {
            g.centeredText(font, "No photos yet", left + W / 2, top + 90, WHITE);
            g.centeredText(font, "Use the Camera app", left + W / 2, top + 104, GREY);
        }
        int i = 0;
        for (var entry : Pictures.RECENT.entrySet()) {
            int x = left + 9 + i % 2 * 58;
            int y = top + 46 + i / 2 * 40;
            g.fill(x, y, x + 54, y + 32, 0xC0141022);
            if (entry.getValue() != null) {
                picture(g, entry.getValue(), x + 1, y + 1, 52, 30);
                button(x, y, 54, 32, () -> {
                    Pictures.send(chatWith, entry.getKey());
                    open(Page.CHAT);
                });
            }
            i++;
        }
    }

    private boolean zoomPhoto;

    private void drawView(GuiGraphicsExtractor g) {
        Identifier sharp = viewingFile == null ? null : Pictures.big(viewingFile);
        Identifier shown = sharp != null ? sharp : viewing;
        if (zoomPhoto) {
            // the photo big, over the whole game window; tap anywhere to close
            g.fill(0, 0, width, height, 0xE6000000);
            int pw = Math.min(width - 16, (height - 40) * 16 / 9);
            int ph = pw * 9 / 16;
            int px = (width - pw) / 2;
            int py = (height - ph) / 2;
            picture(g, shown, px, py, pw, ph);
            g.centeredText(font, "Tap anywhere to close", width / 2, py + ph + 8, GREY);
            button(0, 0, width, height, () -> zoomPhoto = false);
            return;
        }
        small(g, left + 6, top + 21, 16, "<", SLATE, () -> open(viewBack));
        picture(g, shown, left + 7, top + 60, 116, 65);
        button(left + 7, top + 60, 116, 65, () -> zoomPhoto = true);
        g.centeredText(font, "Tap the photo to make it big", left + W / 2, top + 146, GREY);
        if (viewingFile != null) {
            var time = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(viewingFile.lastModified()), java.time.ZoneId.systemDefault());
            g.centeredText(font, time.format(DateTimeFormatter.ofPattern("EEE, MMM d  h:mm a", Locale.ENGLISH)), left + W / 2, top + 134, GREY);
        }
    }

    private static final int[] GEMS = {0, 0xFF5AC8FA, 0xFFFF6482, 0xFFFFC446, 0xFF78DC82, 0xFFB482FF};
    private static final int CELL = 14;
    private static final int BOARD_X = 9;
    private static final int BOARD_Y = 48;
    private static final Path BEST_FILE = FabricLoader.getInstance().getConfigDir().resolve("dragonphone_gemgrid.txt");
    private static GemGrid game;
    private static int best = -1;
    private static int held;
    private int hoverX;
    private int hoverY;

    private void gem(GuiGraphicsExtractor g, int x, int y, int size, int colour) {
        g.fill(x, y, x + size - 1, y + size - 1, colour);
        g.fill(x, y, x + size - 1, y + 1, 0x90FFFFFF);
        g.fill(x, y, x + 1, y + size - 1, 0x60FFFFFF);
        g.fill(x + 1, y + size - 2, x + size - 1, y + size - 1, 0x70000000);
        g.fill(x + size / 2 - 2, y + size / 2 - 2, x + size / 2 + 1, y + size / 2 + 1, 0x50FFFFFF);
    }

    private static void loadBest() {
        best = 0;
        try {
            if (Files.exists(BEST_FILE)) best = Integer.parseInt(Files.readString(BEST_FILE).strip());
        } catch (IOException | NumberFormatException e) {
            System.err.println("Phone Mod could not read the best score: " + e.getMessage());
        }
    }

    private void placeGem(int column, int row) {
        if (game.place(held, column, row) < 0) return;
        for (int i = 0; i < 3 && game.pieces[held] == null; i++) held = (held + 1) % 3;
        if (game.score > best) {
            best = game.score;
            try {
                Files.writeString(BEST_FILE, Integer.toString(best));
            } catch (IOException e) {
                System.err.println("Phone Mod could not save the best score: " + e.getMessage());
            }
        }
    }

    private void drawGame(GuiGraphicsExtractor g) {
        if (game == null) game = new GemGrid(new Random());
        if (best < 0) loadBest();
        screenFill(g, 20, H - 10, 0xF01A1636, 0xF00C0A1C);
        g.centeredText(font, "Score " + game.score, left + W / 2, top + 24, WHITE);
        g.centeredText(font, "Best " + best, left + W / 2, top + 35, GREY);

        for (int row = 0; row < GemGrid.SIZE; row++) {
            for (int column = 0; column < GemGrid.SIZE; column++) {
                int x = left + BOARD_X + column * CELL;
                int y = top + BOARD_Y + row * CELL;
                if (game.board[row][column] == 0) {
                    g.fill(x, y, x + CELL - 1, y + CELL - 1, 0xFF2A2650);
                } else {
                    gem(g, x, y, CELL, GEMS[game.board[row][column]]);
                }
            }
        }

        boolean over = game.over();
        String[] piece = game.pieces[held];
        // a faded copy under the mouse shows where the piece would land
        int column = Math.floorDiv(hoverX - BOARD_X, CELL);
        int row = Math.floorDiv(hoverY - BOARD_Y, CELL);
        if (piece != null && !over && column >= 0 && row >= 0 && column < GemGrid.SIZE && row < GemGrid.SIZE) {
            int atColumn = column - (piece[0].length() - 1) / 2;
            int atRow = row - (piece.length - 1) / 2;
            if (game.fits(piece, atColumn, atRow)) {
                for (int y = 0; y < piece.length; y++) {
                    for (int x = 0; x < piece[y].length(); x++) {
                        if (piece[y].charAt(x) != '#') continue;
                        int px = left + BOARD_X + (atColumn + x) * CELL;
                        int py = top + BOARD_Y + (atRow + y) * CELL;
                        g.fill(px, py, px + CELL - 1, py + CELL - 1, GEMS[game.colours[held]] & 0x90FFFFFF);
                    }
                }
                button(left + BOARD_X + column * CELL, top + BOARD_Y + row * CELL, CELL, CELL,
                        () -> placeGem(atColumn, atRow));
            }
        }

        if (over) {
            round(g, left + 18, top + 84, W - 36, 44, 0xF0141022);
            g.centeredText(font, "No more moves", left + W / 2, top + 91, WHITE);
            small(g, left + 33, top + 106, W - 66, "Play again", GREEN, () -> {
                game = new GemGrid(new Random());
                held = 0;
            });
        }

        for (int i = 0; i < 3; i++) {
            int index = i;
            int slot = left + 9 + i * 38;
            g.fill(slot, top + 168, slot + 36, top + 206, i == held ? 0xFF4A3C8C : 0xFF211D42);
            String[] shape = game.pieces[i];
            if (shape == null) continue;
            int startX = slot + 18 - shape[0].length() * 7 / 2;
            int startY = top + 187 - shape.length * 7 / 2;
            for (int y = 0; y < shape.length; y++) {
                for (int x = 0; x < shape[y].length(); x++) {
                    if (shape[y].charAt(x) == '#') gem(g, startX + x * 7, startY + y * 7, 7, GEMS[game.colours[i]]);
                }
            }
            button(slot, top + 168, 36, 38, () -> held = index);
        }
    }

    private static final int DASH_X = 5;
    private static final int DASH_Y = 46;
    private static final int DASH_W = 120;
    private static final int DASH_H = 120;
    private static final int TILE = 10;
    private static final int GROUND = 14;
    /** How many tiles to the right of the cube you can see; the cube sits this many in from the left. */
    private static final int DASH_LEAD = 3;
    private static final int[] DASH_SKY = {0xFF3A2A7A, 0xFF33256E, 0xFF2B1F61, 0xFF241956, 0xFF1D144A, 0xFF170F3D};
    private static final Path DASH_BEST_FILE = FabricLoader.getInstance().getConfigDir().resolve("dragonphone_cubedash.txt");
    private static final CubeDash dash = new CubeDash(new Random());
    private static int dashBest = -1;
    private static long dashClock;

    private static void loadDashBest() {
        dashBest = 0;
        try {
            if (Files.exists(DASH_BEST_FILE)) dashBest = Integer.parseInt(Files.readString(DASH_BEST_FILE).strip());
        } catch (IOException | NumberFormatException e) {
            System.err.println("Phone Mod could not read the Cube Dash best score: " + e.getMessage());
        }
    }

    private static void saveDashBest() {
        try {
            Files.writeString(DASH_BEST_FILE, Integer.toString(dashBest));
        } catch (IOException e) {
            System.err.println("Phone Mod could not save the Cube Dash best score: " + e.getMessage());
        }
    }

    /** A filled box that is cut off at the edge of the Cube Dash window. */
    private void dashFill(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int colour) {
        x0 = Math.max(x0, left + DASH_X);
        y0 = Math.max(y0, top + DASH_Y);
        x1 = Math.min(x1, left + DASH_X + DASH_W);
        y1 = Math.min(y1, top + DASH_Y + DASH_H);
        if (x0 < x1 && y0 < y1) g.fill(x0, y0, x1, y1, colour);
    }

    private void drawDash(GuiGraphicsExtractor g) {
        if (dashBest < 0) loadDashBest();
        if (dashMenu) {
            drawDashMenu(g);
            return;
        }
        long now = System.nanoTime();
        double seconds = Math.min(0.05, (now - dashClock) / 1e9);
        dashClock = now;
        // the game waits while the phone is lowered into your hand
        if (!inHand) dash.update(seconds);
        if (dash.state == CubeDash.State.DEAD && dash.score() > dashBest) {
            dashBest = dash.score();
            saveDashBest();
        }

        trackLevel();
        screenFill(g, 20, H - 10, 0xF01A1636, 0xF00C0A1C);
        if (dash.level >= 0) {
            g.centeredText(font, dash.percent() + "%", left + W / 2, top + 24, WHITE);
            g.centeredText(font, CubeDash.LEVELS.get(dash.level).name(), left + W / 2, top + 35, GREY);
        } else {
            g.centeredText(font, "Score " + dash.score(), left + W / 2, top + 24, WHITE);
            g.centeredText(font, "Best " + Math.max(dashBest, dash.score()), left + W / 2, top + 35, GREY);
        }

        int fx = left + DASH_X;
        int fy = top + DASH_Y;
        int ground = fy + DASH_H - GROUND;
        double camera = dash.x - DASH_LEAD;
        g.fill(fx - 1, fy - 1, fx + DASH_W + 1, fy + DASH_H + 1, 0xFF4A3C8C);

        // sky, with faint grid lines that slide by slower than the ground
        int band = (DASH_H - GROUND) / DASH_SKY.length;
        for (int i = 0; i < DASH_SKY.length; i++) {
            dashFill(g, fx, fy + i * band, fx + DASH_W, i == DASH_SKY.length - 1 ? ground : fy + (i + 1) * band, DASH_SKY[i]);
        }
        int slide = (int) Math.floorMod(Math.round(camera * TILE * 0.4), 24L);
        for (int x = fx - slide; x < fx + DASH_W; x += 24) dashFill(g, x, fy, x + 1, ground, 0x22FFFFFF);
        for (int y = ground - 24; y > fy; y -= 24) dashFill(g, fx, y, fx + DASH_W, y + 1, 0x22FFFFFF);

        // ground
        dashFill(g, fx, ground, fx + DASH_W, fy + DASH_H, 0xFF241A5C);
        int firstTile = (int) Math.floor(camera);
        for (int i = 0; i <= DASH_W / TILE + 1; i++) {
            int x = fx + (int) Math.round((firstTile + i - camera) * TILE);
            dashFill(g, x, ground + 2, x + 1, fy + DASH_H, 0xFF352A78);
        }
        dashFill(g, fx, ground, fx + DASH_W, ground + 2, 0xFF8C6CFF);

        for (CubeDash.Block block : dash.blocks) {
            if (block.x() + block.width() < camera || block.x() > camera + DASH_W / TILE + 1) continue;
            for (int cx = 0; cx < (int) block.width(); cx++) {
                for (int cy = 0; cy < (int) block.height(); cy++) {
                    int x = fx + (int) Math.round((block.x() + cx - camera) * TILE);
                    int y = ground - (cy + 1) * TILE;
                    dashFill(g, x, y, x + TILE, y + TILE, 0xFF6AD8FF);
                    dashFill(g, x + 1, y + 1, x + TILE - 1, y + TILE - 1, 0xFF181350);
                    dashFill(g, x + 3, y + 3, x + TILE - 3, y + TILE - 3, 0xFF2A2478);
                }
            }
        }

        for (CubeDash.Spike spike : dash.spikes) {
            if (spike.x() + 1 < camera || spike.x() > camera + DASH_W / TILE + 1) continue;
            int x = fx + (int) Math.round((spike.x() - camera) * TILE);
            int base = ground - (int) Math.round(spike.base() * TILE);
            for (int row = 0; row < TILE; row++) {
                int from = x + row / 2;
                int to = x + TILE - (row + 1) / 2;
                dashFill(g, from, base - row - 1, to, base - row, 0xFFFF4F6E);
                dashFill(g, from, base - row - 1, from + 1, base - row, 0xFFFFA0B4);
            }
        }

        if (dash.level >= 0) {
            // the finish line, a chequered wall
            int lineX = fx + (int) Math.round((dash.length() - camera) * TILE);
            if (lineX < fx + DASH_W) {
                for (int y = fy; y < ground; y += 5) {
                    for (int k = 0; k < 2; k++) {
                        dashFill(g, lineX + k * 5, y, lineX + k * 5 + 5, y + 5, (y / 5 + k) % 2 == 0 ? 0xFFFFFFFF : 0xFF1B1B26);
                    }
                }
            }
            // how far through the level
            g.fill(fx, fy - 4, fx + DASH_W, fy - 2, 0xFF2A2060);
            g.fill(fx, fy - 4, fx + DASH_W * dash.percent() / 100, fy - 2, 0xFF6AD8FF);
        }

        int cubeX = fx + DASH_LEAD * TILE;
        int cubeY = ground - (int) Math.round(dash.y * TILE);
        if (dash.state == CubeDash.State.DEAD) {
            // the cube bursts into pieces
            double spread = Math.min(1.0, dash.deadFor * 2.5);
            for (int i = 0; i < 8; i++) {
                double angle = i * Math.PI / 4 + 0.4;
                int px = cubeX + TILE / 2 + (int) (Math.cos(angle) * spread * 22);
                int py = cubeY - TILE / 2 + (int) (Math.sin(angle) * spread * 22) + (int) (spread * spread * 10);
                dashFill(g, px - 2, py - 2, px + 2, py + 2, i % 2 == 0 ? 0xFF45E0FF : 0xFFFFFFFF);
            }
        } else {
            g.pose().pushMatrix();
            g.pose().translate(cubeX + TILE / 2f, cubeY - TILE / 2f);
            g.pose().rotate((float) Math.toRadians(dash.rotation));
            g.fill(-5, -5, 5, 5, 0xFFFFFFFF);
            g.fill(-4, -4, 4, 4, 0xFF45E0FF);
            g.fill(-2, -2, 2, 2, 0xFF1B6A8C);
            g.fill(-3, -3, -1, 0, 0xFFFFFFFF);
            g.fill(1, -3, 3, 0, 0xFFFFFFFF);
            g.fill(-3, 2, 3, 3, 0xFFFFFFFF);
            g.pose().popMatrix();
        }

        g.text(font, "Attempt " + dash.attempts, fx + 4, fy + 4, 0x90FFFFFF, false);
        if (dash.state == CubeDash.State.WON) {
            round(g, fx + 8, fy + 26, DASH_W - 16, 38, 0xE0141022);
            g.centeredText(font, "Level complete!", left + W / 2, fy + 32, 0xFF78DC82);
            if (dash.level < CubeDash.LEVELS.size() - 1) {
                g.centeredText(font, "Next: " + CubeDash.LEVELS.get(dash.level + 1).name(), left + W / 2, fy + 44, WHITE);
            }
            if (dash.deadFor > 0.8) g.centeredText(font, "Click to go on", left + W / 2, fy + 54, GREY);
        }
        if (dash.state == CubeDash.State.READY) {
            round(g, fx + 14, fy + 30, DASH_W - 28, 28, 0xE0141022);
            g.centeredText(font, "Click or hold Space", left + W / 2, fy + 36, WHITE);
            g.centeredText(font, "to jump", left + W / 2, fy + 46, GREY);
        } else if (dash.state == CubeDash.State.DEAD) {
            round(g, fx + 14, fy + 30, DASH_W - 28, 28, 0xE0141022);
            g.centeredText(font, "Crashed at " + (dash.level >= 0 ? dash.percent() + "%" : Integer.toString(dash.score())), left + W / 2, fy + 36, WHITE);
            if (dash.deadFor > 0.35) g.centeredText(font, "Click to retry", left + W / 2, fy + 46, GREY);
        }
        g.centeredText(font, "Hold to keep jumping", left + W / 2, fy + DASH_H + 10, GREY);

        small(g, left + 4, top + 20, 30, "Menu", SLATE, () -> {
            dash.release();
            dashMenu = true;
        });
        button(left, top + 20, W, H - 34, dash::press);
    }

    private static boolean dashMenu = true;
    private static final int[] LEVEL_BEST = new int[CubeDash.LEVELS.size()];
    private static boolean levelsLoaded;
    private static final Path LEVEL_FILE = FabricLoader.getInstance().getConfigDir().resolve("dragonphone_cubedash_levels.txt");

    private static void loadLevels() {
        if (levelsLoaded) return;
        levelsLoaded = true;
        try {
            if (Files.exists(LEVEL_FILE)) {
                String[] parts = Files.readString(LEVEL_FILE).strip().split(",");
                for (int i = 0; i < Math.min(parts.length, LEVEL_BEST.length); i++) LEVEL_BEST[i] = Integer.parseInt(parts[i].strip());
            }
        } catch (IOException | NumberFormatException e) {
            System.err.println("Phone Mod could not read the Cube Dash levels: " + e.getMessage());
        }
    }

    private static void saveLevels() {
        StringBuilder text = new StringBuilder();
        for (int best : LEVEL_BEST) text.append(text.length() == 0 ? "" : ",").append(best);
        try {
            Files.writeString(LEVEL_FILE, text.toString());
        } catch (IOException e) {
            System.err.println("Phone Mod could not save the Cube Dash levels: " + e.getMessage());
        }
    }

    /** Remembers how far you got in a level. */
    private static void trackLevel() {
        loadLevels();
        if (dash.level < 0) return;
        if (dash.state != CubeDash.State.DEAD && dash.state != CubeDash.State.WON) return;
        int reached = dash.state == CubeDash.State.WON ? 100 : dash.percent();
        if (reached > LEVEL_BEST[dash.level]) {
            LEVEL_BEST[dash.level] = reached;
            saveLevels();
        }
    }

    private void drawDashMenu(GuiGraphicsExtractor g) {
        loadLevels();
        screenFill(g, 20, H - 10, 0xF01A1636, 0xF00C0A1C);
        g.text(font, "Cube Dash", left + 10, top + 22, WHITE, false);
        int y = 36;
        round(g, left + 8, top + y, W - 16, 22, 0xC0241956);
        g.text(font, "Endless", left + 14, top + y + 4, WHITE, false);
        g.text(font, "Best " + Math.max(0, dashBest), left + 14, top + y + 13, GREY, false);
        small(g, left + W - 46, top + y + 3, 34, "Play", GREEN, () -> {
            dash.startEndless();
            dashMenu = false;
        });
        y += 26;
        for (int i = 0; i < CubeDash.LEVELS.size(); i++) {
            CubeDash.Level level = CubeDash.LEVELS.get(i);
            boolean open = i == 0 || LEVEL_BEST[i - 1] >= 100;
            round(g, left + 8, top + y, W - 16, 22, open ? 0xC0141022 : 0x90141022);
            g.text(font, (i + 1) + ". " + level.name(), left + 14, top + y + 4, open ? WHITE : GREY, false);
            String note = !open ? "Locked" : LEVEL_BEST[i] >= 100 ? "Complete" : LEVEL_BEST[i] > 0 ? "Best " + LEVEL_BEST[i] + "%" : "New";
            g.text(font, note, left + 14, top + y + 13, LEVEL_BEST[i] >= 100 ? 0xFF78DC82 : GREY, false);
            if (open) {
                int index = i;
                small(g, left + W - 46, top + y + 3, 34, "Play", BLUE, () -> {
                    dash.startLevel(index);
                    dashMenu = false;
                });
            }
            y += 25;
        }
    }

    // ---- Blockgram ----

    private static Social.Post lastShown;
    private static File composeFile;
    private static boolean composeClip;
    private static final java.util.Map<File, Identifier> CLIP_THUMBS = new java.util.HashMap<>();

    private static final String[] HEART = {".##.##.", "#######", "#######", ".#####.", "..###..", "...#..."};

    private void drawHeart(GuiGraphicsExtractor g, int x, int y, int colour) {
        for (int row = 0; row < HEART.length; row++) {
            for (int column = 0; column < 7; column++) {
                if (HEART[row].charAt(column) == '#') g.fill(x + column * 2, y + row * 2, x + column * 2 + 2, y + row * 2 + 2, colour);
            }
        }
    }

    private void drawFeed(GuiGraphicsExtractor g) {
        screenFill(g, 20, H - 10, 0xF01A1636, 0xF00C0A1C);
        if (!Social.available()) {
            g.text(font, "Blockgram", left + 8, top + 23, WHITE, false);
            g.centeredText(font, "Join a server to", left + W / 2, top + 96, WHITE);
            g.centeredText(font, "use Blockgram", left + W / 2, top + 107, WHITE);
            return;
        }
        Social.showing();
        int pink = 0xFFFF5FA2;

        // the top bar: new post, the name, refresh
        disc(g, left + 15, top + 27, 8, accent());
        g.centeredText(font, "+", left + 15, top + 23, WHITE);
        button(left + 6, top + 19, 18, 16, () -> open(Page.COMPOSE));
        g.pose().pushMatrix();
        g.pose().translate(left + W / 2f, top + 22);
        g.pose().scale(1.25f, 1.25f);
        g.centeredText(font, "Blockgram", 0, 0, 0xFFFFFFFF);
        g.pose().popMatrix();
        g.fill(left + W / 2 - 30, top + 34, left + W / 2 + 30, top + 35, pink);
        small(g, left + W - 34, top + 19, 28, "Redo", SLATE, () -> {
            scroll = 0;
            Social.refresh();
        });

        // stories: the newest people to post
        List<String> people = new ArrayList<>();
        List<Integer> where = new ArrayList<>();
        for (int i = 0; i < Social.POSTS.size() && people.size() < 4; i++) {
            String author = Social.POSTS.get(i).author;
            if (!people.contains(author)) {
                people.add(author);
                where.add(i);
            }
        }
        for (int slot = 0; slot < 5; slot++) {
            int cx = left + 14 + slot * 25;
            int cy = top + 51;
            if (slot == 0) {
                disc(g, left + 14, cy, 10, 0xFF3A3560);
                String me = minecraft.player.getScoreboardName();
                face(g, me, left + 14 - 7, cy - 7, 14);
                disc(g, left + 21, cy + 7, 4, accent());
                g.centeredText(font, "+", left + 21, cy + 3, WHITE);
                tiny(g, "Yours", 14, top + 64, GREY);
                button(left + 4, cy - 10, 20, 20, () -> open(Page.COMPOSE));
                continue;
            }
            if (slot - 1 >= people.size()) continue;
            String person = people.get(slot - 1);
            int target = where.get(slot - 1);
            disc(g, cx, cy, 11, slot % 2 == 0 ? pink : accent());
            disc(g, cx, cy, 9, 0xFF0C0A1C);
            face(g, person, cx - 7, cy - 7, 14);
            tiny(g, font.plainSubstrByWidth(person, 40), cx - left, top + 64, WHITE);
            button(cx - 11, cy - 11, 22, 22, () -> scroll = target);
        }

        if (Social.POSTS.isEmpty()) {
            g.centeredText(font, "No posts yet", left + W / 2, top + 120, WHITE);
            g.centeredText(font, "Tap + to share one", left + W / 2, top + 132, GREY);
            return;
        }
        scroll = Math.max(0, Math.min(scroll, Social.POSTS.size() - 1));
        Social.Post post = Social.POSTS.get(scroll);
        if (lastShown != post) {
            if (lastShown != null) Social.stop(lastShown);
            lastShown = post;
        }
        Social.want(post);
        if (scroll + 1 < Social.POSTS.size()) Social.want(Social.POSTS.get(scroll + 1));

        // the post: who, the picture, hearts, words
        face(g, post.author, left + 7, top + 72, 11);
        g.text(font, font.plainSubstrByWidth(post.author, 70), left + 22, top + 74, WHITE, false);
        String when = Social.ago(post.time);
        g.text(font, when, left + W - 7 - font.width(when), top + 74, GREY, false);
        int ix = left + 5;
        int iy = top + 86;
        g.fill(ix - 1, iy - 1, ix + 121, iy + 69, 0xFF2A2450);
        Identifier shown = Social.shown(post);
        if (shown != null) {
            picture(g, shown, ix, iy, 120, 68);
            if (post.clip) {
                round(g, ix + 3, iy + 3, 26, 11, 0xA0000000);
                g.text(font, "Clip", ix + 7, iy + 5, WHITE, false);
            }
        } else {
            g.fill(ix, iy, ix + 120, iy + 68, 0xFF141022);
            g.centeredText(font, "Loading...", ix + 60, iy + 30, GREY);
        }
        drawHeart(g, left + 8, top + 159, post.liked ? 0xFFFF4F6E : 0xFFB8B4D0);
        g.text(font, Integer.toString(post.likes), left + 26, top + 160, WHITE, false);
        button(left + 4, top + 156, 36, 16, () -> Social.like(post));
        if (post.author.equalsIgnoreCase(minecraft.player.getScoreboardName())) {
            small(g, left + W - 46, top + 156, 40, "Delete", RED, () -> {
                Social.delete(post);
                scroll = 0;
            });
        }
        int y = top + 176;
        int lines = 0;
        String caption = post.author + " " + post.caption;
        for (FormattedCharSequence line : font.split(Component.literal(caption), W - 14)) {
            if (lines++ == 2) break;
            g.text(font, line, left + 7, y, 0xFFE8E4FF, false);
            y += 10;
        }
        // moving between posts
        small(g, left + 6, top + 198, 30, "<", SLATE, () -> scroll--);
        g.centeredText(font, (scroll + 1) + " / " + Social.POSTS.size(), left + W / 2, top + 202, GREY);
        small(g, left + W - 36, top + 198, 30, ">", SLATE, () -> scroll++);
    }

    private void drawCompose(GuiGraphicsExtractor g) {
        screenFill(g, 20, H - 10, 0xF01A1636, 0xF00C0A1C);
        g.text(font, "New post", left + 10, top + 23, WHITE, false);
        g.text(font, "Photos", left + 8, top + 40, GREY, false);
        int i = 0;
        for (var entry : Pictures.RECENT.entrySet()) {
            if (i >= 3) break;
            composeTile(g, left + 8 + i * 40, top + 51, entry.getValue(), entry.getKey(), false);
            i++;
        }
        if (i == 0) g.text(font, "No photos yet", left + 8, top + 56, GREY, false);
        g.text(font, "Videos", left + 8, top + 80, GREY, false);
        i = 0;
        for (File clip : Clips.recent(3)) {
            Identifier thumb = CLIP_THUMBS.computeIfAbsent(clip, file -> {
                try {
                    List<byte[]> frames = Clips.unpack(Files.readAllBytes(file.toPath()));
                    return frames.isEmpty() ? null : Pictures.frame(frames.get(0));
                } catch (IOException e) {
                    return null;
                }
            });
            composeTile(g, left + 8 + i * 40, top + 91, thumb, clip, true);
            i++;
        }
        if (i == 0) g.text(font, "Record one in Camera", left + 8, top + 96, GREY, false);
        g.text(font, composeFile == null ? "Pick one to share" : "Everyone with the mod", left + 8, top + 124, GREY, false);
        if (composeFile != null) g.text(font, "will see this post", left + 8, top + 134, GREY, false);
        small(g, left + 8, top + H - 52, 54, "Share", GREEN, this::share);
        small(g, left + 68, top + H - 52, 54, "Cancel", SLATE, () -> open(Page.FEED));
    }

    private void composeTile(GuiGraphicsExtractor g, int x, int y, Identifier texture, File file, boolean clip) {
        boolean chosen = file.equals(composeFile);
        g.fill(x - 1, y - 1, x + 37, y + 23, chosen ? accent() : 0xFF4A3C8C);
        g.fill(x, y, x + 36, y + 22, 0xFF141022);
        if (texture != null) picture(g, texture, x, y, 36, 22);
        button(x, y, 36, 22, () -> {
            composeFile = file;
            composeClip = clip;
        });
    }

    private void share() {
        if (composeFile == null) {
            PhoneClient.popup("Pick a photo or video first");
            return;
        }
        byte[] bytes;
        try {
            bytes = composeClip ? Files.readAllBytes(composeFile.toPath()) : Pictures.feedPhoto(composeFile);
        } catch (IOException e) {
            bytes = null;
        }
        if (bytes == null || bytes.length > 230_000) {
            PhoneClient.popup("That one is too big to post");
            return;
        }
        Social.upload(bytes, composeClip, input == null ? "" : input.getValue());
        PhoneClient.popup("Posting...");
        open(Page.FEED);
    }

    // ---- Watch ----

    /** Opens a YouTube link, or a YouTube search for what was typed, in your web browser. */
    private void watch(String typed) {
        typed = typed.strip();
        String address;
        String lower = typed.toLowerCase(Locale.ROOT);
        if (typed.isEmpty()) {
            address = "https://www.youtube.com/";
        } else if ((lower.startsWith("https://") || lower.startsWith("http://"))
                && (lower.contains("youtube.com/") || lower.contains("youtu.be/"))) {
            address = typed;
        } else {
            address = "https://www.youtube.com/results?search_query="
                    + java.net.URLEncoder.encode(typed, java.nio.charset.StandardCharsets.UTF_8);
        }
        try {
            Util.getPlatform().openUri(java.net.URI.create(address));
            PhoneClient.popup("Opening in your browser");
        } catch (IllegalArgumentException e) {
            PhoneClient.popup("That link did not work");
        }
        if (input != null) input.setValue("");
    }

    private static final int WEB_X = 5;
    private static final int WEB_Y = 38;
    private static final int WEB_W = 120;
    private static final int WEB_H = 176;

    private boolean overWeb(double x, double y) {
        return x >= left + WEB_X && x < left + WEB_X + WEB_W && y >= top + WEB_Y && y < top + WEB_Y + WEB_H;
    }

    private void drawWatch(GuiGraphicsExtractor g) {
        screenFill(g, 20, H - 10, 0xF01A1636, 0xF00C0A1C);
        if (!Web.available()) {
            g.text(font, "Watch", left + 10, top + 22, WHITE, false);
            g.text(font, "Plays in your browser", left + 10, top + 34, GREY, false);
            small(g, left + 8, top + 50, W - 16, "Open YouTube", RED, () -> watch(""));
            g.text(font, "Quick searches", left + 10, top + 74, GREY, false);
            String[] searches = {"Minecraft", "Music", "Gaming", "Funny videos", "News"};
            for (int i = 0; i < searches.length; i++) {
                String search = searches[i];
                small(g, left + 8, top + 86 + i * 20, W - 16, search, SLATE, () -> watch(search));
            }
            g.text(font, "To watch right here,", left + 10, top + H - 66, GREY, false);
            g.text(font, "install MCEF Modern", left + 10, top + H - 56, GREY, false);
            g.text(font, "Search or paste below", left + 10, top + H - 44, GREY, false);
            return;
        }
        // the real YouTube, inside the phone
        drawWeb(g, () -> watch(""));
    }

    private void drawBrowser(GuiGraphicsExtractor g) {
        screenFill(g, 20, H - 10, 0xF01A1636, 0xF00C0A1C);
        if (!Web.available()) {
            appHeader(g, "Browser");
            small(g, left + 8, top + 50, W - 16, "Open Google", accent(), () -> {
                Util.getPlatform().openUri(java.net.URI.create(Web.GOOGLE));
                PhoneClient.popup("Opening in your browser");
            });
            paragraph(g, "To browse right here, install MCEF Modern", 10, 76, W - 20, GREY);
            return;
        }
        drawWeb(g, () -> Util.getPlatform().openUri(java.net.URI.create(Web.GOOGLE)));
    }

    private boolean webPage() {
        return page == Page.WATCH || page == Page.BROWSER;
    }

    /** The buttons and the page of the browser in the phone. */
    private void drawWeb(GuiGraphicsExtractor g, Runnable outside) {
        small(g, left + 5, top + 20, 22, "<", SLATE, Web::back);
        small(g, left + 30, top + 20, 34, "Home", SLATE, () -> Web.load(Web.home));
        small(g, left + 67, top + 20, 30, "Redo", SLATE, Web::reload);
        small(g, left + 100, top + 20, 25, "Exit", RED, () -> {
            Web.close();
            open(Page.HOME);
        });
        String status = Web.status();
        g.fill(left + WEB_X, top + WEB_Y, left + WEB_X + WEB_W, top + WEB_Y + WEB_H, 0xFF0F0F14);
        if (Web.failed()) {
            g.text(font, "The browser could not", left + 9, top + 44, 0xFFFF8A9A, false);
            g.text(font, "start. The reason:", left + 9, top + 54, 0xFFFF8A9A, false);
            int y = paragraph(g, Web.error(), 9, 68, W - 18, GREY);
            small(g, left + 9, top + Math.min(y + 6, 150), W - 18, "Open in my browser", RED, outside);
            paragraph(g, "Tell the person who made this mod this message.", 9, Math.min(y + 28, 172), W - 18, GREY);
            return;
        }
        if (status != null) {
            g.centeredText(font, "Getting the browser", left + W / 2, top + 90, WHITE);
            g.centeredText(font, "ready (first time only)", left + W / 2, top + 101, GREY);
            g.centeredText(font, font.plainSubstrByWidth(status, W - 16), left + W / 2, top + 118, 0xFF78DC82);
            return;
        }
        Web.show(g, left + WEB_X, top + WEB_Y, WEB_W, WEB_H);
        if (!Web.ready()) g.centeredText(font, "Loading...", left + W / 2, top + 110, GREY);
    }

    // ---- Chess ----

    private static final String[][] SPRITES = {
            {"........", "...##...", "..####..", "...##...", "...##...", "..####..", ".######.", "........"},
            {"...##...", "..####..", ".######.", ".##.###.", "....###.", "...####.", "..#####.", ".######."},
            {"...##...", "..####..", "..#.##..", "..####..", "...##...", "..####..", "...##...", ".######."},
            {".#.##.#.", ".######.", "..####..", "..####..", "..####..", "..####..", ".######.", ".######."},
            {"#.#..#.#", ".#.##.#.", "..####..", "..####..", "...##...", "..####..", ".######.", ".######."},
            {"...##...", ".######.", "...##...", "..####..", "..####..", "...##...", "..####..", ".######."}};

    private static Chess chess = new Chess();
    /** 0 easy computer, 1 hard computer, 2 two players. */
    private static int chessMode = -1;
    private static boolean chessMenu = true;
    private static int chessSelected = -1;
    private static List<Integer> chessTargets = List.of();
    private static final java.util.ArrayDeque<Chess> CHESS_HISTORY = new java.util.ArrayDeque<>();
    private static Chess.Status chessStatus = Chess.Status.PLAYING;
    private static boolean chessFlip;
    private static volatile boolean chessThinking;
    private static volatile int chessReply = -1;
    private static int chessGame;
    private static final Random CHESS_RANDOM = new Random();

    private static void chessStart(int mode) {
        chessGame++;
        chess = new Chess();
        chessMode = mode;
        chessMenu = false;
        chessSelected = -1;
        chessTargets = List.of();
        CHESS_HISTORY.clear();
        chessStatus = Chess.Status.PLAYING;
        chessThinking = false;
        chessReply = -1;
        chessFlip = false;
    }

    private static boolean computerTurn() {
        return chessMode >= 0 && chessMode < 2 && !chess.whiteToMove;
    }

    private static void chessPlay(int move) {
        CHESS_HISTORY.push(chess.copy());
        chess.apply(move);
        chessSelected = -1;
        chessTargets = List.of();
        chessStatus = chess.status();
    }

    private static void chessTap(int square) {
        if (chessStatus != Chess.Status.PLAYING || chessThinking || computerTurn()) return;
        for (int move : chessTargets) {
            if (Chess.to(move) == square) {
                chessPlay(move);
                return;
            }
        }
        int piece = chess.board[square];
        if (piece != 0 && (piece > 0) == chess.whiteToMove) {
            chessSelected = square;
            chessTargets = chess.movesFrom(square);
        } else {
            chessSelected = -1;
            chessTargets = List.of();
        }
    }

    private static void chessUndo() {
        if (chessThinking || CHESS_HISTORY.isEmpty()) return;
        chess = CHESS_HISTORY.pop();
        // against the computer, take back its move too so it is your turn again
        if (chessMode < 2 && !chess.whiteToMove && !CHESS_HISTORY.isEmpty()) chess = CHESS_HISTORY.pop();
        chessSelected = -1;
        chessTargets = List.of();
        chessStatus = chess.status();
    }

    private void drawChessMenu(GuiGraphicsExtractor g) {
        g.text(font, "Chess", left + 10, top + 22, WHITE, false);
        String[] names = {"Easy computer", "Hard computer", "Two players"};
        String[] notes = {"You are white. It makes", "You are white. It plans", "Take turns on the same"};
        String[] more = {"quick, simple moves.", "a few moves ahead.", "phone. White first."};
        for (int i = 0; i < 3; i++) {
            int y = 40 + i * 50;
            round(g, left + 8, top + y, W - 16, 44, 0xC0141022);
            g.text(font, names[i], left + 14, top + y + 5, WHITE, false);
            g.text(font, notes[i], left + 14, top + y + 18, GREY, false);
            g.text(font, more[i], left + 14, top + y + 28, GREY, false);
            int mode = i;
            button(left + 8, top + y, W - 16, 44, () -> chessStart(mode));
        }
        if (chessMode >= 0 && chess.lastMove >= 0) {
            small(g, left + 30, top + 192, 70, "Back to game", BLUE, () -> chessMenu = false);
        }
    }

    private void drawPiece(GuiGraphicsExtractor g, int piece, int x, int y) {
        boolean white = piece > 0;
        String[] sprite = SPRITES[Math.abs(piece) - 1];
        int fill = white ? 0xFFFFFFFF : 0xFF1A1426;
        int edge = white ? 0xFF2A2140 : 0xFFD8D0F0;
        g.pose().pushMatrix();
        g.pose().translate(x + 1, y + 1);
        g.pose().scale(1.5f, 1.5f);
        float[][] offsets = {{-0.5f, 0}, {0.5f, 0}, {0, -0.5f}, {0, 0.5f}};
        for (float[] o : offsets) spriteRows(g, sprite, o[0], o[1], edge);
        spriteRows(g, sprite, 0, 0, fill);
        g.pose().popMatrix();
    }

    private static void spriteRows(GuiGraphicsExtractor g, String[] sprite, float dx, float dy, int colour) {
        g.pose().pushMatrix();
        g.pose().translate(dx, dy);
        for (int row = 0; row < 8; row++) {
            int column = 0;
            while (column < 8) {
                if (sprite[row].charAt(column) != '#') {
                    column++;
                    continue;
                }
                int start = column;
                while (column < 8 && sprite[row].charAt(column) == '#') column++;
                g.fill(start, row, column, row + 1, colour);
            }
        }
        g.pose().popMatrix();
    }

    private void drawChess(GuiGraphicsExtractor g) {
        screenFill(g, 20, H - 10, 0xF01A1636, 0xF00C0A1C);
        if (chessMenu || chessMode < 0) {
            drawChessMenu(g);
            return;
        }
        // the computer answers on its own thread so the game never freezes
        if (chessReply >= 0) {
            int reply = chessReply;
            chessReply = -1;
            chessThinking = false;
            chessPlay(reply);
        } else if (!inHand && computerTurn() && chessStatus == Chess.Status.PLAYING && !chessThinking) {
            chessThinking = true;
            int game = chessGame;
            Chess snapshot = chess.copy();
            int level = chessMode;
            java.util.concurrent.CompletableFuture.supplyAsync(() -> snapshot.bestMove(level, new Random()))
                    .thenAccept(move -> {
                        if (game == chessGame && move >= 0) chessReply = move;
                        else chessThinking = false;
                    });
        }

        String status;
        int colour = WHITE;
        switch (chessStatus) {
            case CHECKMATE -> {
                status = "Checkmate! " + (chess.whiteToMove ? "Black" : "White") + " wins";
                colour = 0xFF78DC82;
            }
            case STALEMATE -> status = "Stalemate, a draw";
            case DRAW -> status = "A draw";
            default -> {
                boolean check = chess.inCheck(chess.whiteToMove);
                String side = chess.whiteToMove ? "White" : "Black";
                if (chessThinking) status = "Thinking...";
                else if (computerTurn()) status = "Computer's move";
                else status = check ? side + " is in check!" : (chessMode == 2 ? side + " to move" : "Your move");
                if (check) colour = 0xFFFF8A9A;
            }
        }
        g.centeredText(font, status, left + W / 2, top + 24, colour);
        String mode = chessMode == 0 ? "Easy computer" : chessMode == 1 ? "Hard computer" : "Two players";
        g.centeredText(font, mode, left + W / 2, top + 35, GREY);

        int size = 14;
        int bx = left + 9;
        int by = top + 48;
        g.fill(bx - 2, by - 2, bx + size * 8 + 2, by + size * 8 + 2, 0xFF4A3C8C);
        int kingSquare = -1;
        if (chess.inCheck(chess.whiteToMove)) {
            for (int i = 0; i < 64; i++) {
                if (chess.board[i] == (chess.whiteToMove ? Chess.KING : -Chess.KING)) kingSquare = i;
            }
        }
        for (int row = 0; row < 8; row++) {
            for (int column = 0; column < 8; column++) {
                int rank = chessFlip ? row : 7 - row;
                int file = chessFlip ? 7 - column : column;
                int square = rank * 8 + file;
                int x = bx + column * size;
                int y = by + row * size;
                g.fill(x, y, x + size, y + size, (rank + file) % 2 == 0 ? 0xFF5B46A8 : 0xFFB9A9E6);
                if (chess.lastMove >= 0 && (Chess.from(chess.lastMove) == square || Chess.to(chess.lastMove) == square)) {
                    g.fill(x, y, x + size, y + size, 0x60FFE066);
                }
                if (square == kingSquare) g.fill(x, y, x + size, y + size, 0x90FF3030);
                if (square == chessSelected) g.fill(x, y, x + size, y + size, 0xA0FFD54A);
                if (chess.board[square] != 0) drawPiece(g, chess.board[square], x, y);
                for (int move : chessTargets) {
                    if (Chess.to(move) != square) continue;
                    if (chess.board[square] != 0) {
                        g.fill(x, y, x + size, y + 2, 0xE030E070);
                        g.fill(x, y + size - 2, x + size, y + size, 0xE030E070);
                        g.fill(x, y, x + 2, y + size, 0xE030E070);
                        g.fill(x + size - 2, y, x + size, y + size, 0xE030E070);
                    } else {
                        g.fill(x + 5, y + 5, x + 9, y + 9, 0xE030E070);
                    }
                }
                button(x, y, size, size, () -> chessTap(square));
            }
        }

        small(g, left + 8, top + 170, 36, "Menu", SLATE, () -> chessMenu = true);
        small(g, left + 47, top + 170, 36, "Undo", SLATE, PhoneScreen::chessUndo);
        small(g, left + 86, top + 170, 36, "Flip", SLATE, () -> chessFlip = !chessFlip);
        small(g, left + 8, top + 190, 114, "New game", BLUE, () -> chessStart(chessMode));
    }

    private static final Snake snake = new Snake(new Random());
    private static final SkyHop hop = new SkyHop(new Random());

    /** Seconds since the last frame, for the games; a long gap counts as a short one. */
    private double frameSeconds() {
        long now = System.nanoTime();
        double seconds = Math.min(0.05, (now - dashClock) / 1e9);
        dashClock = now;
        return seconds;
    }

    private void drawStore(GuiGraphicsExtractor g) {
        g.text(font, "App Store", left + 10, top + 22, WHITE, false);
        int y = 34;
        int shown = 5;
        scroll = Math.max(0, Math.min(scroll, Apps.GAMES.size() - shown));
        small(g, left + W - 52, top + 18, 20, "^", SLATE, () -> scroll--);
        small(g, left + W - 30, top + 18, 20, "v", SLATE, () -> scroll++);
        for (Apps.Game game : Apps.GAMES.subList(scroll, Math.min(Apps.GAMES.size(), scroll + shown))) {
            round(g, left + 8, top + y, W - 16, 34, 0xC0141022);
            app(g, game.icon(), 14, y + 6, 22, () -> {
            });
            g.text(font, game.name(), left + 42, top + y + 4, WHITE, false);
            if (Apps.installed(game.id())) {
                small(g, left + 42, top + y + 16, 34, "Open", BLUE, () -> open(pageOf(game.id())));
                small(g, left + 80, top + y + 16, 40, "Delete", RED, () -> Apps.remove(game.id()));
            } else {
                small(g, left + 42, top + y + 16, 34, "Get", GREEN, () -> Apps.install(game.id()));
            }
            y += 36;
        }
    }

    private void drawSnake(GuiGraphicsExtractor g) {
        double seconds = frameSeconds();
        if (!inHand) snake.update(seconds);
        if (snake.state == Snake.State.DEAD) Scores.submit("snake", snake.score);

        screenFill(g, 20, H - 10, 0xF01A1636, 0xF00C0A1C);
        g.centeredText(font, "Score " + snake.score, left + W / 2, top + 24, WHITE);
        g.centeredText(font, "Best " + Math.max(Scores.best("snake"), snake.score), left + W / 2, top + 35, GREY);

        int fx = left + DASH_X;
        int fy = top + DASH_Y;
        g.fill(fx - 1, fy - 1, fx + DASH_W + 1, fy + DASH_H + 1, 0xFF4A3C8C);
        for (int row = 0; row < Snake.SIZE; row++) {
            for (int column = 0; column < Snake.SIZE; column++) {
                int x = fx + column * TILE;
                int y = fy + row * TILE;
                dashFill(g, x, y, x + TILE, y + TILE, (row + column) % 2 == 0 ? 0xFF1D144A : 0xFF241956);
            }
        }

        int foodX = fx + snake.foodX * TILE;
        int foodY = fy + snake.foodY * TILE;
        dashFill(g, foodX + 1, foodY + 1, foodX + TILE - 1, foodY + TILE - 1, 0xFFFF4F6E);
        dashFill(g, foodX + 2, foodY + 2, foodX + 4, foodY + 4, 0xFFFFA0B4);

        List<Integer> cells = snake.cells();
        for (int i = cells.size() - 1; i >= 0; i--) {
            int x = fx + cells.get(i) % Snake.SIZE * TILE;
            int y = fy + cells.get(i) / Snake.SIZE * TILE;
            boolean head = i == 0;
            int colour = snake.state == Snake.State.DEAD ? (head ? 0xFFB0B0B8 : 0xFF70707C) : head ? 0xFF78DC82 : 0xFF2EAA5A;
            dashFill(g, x + 1, y + 1, x + TILE - 1, y + TILE - 1, colour);
            if (head) {
                dashFill(g, x + 3, y + 3, x + 5, y + 5, 0xFF141414);
                dashFill(g, x + 6, y + 3, x + 8, y + 5, 0xFF141414);
            }
        }

        if (snake.state == Snake.State.READY) {
            round(g, fx + 14, fy + 38, DASH_W - 28, 28, 0xE0141022);
            g.centeredText(font, "Tap, or use the", left + W / 2, fy + 44, WHITE);
            g.centeredText(font, "arrows, to start", left + W / 2, fy + 54, GREY);
        } else if (snake.state == Snake.State.DEAD) {
            round(g, fx + 14, fy + 38, DASH_W - 28, 28, 0xE0141022);
            g.centeredText(font, snake.won ? "You filled it!" : "Game over", left + W / 2, fy + 44, WHITE);
            if (snake.deadFor > 0.3) g.centeredText(font, "Tap to retry", left + W / 2, fy + 54, GREY);
        }

        button(fx, fy, DASH_W, DASH_H, snake::press);
        small(g, left + 53, top + 170, 24, "^", SLATE, () -> snake.turn(0, -1));
        small(g, left + 27, top + 188, 24, "<", SLATE, () -> snake.turn(-1, 0));
        small(g, left + 53, top + 188, 24, "v", SLATE, () -> snake.turn(0, 1));
        small(g, left + 79, top + 188, 24, ">", SLATE, () -> snake.turn(1, 0));
    }

    private void drawHop(GuiGraphicsExtractor g) {
        double seconds = frameSeconds();
        if (!inHand) hop.update(seconds);
        if (hop.state == SkyHop.State.DEAD) Scores.submit("skyhop", hop.score);

        screenFill(g, 20, H - 10, 0xF01A1636, 0xF00C0A1C);
        g.centeredText(font, "Score " + hop.score, left + W / 2, top + 24, WHITE);
        g.centeredText(font, "Best " + Math.max(Scores.best("skyhop"), hop.score), left + W / 2, top + 35, GREY);

        int fx = left + DASH_X;
        int fy = top + DASH_Y;
        int ground = fy + DASH_H - GROUND;
        g.fill(fx - 1, fy - 1, fx + DASH_W + 1, fy + DASH_H + 1, 0xFF4A3C8C);
        int band = (DASH_H - GROUND) / DASH_SKY.length;
        for (int i = 0; i < DASH_SKY.length; i++) {
            dashFill(g, fx, fy + i * band, fx + DASH_W, i == DASH_SKY.length - 1 ? ground : fy + (i + 1) * band, DASH_SKY[i]);
        }

        for (SkyHop.Pipe pipe : hop.pipes) {
            int x0 = fx + (int) Math.round((pipe.x - hop.scroll) * TILE);
            int x1 = x0 + (int) Math.round(SkyHop.PIPE_WIDTH * TILE);
            if (x1 < fx - 2 || x0 > fx + DASH_W + 2) continue;
            int gapTop = ground - (int) Math.round((pipe.gapY + SkyHop.GAP / 2) * TILE);
            int gapBottom = ground - (int) Math.round((pipe.gapY - SkyHop.GAP / 2) * TILE);
            dashFill(g, x0, fy, x1, gapTop, 0xFF46BE5A);
            dashFill(g, x0 - 2, gapTop - 6, x1 + 2, gapTop, 0xFF64DC6E);
            dashFill(g, x0, gapBottom, x1, ground, 0xFF46BE5A);
            dashFill(g, x0 - 2, gapBottom, x1 + 2, gapBottom + 6, 0xFF64DC6E);
            dashFill(g, x0 + 2, fy, x0 + 4, gapTop - 6, 0xFF7AE88A);
            dashFill(g, x0 + 2, gapBottom + 6, x0 + 4, ground, 0xFF7AE88A);
        }

        dashFill(g, fx, ground, fx + DASH_W, fy + DASH_H, 0xFF3B2A7A);
        int slide = (int) Math.floorMod(Math.round(hop.scroll * TILE), 20L);
        for (int x = fx - slide; x < fx + DASH_W; x += 20) dashFill(g, x, ground + 3, x + 10, ground + 5, 0xFF52409A);
        dashFill(g, fx, ground, fx + DASH_W, ground + 2, 0xFF8C6CFF);

        int birdX = fx + (int) Math.round(SkyHop.BIRD_X * TILE);
        int birdBottom = ground - (int) Math.round(hop.y * TILE);
        int birdSize = (int) Math.round(SkyHop.BIRD_SIZE * TILE);
        dashFill(g, birdX, birdBottom - birdSize, birdX + birdSize, birdBottom, 0xFFFFFFFF);
        dashFill(g, birdX + 1, birdBottom - birdSize + 1, birdX + birdSize - 1, birdBottom - 1, 0xFFFFD23C);
        dashFill(g, birdX + 5, birdBottom - birdSize + 2, birdX + 7, birdBottom - birdSize + 4, 0xFF141414);
        dashFill(g, birdX + birdSize, birdBottom - 5, birdX + birdSize + 3, birdBottom - 3, 0xFFFF8228);

        if (hop.state == SkyHop.State.READY) {
            round(g, fx + 14, fy + 18, DASH_W - 28, 28, 0xE0141022);
            g.centeredText(font, "Tap or press Space", left + W / 2, fy + 24, WHITE);
            g.centeredText(font, "to flap", left + W / 2, fy + 34, GREY);
        } else if (hop.state == SkyHop.State.DEAD) {
            round(g, fx + 14, fy + 18, DASH_W - 28, 28, 0xE0141022);
            g.centeredText(font, "Crashed! " + hop.score + " pipes", left + W / 2, fy + 24, WHITE);
            if (hop.deadFor > 0.35) g.centeredText(font, "Tap to retry", left + W / 2, fy + 34, GREY);
        }
        g.centeredText(font, "Tap to flap", left + W / 2, fy + DASH_H + 10, GREY);

        button(left, top + 20, W, H - 34, hop::press);
    }

    private void drawChat(GuiGraphicsExtractor g) {
        PhoneClient.UNREAD.remove(chatWith);
        small(g, left + 6, top + 21, 16, "<", SLATE, () -> open(Page.PEOPLE));
        face(g, chatWith, left + 26, top + 23, 12);
        g.text(font, font.plainSubstrByWidth(chatWith, 32), left + 42, top + 25, WHITE, false);
        app(g, "call", W - 26, 21, 16, () -> PhoneClient.send("call", chatWith, ""));
        boolean sharing = PhoneClient.SHARING.contains(chatWith);
        small(g, left + W - 54, top + 22, 24, sharing ? "Stop" : "Live", sharing ? RED : SLATE, () -> {
            if (sharing) {
                PhoneClient.SHARING.remove(chatWith);
                PhoneClient.send("live", chatWith, "stop");
            } else {
                PhoneClient.SHARING.clear();
                PhoneClient.SHARING.add(chatWith);
                PhoneClient.send("live", chatWith, "60");
                PhoneClient.popup("Sharing your location with " + chatWith + " for 1 hour");
            }
        });

        app(g, "photos", W - 27, H - 30, 16, () -> {
            Pictures.loadRecent();
            open(Page.PICKER);
        });

        List<PhoneClient.Message> messages = PhoneClient.chat(chatWith);
        int y = top + H - 36;
        for (int i = messages.size() - 1; i >= 0; i--) {
            PhoneClient.Message message = messages.get(i);
            if (message.picture() != null) {
                y -= 41;
                if (y < top + 40) break;
                int px = message.mine() ? left + W - 72 : left + 8;
                g.fill(px, y, px + 64, y + 38, message.mine() ? accent() : 0xF02A2442);
                picture(g, message.picture(), px + 2, y + 2, 60, 34);
                button(px, y, 64, 38, () -> {
                    viewing = message.picture();
                    viewBack = Page.CHAT;
                    viewingFile = null;
                    open(Page.VIEW);
                });
                continue;
            }
            List<FormattedCharSequence> lines = font.split(Component.literal(message.text()), 90);
            int bubble = lines.size() * 10 + 4;
            y -= bubble + 3;
            if (y < top + 40) break;
            int textWidth = lines.stream().mapToInt(line -> font.width(line)).max().orElse(0);
            int x = message.mine() ? left + W - 14 - textWidth : left + 8;
            round(g, x, y, textWidth + 6, bubble, message.mine() ? accent() : 0xF02A2442);
            for (int line = 0; line < lines.size(); line++) {
                g.text(font, lines.get(line), x + 3, y + 3 + line * 10, WHITE, false);
            }
        }
    }

    /** During a video call the screen is left empty, so the game shows through it. */
    private boolean seeThrough() {
        if (callShowing()) return PhoneClient.callState == CallState.ACTIVE;
        return page == Page.CAMERA;
    }

    private boolean showCamera = true;
    private boolean flipped;

    /** Fills the whole screen of the phone, following its rounded corners. */
    private void screenFill(GuiGraphicsExtractor g, int from, int to, int colourTop, int colourBottom) {
        for (int row = from; row < to; row++) {
            int edge = Math.min(row - 5, H - 6 - row);
            int inset = 5;
            if (edge < 15) inset += 15 - (int) Math.sqrt(225 - (15 - edge) * (15 - edge));
            float t = (float) (row - from) / Math.max(1, to - from - 1);
            int colour = 0;
            for (int shift = 0; shift < 32; shift += 8) {
                int a = colourTop >>> shift & 255;
                int b = colourBottom >>> shift & 255;
                colour |= (int) (a + (b - a) * t) << shift;
            }
            g.fill(left + inset, top + row, left + W - inset, top + row + 1, colour);
        }
    }

    /** A live 3D view of a player who is close enough to see, otherwise just their head. */
    private void person(GuiGraphicsExtractor g, String name, int x1, int y1, int x2, int y2, int size) {
        for (var other : minecraft.level.players()) {
            if (other.getScoreboardName().equalsIgnoreCase(name)) {
                float scale = inHand ? handScale : 1;
                float originX = inHand ? handX : left;
                float originY = inHand ? handY : top;
                int ax = Math.round(originX + x1 * scale);
                int ay = Math.round(originY + y1 * scale);
                int bx = Math.round(originX + x2 * scale);
                int by = Math.round(originY + y2 * scale);
                g.pose().pushMatrix();
                g.pose().identity();
                InventoryScreen.extractEntityInInventoryFollowsMouse(g, ax, ay, bx, by,
                        Math.round(size * scale), 0.0625f, (ax + bx) / 2f, (ay + by) / 2f, other);
                g.pose().popMatrix();
                return;
            }
        }
        int head = Math.min(x2 - x1, y2 - y1) * 2 / 3;
        face(g, name, left + (x1 + x2 - head) / 2, top + (y1 + y2 - head) / 2, head);
    }

    private void control(GuiGraphicsExtractor g, String texture, String label, int x, int y, int size, Runnable action) {
        app(g, texture, x, y, size, action);
        g.pose().pushMatrix();
        g.pose().translate(left + x + size / 2f, top + y + size + 3);
        g.pose().scale(0.5f, 0.5f);
        g.centeredText(font, label, 0, 0, WHITE);
        g.pose().popMatrix();
    }

    private void title(GuiGraphicsExtractor g, String text, int centre, int y, int room) {
        float scale = Math.min(1.4f, (float) room / Math.max(1, font.width(text)));
        g.pose().pushMatrix();
        g.pose().translate(left + centre, top + y);
        g.pose().scale(scale, scale);
        g.centeredText(font, text, 0, 0, WHITE);
        g.pose().popMatrix();
    }

    private boolean nearby(String name) {
        return minecraft.level.players().stream().anyMatch(p -> p.getScoreboardName().equalsIgnoreCase(name));
    }

    /** A coloured circle with the first letter of the name, shown while there is no picture of the person. */
    private void letterAvatar(GuiGraphicsExtractor g, String name, int cx, int cy, int r) {
        int[] colours = {0xFFC9806B, 0xFF6B9AC9, 0xFF8BC96B, 0xFFB06BC9, 0xFFC9B46B, 0xFF6BC9B8};
        disc(g, left + cx, top + cy, r, colours[Math.floorMod(name.toLowerCase(Locale.ROOT).hashCode(), colours.length)]);
        g.pose().pushMatrix();
        g.pose().translate(left + cx, top + cy);
        float scale = r / 6f;
        g.pose().scale(scale, scale);
        g.centeredText(font, name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT), 0, -4, WHITE);
        g.pose().popMatrix();
    }

    private void tiny(GuiGraphicsExtractor g, String text, int cx, int y, int colour) {
        g.pose().pushMatrix();
        g.pose().translate(left + cx, top + y);
        g.pose().scale(0.7f, 0.7f);
        g.centeredText(font, text, 0, 0, colour);
        g.pose().popMatrix();
    }

    private void drawCall(GuiGraphicsExtractor g) {
        String name = PhoneClient.callWith;
        int middle = left + W / 2;
        CallState state = PhoneClient.callState;
        String me = minecraft.player.getScoreboardName();
        if (state != CallState.ACTIVE) screenFill(g, 20, H - 5, 0xFF1A2236, 0xFF0D121C);

        if (state == CallState.ACTIVE) {
            // the whole screen is the live game, or your friend's camera when they have it on
            boolean theirCam = PhoneClient.remoteCam && PhoneClient.remoteFrame != null;
            if (theirCam) {
                picture(g, PhoneClient.remoteFrame, left + 6, top + 20, W - 12, H - 41);
                screenFill(g, H - 21, H - 5, 0xFF141A29, 0xFF0D121C);
            }
            long seconds = (System.currentTimeMillis() - PhoneClient.callStart) / 1000;
            round(g, left + 30, top + 21, 52, 24, 0x90000000);
            g.pose().pushMatrix();
            g.pose().translate(left + 56, top + 25);
            float fit = Math.min(1f, 48f / Math.max(1, font.width(name)));
            g.pose().scale(fit, fit);
            g.centeredText(font, name, 0, 0, WHITE);
            g.pose().popMatrix();
            g.centeredText(font, String.format("%02d:%02d", seconds / 60, seconds % 60), left + 56, top + 35, 0xFFD0D4E0);

            disc(g, left + 15, top + 33, 9, 0x90000000);
            g.centeredText(font, "<", left + 15, top + 29, WHITE);
            button(left + 6, top + 24, 18, 18, () -> {
                chatWith = name;
                open(Page.CHAT);
            });
            disc(g, left + 15, top + 55, 9, 0x90000000);
            app(g, VoiceControls.deafened() ? "speaker_off" : "speaker", 9, 49, 12, VoiceControls::toggleSpeaker);

            // the other person, small in the corner (or you, while they show their camera)
            int x1 = W - 46;
            int y1 = 24;
            g.fill(left + x1 - 1, top + y1 - 1, left + x1 + 41, top + y1 + 53, 0xFFE8EAF2);
            g.fill(left + x1, top + y1, left + x1 + 40, top + y1 + 52, 0xFF10151F);
            String shown = theirCam ? minecraft.player.getScoreboardName() : name;
            if (theirCam && !PhoneClient.camOn) {
                letterAvatar(g, shown, x1 + 20, y1 + 22, 11);
                tiny(g, "Cam off", x1 + 20, y1 + 40, GREY);
            } else if (nearby(shown)) {
                person(g, shown, x1, y1, x1 + 40, y1 + 52, 22);
            } else {
                letterAvatar(g, shown, x1 + 20, y1 + 22, 11);
                tiny(g, "Cam off", x1 + 20, y1 + 40, GREY);
            }

            boolean muted = VoiceControls.muted();
            app(g, PhoneClient.camOn ? "cam" : "cam_off", 7, 187, 26, () -> {
                if (!PhoneClient.videoPossible()) {
                    PhoneClient.popup("Video needs the Dragon Phone mod on the server");
                    return;
                }
                PhoneClient.setCamera(!PhoneClient.camOn);
            });
            app(g, "flip", 37, 187, 26, () -> {
                flipped = !flipped;
                if (flipped) Camera.callSelfie(minecraft);
                else Camera.endCallView(minecraft);
            });
            app(g, "end", 67, 187, 26, () -> PhoneClient.send("hangup", "", ""));
            app(g, muted ? "mic_off" : "mic", 97, 187, 26, VoiceControls::toggleMute);
            return;
        }

        title(g, name, W / 2, 34, W - 24);
        String status = state == CallState.DIALING ? "Calling..." : "Incoming call";
        g.centeredText(font, status, middle, top + 52, GREY);
        face(g, name, middle - 24, top + 70, 48);
        if (state == CallState.RINGING) {
            control(g, "end", "Decline", 18, 176, 30, () -> PhoneClient.send("hangup", "", ""));
            control(g, "accept_voice", "Accept", W - 48, 176, 30, () -> PhoneClient.send("answer", "", ""));
            return;
        }
        control(g, "end", "end", W / 2 - 14, 186, 28, () -> PhoneClient.send("hangup", "", ""));
    }

    /** True when the call screen is what should be showing: you can still text during a call. */
    private boolean callShowing() {
        return PhoneClient.callState != CallState.NONE
                && !(PhoneClient.callState == CallState.ACTIVE && page == Page.CHAT);
    }

    /** A wallpaper picture you can tap to choose. */
    private void wallpaperThumb(GuiGraphicsExtractor g, int index, int x, int y, int width) {
        int height = width * 690 / 390;
        if (index == Wallpaper.chosen) g.fill(x - 2, y - 2, x + width + 2, y + height + 2, WHITE);
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(width / 390f, width / 390f);
        g.blit(RenderPipelines.GUI_TEXTURED, art(Wallpaper.FILES[index]), 0, 0, 0, 0, 390, 690, 390, 690);
        g.pose().popMatrix();
        button(x, y, width, height, () -> Wallpaper.choose(index));
    }

    private void accentSwatch(GuiGraphicsExtractor g, int index, int x, int y, int size) {
        if (index == Prefs.accent) round(g, x - 2, y - 2, size + 4, size + 4, WHITE);
        round(g, x, y, size, size, Prefs.ACCENTS[index]);
        button(x, y, size, size, () -> {
            Prefs.accent = index;
            Prefs.save();
        });
    }

    /** One entry in the settings list: how tall it is and how to draw it at a height. */
    private record Row(int height, java.util.function.IntConsumer draw) {
    }

    private static final int LIST_TOP = 36;
    private static final int LIST_BOTTOM = 221;
    private static final int CARD = 0xFF1C1E26;
    private static final int VALUE = 0xFF7FA8FF;

    private void words(GuiGraphicsExtractor g, String text, int x, int y, int colour) {
        g.text(font, styled(SMALL_FONT, text), left + x, top + y, colour, false);
    }

    private void wordsRight(GuiGraphicsExtractor g, String text, int y, int colour) {
        words(g, text, W - 11 - font.width(styled(SMALL_FONT, text)), y, colour);
    }

    private Row section(GuiGraphicsExtractor g, String name) {
        return new Row(13, y -> words(g, name, 10, y + 3, 0xFF8A8C98));
    }

    private Row card(GuiGraphicsExtractor g, String name, Runnable action, java.util.function.IntConsumer end) {
        return new Row(19, y -> {
            round(g, left + 6, top + y, W - 12, 17, CARD);
            words(g, name, 11, y + 4, WHITE);
            end.accept(y);
            button(left + 6, top + y, W - 12, 17, () -> {
                action.run();
                Prefs.save();
            });
        });
    }

    private Row value(GuiGraphicsExtractor g, String name, String shown, Runnable action) {
        return card(g, name, action, y -> wordsRight(g, shown, y + 4, VALUE));
    }

    private Row link(GuiGraphicsExtractor g, String name, Runnable action) {
        return card(g, name, action, y -> wordsRight(g, ">", y + 4, 0xFF8A8C98));
    }

    private Row flip(GuiGraphicsExtractor g, String name, boolean on, Runnable action) {
        return card(g, name, action, y -> {
            round(g, left + W - 29, top + y + 4, 18, 9, on ? 0xFF22A861 : 0xFFA9ADB8);
            round(g, left + W - (on ? 19 : 28), top + y + 5, 7, 7, WHITE);
        });
    }

    private Row slider(GuiGraphicsExtractor g, String name, int now, int lowest, java.util.function.IntConsumer set) {
        java.util.function.IntConsumer to = wanted -> {
            set.accept(Math.max(lowest, Math.min(100, wanted)));
            Prefs.save();
        };
        return new Row(33, y -> {
            round(g, left + 6, top + y, W - 12, 31, CARD);
            words(g, name, 11, y + 4, WHITE);
            wordsRight(g, now + "%", y + 4, VALUE);
            round(g, left + 11, top + y + 16, 14, 11, 0xFF2C2F3A);
            words(g, "-", 16, y + 17, WHITE);
            button(left + 11, top + y + 16, 14, 11, () -> to.accept(now - 5));
            round(g, left + W - 25, top + y + 16, 14, 11, 0xFF2C2F3A);
            words(g, "+", W - 21, y + 17, WHITE);
            button(left + W - 25, top + y + 16, 14, 11, () -> to.accept(now + 5));
            int from = 30;
            int length = W - 60;
            int filled = length * (now - lowest) / (100 - lowest);
            g.fill(left + from, top + y + 20, left + from + length, top + y + 23, 0xFF2C2F3A);
            g.fill(left + from, top + y + 20, left + from + filled, top + y + 23, 0xFF2F6BFF);
            round(g, left + from + filled - 4, top + y + 17, 9, 9, WHITE);
            for (int i = 0; i < 10; i++) {
                int wanted = lowest + (100 - lowest) * (i + 1) / 10;
                button(left + from + i * length / 10, top + y + 16, length / 10, 11, () -> to.accept(wanted));
            }
        });
    }

    /** Draws as many rows as fit, starting from where you have scrolled to. */
    private void list(GuiGraphicsExtractor g, List<Row> rows) {
        int last = rows.size();
        int used = 0;
        while (last > 0 && used + rows.get(last - 1).height() <= LIST_BOTTOM - LIST_TOP) used += rows.get(--last).height();
        scroll = Math.max(0, Math.min(scroll, last));
        int y = LIST_TOP;
        for (int i = scroll; i < rows.size() && y + rows.get(i).height() <= LIST_BOTTOM; i++) {
            rows.get(i).draw().accept(y);
            y += rows.get(i).height();
        }
    }

    private void drawSettings(GuiGraphicsExtractor g) {
        screenFill(g, 20, H - 10, 0xFF0F1014, 0xFF0F1014);
        smooth(g, SMALL_FONT, "Settings", W / 2, 23, WHITE);
        List<Row> rows = new ArrayList<>();

        rows.add(section(g, "Notifications"));
        rows.add(flip(g, "Notifications", Prefs.banners, () -> Prefs.banners = !Prefs.banners));
        rows.add(flip(g, "Message notifications", Prefs.messageBanners, () -> Prefs.messageBanners = !Prefs.messageBanners));
        rows.add(flip(g, "Do not disturb", Prefs.doNotDisturb, () -> Prefs.doNotDisturb = !Prefs.doNotDisturb));
        rows.add(flip(g, "Message previews", Prefs.previews, () -> Prefs.previews = !Prefs.previews));

        rows.add(section(g, "Sound"));
        rows.add(slider(g, "Volume", Prefs.volume, 0, v -> Prefs.volume = v));
        rows.add(slider(g, "Ring volume", Prefs.ringVolume, 0, v -> Prefs.ringVolume = v));
        rows.add(value(g, "Ringtone", Prefs.RINGTONE_NAMES[Prefs.ringtone], () -> {
            Prefs.ringtone = (Prefs.ringtone + 1) % Prefs.RINGTONE_NAMES.length;
            PhoneClient.playRingtone();
        }));
        rows.add(value(g, "Microphone", VoiceControls.muted() ? "Muted" : "On", VoiceControls::toggleMute));
        rows.add(value(g, "Speaker", VoiceControls.deafened() ? "Off" : "On", VoiceControls::toggleSpeaker));
        rows.add(flip(g, "Phone sounds", PhoneClient.sounds, () -> PhoneClient.sounds = !PhoneClient.sounds));
        rows.add(flip(g, "Message sound", Prefs.messageSound, () -> Prefs.messageSound = !Prefs.messageSound));

        rows.add(section(g, "Look"));
        rows.add(value(g, "Clock", Prefs.clock24 ? "24-hour" : "AM / PM", () -> Prefs.clock24 = !Prefs.clock24));
        rows.add(value(g, "Wallpaper", (Wallpaper.chosen + 1) + " of " + Wallpaper.FILES.length,
                () -> Wallpaper.choose((Wallpaper.chosen + 1) % Wallpaper.FILES.length)));
        rows.add(value(g, "Accent color", Prefs.ACCENT_NAMES[Prefs.accent], () -> Prefs.accent = (Prefs.accent + 1) % Prefs.ACCENTS.length));
        rows.add(value(g, "Style", Prefs.STYLE_NAMES[Prefs.style], () -> Prefs.style = (Prefs.style + 1) % Prefs.STYLE_NAMES.length));
        rows.add(flip(g, "Holiday lights", Prefs.holiday, () -> Prefs.holiday = !Prefs.holiday));
        rows.add(slider(g, "Phone size", Prefs.phoneSize, 50, v -> Prefs.phoneSize = v));

        rows.add(section(g, "Controls"));
        rows.add(value(g, "Phone hand", Prefs.leftHand ? "Left" : "Right", () -> Prefs.leftHand = !Prefs.leftHand));
        rows.add(value(g, "Open key", PhoneClient.openKeyName(), () -> PhoneClient.popup("Change keys in Options, Controls")));
        rows.add(value(g, "Put away key", PhoneClient.awayKeyName(), () -> PhoneClient.popup("Change keys in Options, Controls")));

        rows.add(section(g, "Phone & Messages"));
        rows.add(value(g, "Phone number", Prefs.phoneNumber(minecraft.player.getUUID()), () -> {
        }));
        rows.add(value(g, "Who can message me", Prefs.WHO_NAMES[Prefs.whoMessages],
                () -> Prefs.whoMessages = (Prefs.whoMessages + 1) % Prefs.WHO_NAMES.length));
        rows.add(value(g, "Who can call me", Prefs.WHO_NAMES[Prefs.whoCalls],
                () -> Prefs.whoCalls = (Prefs.whoCalls + 1) % Prefs.WHO_NAMES.length));
        rows.add(flip(g, "Open on calls", PhoneClient.popOnCall, () -> PhoneClient.popOnCall = !PhoneClient.popOnCall));
        rows.add(value(g, "Blocked people", String.valueOf(Prefs.BLOCKED.size()), () -> open(Page.BLOCKED)));

        rows.add(section(g, "Other"));
        rows.add(link(g, "Fix browser", () -> {
            Web.close();
            PhoneClient.popup("Browser restarted");
        }));
        rows.add(link(g, "Open photos folder",
                () -> Util.getPlatform().openFile(new File(minecraft.gameDirectory, "screenshots"))));
        rows.add(link(g, "Run setup again", () -> {
            setupStep = 0;
            open(Page.SETUP);
        }));
        rows.add(link(g, "About", () -> open(Page.ABOUT)));
        list(g, rows);
    }

    private void drawBlocked(GuiGraphicsExtractor g) {
        screenFill(g, 20, H - 10, 0xFF0F1014, 0xFF0F1014);
        small(g, left + 6, top + 19, 18, "<", SLATE, () -> open(Page.SETTINGS));
        smooth(g, SMALL_FONT, "Blocked people", W / 2 + 6, 23, WHITE);
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        names.addAll(Prefs.BLOCKED);
        names.addAll(Contacts.NAMES);
        for (PlayerInfo info : minecraft.getConnection().getOnlinePlayers()) names.add(info.getProfile().name());
        names.remove(minecraft.player.getScoreboardName());
        List<Row> rows = new ArrayList<>();
        for (String name : names) {
            boolean blocked = Prefs.BLOCKED.contains(name);
            rows.add(value(g, name, blocked ? "Unblock" : "Block", () -> {
                if (blocked) Prefs.BLOCKED.remove(name);
                else Prefs.BLOCKED.add(name);
            }));
        }
        if (rows.isEmpty()) smooth(g, SMALL_FONT, "No one to block yet", W / 2, 60, GREY);
        list(g, rows);
    }

    private void finishSetup() {
        Prefs.setupDone = true;
        Prefs.save();
        open(Page.HOME);
    }

    private void drawSetup(GuiGraphicsExtractor g) {
        screenFill(g, 20, H - 10, 0xF01A1636, 0xF00C0A1C);
        for (int i = 0; i < 5; i++) {
            g.fill(left + W / 2 - 25 + i * 10, top + 24, left + W / 2 - 19 + i * 10, top + 27, i == setupStep ? accent() : SLATE);
        }
        if (setupStep < 4) small(g, left + W - 38, top + 19, 30, "Skip", SLATE, this::finishSetup);

        switch (setupStep) {
            case 0 -> {
                app(g, "call", 14, 56, 22, () -> {
                });
                app(g, "msg", 40, 56, 22, () -> {
                });
                app(g, "camera", 68, 56, 22, () -> {
                });
                app(g, "photos", 94, 56, 22, () -> {
                });
                heading(g, "Hello!", 96);
                paragraph(g, "Let's set up your phone. It only takes a minute.", 14, 120, W - 28, 0xFFD0D0DC);
                if (inHand) {
                    g.centeredText(font, "Press " + PhoneClient.openKeyName() + " to start", left + W / 2, top + 190, accent());
                } else {
                    small(g, left + 10, top + 190, W - 20, "Get started", accent(), () -> setupStep = 1);
                }
            }
            case 1 -> {
                heading(g, "Pick a color", 40);
                for (int i = 0; i < Prefs.ACCENTS.length; i++) accentSwatch(g, i, left + 14 + i % 4 * 26, top + 62 + i / 4 * 32, 22);
                g.centeredText(font, Prefs.ACCENT_NAMES[Prefs.accent], left + W / 2, top + 134, WHITE);
                paragraph(g, "Buttons and your messages use this color. You can change it later in Settings.", 14, 150, W - 28, GREY);
            }
            case 2 -> {
                heading(g, "Wallpaper", 40);
                for (int i = 0; i < Wallpaper.FILES.length; i++) {
                    wallpaperThumb(g, i, left + 10 + i % 3 * 39, top + (i < 3 ? 58 : 120), 32);
                }
            }
            case 3 -> {
                heading(g, "Time and sound", 40);
                toggle(g, 66, "24-hour clock", Prefs.clock24, () -> Prefs.clock24 = !Prefs.clock24);
                toggle(g, 90, "Phone sounds", PhoneClient.sounds, () -> PhoneClient.sounds = !PhoneClient.sounds);
                toggle(g, 114, "Message sound", Prefs.messageSound, () -> Prefs.messageSound = !Prefs.messageSound);
            }
            default -> {
                heading(g, "Two ways to use it", 38);
                round(g, left + 8, top + 52, W - 16, 64, 0xC0141022);
                g.text(font, "In your hand", left + 14, top + 57, accent(), false);
                paragraph(g, "Press " + PhoneClient.openKeyName() + " to take it out. It follows you as you move.", 14, 69, W - 28, WHITE);
                round(g, left + 8, top + 120, W - 16, 64, 0xC0141022);
                g.text(font, "Open", left + 14, top + 125, accent(), false);
                paragraph(g, "Press " + PhoneClient.openKeyName() + " again to tap, scroll and type. "
                        + PhoneClient.awayKeyName() + " puts it away.", 14, 137, W - 28, WHITE);
            }
        }
        if (setupStep > 0) {
            small(g, left + 10, top + 190, 50, "Back", SLATE, () -> setupStep--);
            small(g, left + 70, top + 190, 50, setupStep == 4 ? "Done" : "Next", accent(), () -> {
                if (setupStep == 4) finishSetup();
                else setupStep++;
            });
        }
    }

    private void drawMusic(GuiGraphicsExtractor g) {
        g.text(font, "Music", left + 10, top + 20, WHITE, false);
        small(g, left + W - 44, top + 17, 16, "^", SLATE, () -> scroll--);
        small(g, left + W - 26, top + 17, 16, "v", SLATE, () -> scroll++);
        int shown = 6;
        scroll = Math.max(0, Math.min(scroll, Music.count() - shown));
        int playing = Music.playing();
        for (int row = 0; row < shown; row++) {
            int index = scroll + row;
            int y = top + 38 + row * 22;
            boolean on = index == playing;
            round(g, left + 8, y, W - 16, 20, on ? accent() : 0xC0141022);
            g.text(font, Music.title(index), left + 14, y + 6, WHITE, false);
            if (on) g.text(font, "Playing", left + W - 14 - font.width("Playing"), y + 6, WHITE, false);
            button(left + 8, y, W - 16, 20, () -> {
                if (index == Music.playing()) Music.stop();
                else Music.play(index);
            });
        }
        round(g, left + 8, top + 174, W - 16, 36, 0xC0141022);
        if (playing >= 0) {
            long seconds = Music.elapsedSeconds();
            g.text(font, Music.title(playing), left + 14, top + 180, WHITE, false);
            g.text(font, String.format("%d:%02d", seconds / 60, seconds % 60), left + 14, top + 193, GREY, false);
            small(g, left + W - 54, top + 184, 40, "Stop", RED, Music::stop);
        } else {
            g.centeredText(font, "Pick a song to play", left + W / 2, top + 188, GREY);
        }
    }

    // ---- camera and gallery

    private int galleryOffset;
    private boolean selecting;
    private boolean confirmDelete;
    private final java.util.Set<File> selected = new java.util.LinkedHashSet<>();

    private static void disc(GuiGraphicsExtractor g, int cx, int cy, int r, int colour) {
        for (int dy = -r; dy <= r; dy++) {
            int half = (int) Math.round(Math.sqrt(r * r - dy * dy + r * 0.5));
            g.fill(cx - half, cy + dy, cx + half, cy + dy + 1, colour);
        }
    }

    /** The camera app: the game shows through the middle of the phone, like a real viewfinder. */
    private void drawCamera(GuiGraphicsExtractor g) {
        small(g, left + 6, top + 19, 18, "<", SLATE, () -> open(Page.HOME));
        g.text(font, "Camera", left + 28, top + 23, WHITE, false);
        int seconds = Camera.TIMERS[Camera.timerIndex];
        round(g, left + W - 36, top + 19, 30, 14, seconds == 0 ? SLATE : accent());
        g.centeredText(font, seconds == 0 ? "Timer" : seconds + "s", left + W - 21, top + 22, WHITE);
        button(left + W - 36, top + 19, 30, 14, () -> Camera.timerIndex = (Camera.timerIndex + 1) % Camera.TIMERS.length);
        round(g, left + W - 68, top + 19, 28, 14, Camera.grid ? accent() : SLATE);
        g.centeredText(font, "Grid", left + W - 54, top + 22, WHITE);
        button(left + W - 68, top + 19, 28, 14, () -> Camera.grid = !Camera.grid);

        // the window to look through
        int vx = left + 5;
        int vy = top + 37;
        int vw = W - 10;
        int vh = 112;
        if (Camera.grid) {
            for (int i = 1; i < 3; i++) {
                g.fill(vx + vw * i / 3, vy, vx + vw * i / 3 + 1, vy + vh, 0x70FFFFFF);
                g.fill(vx, vy + vh * i / 3, vx + vw, vy + vh * i / 3 + 1, 0x70FFFFFF);
            }
        }
        int base = minecraft.options.fov().get();
        String zoom = String.format(Locale.ENGLISH, "%.1fx", Camera.effectiveZoom(Camera.previewBase(base)));
        round(g, left + W / 2 - 18, vy + vh - 18, 36, 13, 0xB0000000);
        g.centeredText(font, zoom, left + W / 2, vy + vh - 15, WHITE);
        button(left + W / 2 - 18, vy + vh - 18, 36, 13, () -> {
            Camera.zoomIndex = (Camera.zoomIndex + 1) % Camera.ZOOMS.length;
            Camera.preview(minecraft);
        });

        // controls
        g.centeredText(font, "PHOTO", left + W / 2 - 22, top + 155, Camera.videoMode ? GREY : WHITE);
        g.centeredText(font, "VIDEO", left + W / 2 + 22, top + 155, Camera.videoMode ? WHITE : GREY);
        int underline = left + W / 2 + (Camera.videoMode ? 22 : -22);
        g.fill(underline - 14, top + 165, underline + 14, top + 166, accent());
        button(left + W / 2 - 40, top + 151, 36, 14, () -> Camera.videoMode = false);
        button(left + W / 2 + 4, top + 151, 36, 14, () -> Camera.videoMode = true);
        int cx = left + W / 2;
        int cy = top + 192;
        disc(g, cx, cy, 16, WHITE);
        disc(g, cx, cy, 14, 0xFF0B0B10);
        disc(g, cx, cy, 12, Camera.videoMode ? 0xFFE0344A : WHITE);
        button(cx - 16, cy - 16, 32, 32, () -> {
            Held.out = false;
            onClose();
            Camera.start(minecraft);
        });
        // newest photo, opens the gallery
        int gx = left + 14;
        g.fill(gx - 1, cy - 14, gx + 27, cy + 14, 0xFF5A5A66);
        g.fill(gx, cy - 13, gx + 26, cy + 13, 0xFF1A1A22);
        for (var entry : Pictures.RECENT.entrySet()) {
            if (entry.getValue() != null) picture(g, entry.getValue(), gx, cy - 13, 26, 26);
            break;
        }
        button(gx - 1, cy - 14, 28, 28, () -> open(Page.GALLERY));
        // flip between the back view and the selfie view
        int fx = left + W - 26;
        disc(g, fx, cy, 12, Camera.selfie ? accent() : 0xFF2A2A34);
        g.centeredText(font, "Flip", fx, cy - 4, WHITE);
        button(fx - 12, cy - 12, 24, 24, () -> {
            Camera.selfie = !Camera.selfie;
            Camera.preview(minecraft);
        });
        g.centeredText(font, Camera.videoMode ? "6 second clips" : "Saved in Gallery", left + W / 2, top + 216, GREY);
    }

    /** One line of the gallery: a day heading, or up to three photos. */
    private record GalleryRow(String heading, List<File> photos) {
    }

    private List<GalleryRow> galleryRows() {
        File[] files = new File(minecraft.gameDirectory, "screenshots").listFiles((dir, name) -> name.toLowerCase().endsWith(".png"));
        List<GalleryRow> rows = new ArrayList<>();
        if (files == null) return rows;
        java.util.Arrays.sort(files, java.util.Comparator.comparingLong(File::lastModified).reversed());
        LocalDate today = LocalDate.now();
        LocalDate day = null;
        List<File> line = new ArrayList<>();
        for (File file : files) {
            LocalDate when = java.time.Instant.ofEpochMilli(file.lastModified()).atZone(java.time.ZoneId.systemDefault()).toLocalDate();
            if (!when.equals(day)) {
                if (!line.isEmpty()) rows.add(new GalleryRow(null, line));
                line = new ArrayList<>();
                day = when;
                String name = when.equals(today) ? "Today" : when.equals(today.minusDays(1)) ? "Yesterday"
                        : when.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH));
                rows.add(new GalleryRow(name, List.of()));
            }
            line.add(file);
            if (line.size() == 3) {
                rows.add(new GalleryRow(null, line));
                line = new ArrayList<>();
            }
        }
        if (!line.isEmpty()) rows.add(new GalleryRow(null, line));
        return rows;
    }

    private void drawGallery(GuiGraphicsExtractor g) {
        small(g, left + 6, top + 17, 18, "<", SLATE, () -> open(Page.HOME));
        g.text(font, "Gallery", left + 30, top + 21, WHITE, false);
        small(g, left + W - 44, top + 17, 16, "^", SLATE, () -> galleryOffset = Math.max(0, galleryOffset - 2));
        small(g, left + W - 26, top + 17, 16, "v", SLATE, () -> galleryOffset += 2);

        List<GalleryRow> rows = galleryRows();
        galleryOffset = Math.max(0, Math.min(galleryOffset, Math.max(0, rows.size() - 1)));
        if (rows.isEmpty()) {
            g.centeredText(font, "No photos yet", left + W / 2, top + 90, WHITE);
            g.centeredText(font, "Use the Camera app", left + W / 2, top + 104, GREY);
        }
        int y = top + 40;
        for (int i = galleryOffset; i < rows.size() && y < top + 166; i++) {
            GalleryRow row = rows.get(i);
            if (row.heading() != null) {
                g.text(font, row.heading(), left + 8, y + 2, 0xFFD0D0DC, false);
                y += 13;
                continue;
            }
            for (int c = 0; c < row.photos().size(); c++) {
                File file = row.photos().get(c);
                int x = left + 5 + c * 41;
                g.fill(x, y, x + 38, y + 23, selected.contains(file) ? accent() : 0xC0141022);
                Identifier thumb = Pictures.thumb(file);
                if (thumb != null) picture(g, thumb, x + 1, y + 1, 36, 21);
                if (selected.contains(file)) g.fill(x + 28, y + 2, x + 36, y + 10, WHITE);
                button(x, y, 38, 23, () -> {
                    if (selecting) {
                        if (!selected.remove(file)) selected.add(file);
                        confirmDelete = false;
                    } else {
                        viewing = Pictures.thumb(file);
                        viewingFile = file;
                        viewBack = Page.GALLERY;
                        if (viewing != null) open(Page.VIEW);
                    }
                });
            }
            y += 26;
        }

        if (!selecting) {
            small(g, left + 6, top + 186, 38, "Select", SLATE, () -> selecting = true);
            small(g, left + 48, top + 186, 76, "Open folder", SLATE,
                    () -> Util.getPlatform().openFile(new File(minecraft.gameDirectory, "screenshots")));
        } else {
            small(g, left + 6, top + 186, 38, "Done", SLATE, () -> {
                selecting = false;
                selected.clear();
                confirmDelete = false;
            });
            String label = confirmDelete ? "Sure? Delete " + selected.size() : "Delete " + selected.size();
            small(g, left + 48, top + 186, 76, label, confirmDelete ? RED : SLATE, () -> {
                if (selected.isEmpty()) return;
                if (!confirmDelete) {
                    confirmDelete = true;
                    return;
                }
                for (File file : selected) {
                    if (file.delete()) Pictures.forget(file);
                }
                selected.clear();
                confirmDelete = false;
            });
        }
    }

    private void drawAbout(GuiGraphicsExtractor g) {
        small(g, left + 6, top + 17, 18, "<", SLATE, () -> open(Page.SETTINGS));
        app(g, "call", W / 2 - 24, 46, 48, () -> {
        });
        heading(g, "Dragon Phone", 112);
        g.centeredText(font, "Version " + version(), left + W / 2, top + 128, GREY);
        g.centeredText(font, "Your number: " + Prefs.phoneNumber(minecraft.player.getUUID()), left + W / 2, top + 140, WHITE);
        paragraph(g, "Message and call your friends, play games and listen to music.", 14, 156, W - 28, GREY);
        small(g, left + 10, top + 190, W - 20, "Replay introduction", accent(), () -> {
            setupStep = 0;
            open(Page.SETUP);
        });
    }

    /** A player's head. Offline players are looked up by name. */
    private void face(GuiGraphicsExtractor g, String name, int x, int y, int size) {
        PlayerInfo info = minecraft.getConnection().getPlayerInfo(name);
        PlayerFaceExtractor.extractRenderState(g, info != null ? info.getSkin()
                : minecraft.playerSkinRenderCache().getOrDefault(ResolvableProfile.createUnresolved(name)).playerSkin(), x, y, size);
    }

    private void small(GuiGraphicsExtractor g, int x, int y, int w, String label, int colour, Runnable action) {
        round(g, x, y, w, 16, colour);
        g.centeredText(font, label, x + w / 2, y + 4, WHITE);
        button(x, y, w, 16, action);
    }

    private void button(int x, int y, int w, int h, Runnable action) {
        buttons.add(new Button(x, y, w, h, action));
    }

    private static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int colour) {
        g.fill(x + 2, y, x + w - 2, y + 1, colour);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, colour);
        g.fill(x, y + 2, x + w, y + h - 2, colour);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, colour);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, colour);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (webPage() && Web.ready()) {
            boolean inside = overWeb(event.x(), event.y());
            Web.focus(inside);
            if (inside) {
                Web.click(event, doubleClick, (int) (event.x() - left - WEB_X), (int) (event.y() - top - WEB_Y));
                return true;
            }
        }
        if (event.button() == 0) {
            CallState before = PhoneClient.callState;
            for (Button b : List.copyOf(buttons)) {
                if (event.x() >= b.x && event.x() < b.x + b.w && event.y() >= b.y && event.y() < b.y + b.h) {
                    setFocused(null);
                    b.action.run();
                    if (before != PhoneClient.callState) rebuildWidgets();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (webPage() && Web.ready()) {
            Web.release(event, (int) (event.x() - left - WEB_X), (int) (event.y() - top - WEB_Y));
        }
        if (event.button() == 0) dash.release();
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (webPage() && Web.ready() && overWeb(x, y)) {
            Web.scroll((int) (x - left - WEB_X), (int) (y - top - WEB_Y), vertical);
            return true;
        }
        scroll -= (int) Math.signum(vertical);
        return true;
    }

    @Override
    public void mouseMoved(double x, double y) {
        if (webPage() && Web.ready()) Web.move((int) (x - left - WEB_X), (int) (y - top - WEB_Y));
        super.mouseMoved(x, y);
    }

    @Override
    public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
        if (webPage() && Web.focused()) {
            Web.type(event);
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (webPage() && Web.focused() && event.key() != GLFW.GLFW_KEY_ESCAPE) {
            Web.keyUp(event);
            return true;
        }
        if (event.key() == GLFW.GLFW_KEY_SPACE) dash.release();
        return super.keyReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (webPage() && Web.focused() && event.key() != GLFW.GLFW_KEY_ESCAPE) {
            Web.keyDown(event);
            return true;
        }
        if (page == Page.DASH && !dashMenu && event.key() == GLFW.GLFW_KEY_SPACE) {
            dash.press();
            return true;
        }
        if (page == Page.HOP && event.key() == GLFW.GLFW_KEY_SPACE) {
            hop.press();
            return true;
        }
        if (page == Page.SNAKE) {
            int key = event.key();
            if (key == GLFW.GLFW_KEY_SPACE) {
                snake.press();
                return true;
            }
            // up and down arrows still lower and put away the phone, so W and S steer up and down
            if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_A) {
                snake.turn(-1, 0);
                return true;
            }
            if (key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_D) {
                snake.turn(1, 0);
                return true;
            }
            if (key == GLFW.GLFW_KEY_W) {
                snake.turn(0, -1);
                return true;
            }
            if (key == GLFW.GLFW_KEY_S) {
                snake.turn(0, 1);
                return true;
            }
        }
        // up lowers it back into your hand, down puts it away
        if (event.key() == GLFW.GLFW_KEY_UP || event.key() == GLFW.GLFW_KEY_DOWN) {
            if (event.key() == GLFW.GLFW_KEY_DOWN) Held.out = false;
            onClose();
            return true;
        }
        if (input != null && input.isFocused()
                && (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER)) {
            String typed = input.getValue().strip();
            if (page == Page.NOTES && !typed.isEmpty()) {
                Planner.addNote(typed);
                input.setValue("");
            } else if (page == Page.CALENDAR && !typed.isEmpty()) {
                Planner.addEvent(day, typed);
                input.setValue("");
            } else if (page == Page.CHAT && !typed.isEmpty()) {
                PhoneClient.send("msg", chatWith, typed);
                input.setValue("");
            } else if (page == Page.WATCH) {
                watch(typed);
            } else if (page == Page.PEOPLE && Contacts.valid(typed)) {
                Contacts.NAMES.add(typed);
                Contacts.save();
                input.setValue("");
            }
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void tick() {
        // hide the typing box while a call is on screen, bring it back after
        if (wantsInput() != (input != null)) rebuildWidgets();
    }
}
