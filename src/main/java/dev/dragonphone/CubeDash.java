package dev.dragonphone;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Cube Dash: a cube slides along on its own, hold to jump over spikes and on top of blocks.
 * Everything is measured in tiles, with y going up from the ground.
 */
public final class CubeDash {
    public enum State {READY, PLAYING, DEAD, WON}

    /** One of the set levels: how long it is, how fast, how hard the patterns get. */
    public record Level(String name, int length, double speed, int kinds, long seed) {
    }

    public static final List<Level> LEVELS = List.of(
            new Level("First Steps", 70, 6.5, 2, 11),
            new Level("Spike Valley", 100, 7.0, 3, 22),
            new Level("Block Party", 130, 7.5, 5, 33),
            new Level("Skyline", 160, 8.0, 6, 44),
            new Level("Neon Rush", 200, 8.8, 8, 55),
            new Level("Dragon Run", 260, 9.6, 8, 66));

    /** A solid block that can be landed on but kills from the side. */
    public record Block(double x, double width, double height) {
    }

    /** A spike standing on the ground, or on top of a block when base is above zero. */
    public record Spike(double x, double base) {
    }

    public static final double GRAVITY = 28.0;
    public static final double JUMP = 10.7;
    /** How far in from the cube's edges something has to reach to hurt it. */
    private static final double INSET = 0.15;
    private static final double SIZE = 1.0;
    private static final double STEP = 1.0 / 120.0;

    public final List<Block> blocks = new ArrayList<>();
    public final List<Spike> spikes = new ArrayList<>();
    public State state = State.READY;
    /** Left edge of the cube along the level. */
    public double x;
    /** Bottom of the cube above the ground. */
    public double y;
    /** Degrees the cube has turned. */
    public double rotation;
    public double deadFor;
    public int attempts = 1;
    private double vy;
    private boolean onGround = true;
    private boolean held;
    private double nextPattern;
    private Random random;
    private final Random endless;
    /** The level being played, or -1 for the endless run. */
    public int level = -1;

    public CubeDash(Random random) {
        this.endless = random;
        this.random = random;
        reset();
    }

    public void startLevel(int index) {
        level = index;
        attempts = 1;
        reset();
    }

    public void startEndless() {
        level = -1;
        attempts = 1;
        reset();
    }

    /** How far through the level, 0 to 100. */
    public int percent() {
        if (level < 0) return 0;
        return (int) Math.min(100, x * 100 / LEVELS.get(level).length());
    }

    public double length() {
        return level < 0 ? 0 : LEVELS.get(level).length();
    }

    public int score() {
        return (int) x;
    }

    public double speed() {
        if (level >= 0) return LEVELS.get(level).speed();
        return 6.5 + Math.min(3.0, x / 120.0);
    }

    private void reset() {
        random = level >= 0 ? new Random(LEVELS.get(level).seed()) : endless;
        blocks.clear();
        spikes.clear();
        state = State.READY;
        x = 0;
        y = 0;
        vy = 0;
        rotation = 0;
        deadFor = 0;
        onGround = true;
        nextPattern = 16;
        generate();
    }

    /** The button went down: start, jump, or try again. */
    public void press() {
        held = true;
        if (state == State.READY) {
            state = State.PLAYING;
        } else if (state == State.WON && deadFor > 0.8) {
            // on to the next level, or play the last one again
            level = Math.min(level + 1, LEVELS.size() - 1);
            attempts = 1;
            reset();
        } else if (state == State.DEAD && deadFor > 0.35) {
            attempts++;
            reset();
            state = State.PLAYING;
        }
    }

    public void release() {
        held = false;
    }

    public void update(double seconds) {
        if (state == State.DEAD || state == State.WON) deadFor += seconds;
        if (state != State.PLAYING) return;
        int steps = (int) Math.ceil(seconds / STEP);
        double h = seconds / Math.max(1, steps);
        for (int i = 0; i < steps && state == State.PLAYING; i++) step(h);
        if (level >= 0 && state == State.PLAYING && x >= length()) {
            state = State.WON;
            deadFor = 0;
            held = false;
        }
        generate();
        blocks.removeIf(b -> b.x + b.width < x - 8);
        spikes.removeIf(s -> s.x + 1 < x - 8);
    }

    private void step(double h) {
        double before = y;
        vy -= GRAVITY * h;
        y += vy * h;
        x += speed() * h;
        onGround = false;
        if (y <= 0) {
            y = 0;
            vy = 0;
            onGround = true;
        }
        double left = x + INSET;
        double right = x + SIZE - INSET;
        for (Block b : blocks) {
            if (right <= b.x || left >= b.x + b.width) continue;
            if (vy <= 0 && before >= b.height - 0.01) {
                y = b.height;
                vy = 0;
                onGround = true;
            } else if (y < b.height - 0.01) {
                die();
                return;
            }
        }
        double top = y + 0.8;
        for (Spike s : spikes) {
            if (right > s.x + 0.25 && left < s.x + 0.75 && top > s.base && y < s.base + 0.55) {
                die();
                return;
            }
        }
        if (onGround) {
            rotation = Math.round(rotation / 90.0) * 90.0;
            // holding the button keeps jumping, so a run of spikes is one long press
            if (held) {
                vy = JUMP;
                onGround = false;
            }
        } else {
            rotation += 410 * h;
        }
    }

    private void die() {
        state = State.DEAD;
        deadFor = 0;
    }

    private void generate() {
        while (nextPattern < x + 24) {
            double at = nextPattern;
            // a level stops making obstacles a little before the finish line
            if (level >= 0 && at > length() - 8) return;
            int kinds = level >= 0 ? LEVELS.get(level).kinds() : x < 30 ? 2 : x < 80 ? 4 : x < 150 ? 6 : 8;
            double width;
            switch (pick(kinds)) {
                case 0 -> {
                    spikes.add(new Spike(at, 0));
                    width = 1;
                }
                case 1 -> {
                    blocks.add(new Block(at, 1, 1));
                    width = 1;
                }
                case 2 -> {
                    spikes.add(new Spike(at, 0));
                    spikes.add(new Spike(at + 1, 0));
                    width = 2;
                }
                case 3 -> {
                    spikes.add(new Spike(at, 0));
                    spikes.add(new Spike(at + 6, 0));
                    width = 7;
                }
                case 4 -> {
                    blocks.add(new Block(at, 2, 1));
                    spikes.add(new Spike(at + 4, 0));
                    width = 5;
                }
                case 5 -> {
                    spikes.add(new Spike(at, 0));
                    spikes.add(new Spike(at + 1, 0));
                    spikes.add(new Spike(at + 2, 0));
                    width = 3;
                }
                case 6 -> {
                    blocks.add(new Block(at, 3, 1));
                    blocks.add(new Block(at + 3, 2, 2));
                    width = 5;
                }
                default -> {
                    blocks.add(new Block(at, 4, 1));
                    spikes.add(new Spike(at + 3, 1));
                    width = 4;
                }
            }
            // room to land and line up the next jump, more of it the faster it goes
            nextPattern = at + width + 0.75 * speed() + 1.5 + random.nextDouble() * 2.5;
        }
    }

    private int pick(int kinds) {
        return random.nextInt(kinds);
    }
}
