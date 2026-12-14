package dev.dragonphone;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Sky Hop: tap to flap, fly through the gaps. Everything is in tiles with y going up from the ground.
 */
public final class SkyHop {
    public enum State {READY, PLAYING, DEAD}

    /** A pair of pipes: solid above and below a gap centred on gapY. */
    public static final class Pipe {
        public final double x;
        public final double gapY;
        boolean passed;

        Pipe(double x, double gapY) {
            this.x = x;
            this.gapY = gapY;
        }
    }

    /** How tall the sky is. */
    public static final double HEIGHT = 10.6;
    public static final double BIRD_X = 3.0;
    public static final double BIRD_SIZE = 0.8;
    public static final double GAP = 3.6;
    public static final double PIPE_WIDTH = 1.4;
    private static final double GRAVITY = 34.0;
    private static final double FLAP = 9.5;
    private static final double FALL_LIMIT = 14.0;
    private static final double SPACING = 6.5;
    private static final double MAX_SHIFT = 3.2;
    private static final double STEP = 1.0 / 120.0;

    public final List<Pipe> pipes = new ArrayList<>();
    public State state = State.READY;
    /** How far the world has scrolled. */
    public double scroll;
    /** Bottom of the bird above the ground. */
    public double y;
    public double vy;
    public int score;
    public double deadFor;
    private double nextPipe;
    private double lastGap;
    private final Random random;

    public SkyHop(Random random) {
        this.random = random;
        reset();
    }

    public double speed() {
        return 4.2 + Math.min(1.2, score * 0.04);
    }

    public void reset() {
        pipes.clear();
        state = State.READY;
        scroll = 0;
        y = HEIGHT / 2;
        vy = 0;
        score = 0;
        deadFor = 0;
        nextPipe = 14;
        lastGap = -1;
        generate();
    }

    /** A tap: start, flap, or try again. */
    public void press() {
        switch (state) {
            case READY -> {
                state = State.PLAYING;
                vy = FLAP;
            }
            case PLAYING -> vy = FLAP;
            case DEAD -> {
                if (deadFor > 0.35) {
                    reset();
                    state = State.PLAYING;
                    vy = FLAP;
                }
            }
        }
    }

    public void update(double seconds) {
        if (state == State.DEAD) deadFor += seconds;
        if (state != State.PLAYING) return;
        int steps = (int) Math.ceil(seconds / STEP);
        double h = seconds / Math.max(1, steps);
        for (int i = 0; i < steps && state == State.PLAYING; i++) step(h);
        generate();
        pipes.removeIf(p -> p.x + PIPE_WIDTH < scroll - 2);
    }

    private void step(double h) {
        scroll += speed() * h;
        vy = Math.max(-FALL_LIMIT, vy - GRAVITY * h);
        y += vy * h;
        if (y + BIRD_SIZE > HEIGHT) {
            y = HEIGHT - BIRD_SIZE;
            vy = Math.min(vy, 0);
        }
        if (y <= 0) {
            y = 0;
            die();
            return;
        }
        double left = scroll + BIRD_X;
        double right = left + BIRD_SIZE;
        for (Pipe p : pipes) {
            if (right > p.x && left < p.x + PIPE_WIDTH) {
                if (y < p.gapY - GAP / 2 || y + BIRD_SIZE > p.gapY + GAP / 2) {
                    die();
                    return;
                }
            } else if (!p.passed && left > p.x + PIPE_WIDTH) {
                p.passed = true;
                score++;
            }
        }
    }

    private void die() {
        state = State.DEAD;
        deadFor = 0;
    }

    private void generate() {
        while (nextPipe < scroll + 20) {
            double low = GAP / 2 + 0.8;
            double high = HEIGHT - GAP / 2 - 0.8;
            // each gap is only so far above or below the last one, so there is always time to get there
            double centre = lastGap < 0 ? (low + high) / 2 : lastGap + (random.nextDouble() * 2 - 1) * MAX_SHIFT;
            centre = Math.max(low, Math.min(high, centre));
            lastGap = centre;
            pipes.add(new Pipe(nextPipe, centre));
            nextPipe += SPACING;
        }
    }
}
