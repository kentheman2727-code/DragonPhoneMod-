package dev.dragonphone;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;

/** Snake on a small square board: eat to grow, hit a wall or yourself and it is over. */
public final class Snake {
    public enum State {READY, PLAYING, DEAD}

    public static final int SIZE = 12;

    public State state = State.READY;
    public int score;
    public int foodX;
    public int foodY;
    public double deadFor;
    /** True if the snake filled the whole board. */
    public boolean won;
    /** The snake's cells as x + y * SIZE, head first. */
    private final Deque<Integer> body = new ArrayDeque<>();
    private final Deque<int[]> turns = new ArrayDeque<>();
    private int dx;
    private int dy;
    private double clock;
    private final Random random;

    public Snake(Random random) {
        this.random = random;
        reset();
    }

    public void reset() {
        body.clear();
        turns.clear();
        int y = SIZE / 2;
        body.addLast(5 + y * SIZE);
        body.addLast(4 + y * SIZE);
        body.addLast(3 + y * SIZE);
        dx = 1;
        dy = 0;
        score = 0;
        clock = 0;
        deadFor = 0;
        won = false;
        state = State.READY;
        placeFood();
    }

    /** The snake's cells, head first. */
    public List<Integer> cells() {
        return new ArrayList<>(body);
    }

    public int length() {
        return body.size();
    }

    public double interval() {
        return Math.max(0.07, 0.17 - 0.004 * score);
    }

    /** Tap on the screen: start, or try again. */
    public void press() {
        if (state == State.READY) {
            state = State.PLAYING;
        } else if (state == State.DEAD && deadFor > 0.3) {
            reset();
            state = State.PLAYING;
        }
    }

    /** Steer. The first turn also starts the game. A turn straight back on yourself is ignored. */
    public void turn(int toX, int toY) {
        if (state == State.DEAD) return;
        int[] last = turns.isEmpty() ? new int[]{dx, dy} : turns.peekLast();
        if (toX == last[0] && toY == last[1]) {
            if (state == State.READY) state = State.PLAYING;
            return;
        }
        if (toX == -last[0] && toY == -last[1]) return;
        if (turns.size() < 2) turns.addLast(new int[]{toX, toY});
        if (state == State.READY) state = State.PLAYING;
    }

    public void update(double seconds) {
        if (state == State.DEAD) deadFor += seconds;
        if (state != State.PLAYING) return;
        clock += seconds;
        while (clock >= interval() && state == State.PLAYING) {
            clock -= interval();
            step();
        }
    }

    private void step() {
        if (!turns.isEmpty()) {
            int[] next = turns.pollFirst();
            dx = next[0];
            dy = next[1];
        }
        int head = body.peekFirst();
        int x = head % SIZE + dx;
        int y = head / SIZE + dy;
        if (x < 0 || y < 0 || x >= SIZE || y >= SIZE) {
            die();
            return;
        }
        int cell = x + y * SIZE;
        boolean eats = x == foodX && y == foodY;
        // the tail moves out of the way this step unless we are growing
        int tail = body.peekLast();
        if (body.contains(cell) && (eats || cell != tail)) {
            die();
            return;
        }
        body.addFirst(cell);
        if (eats) {
            score++;
            if (body.size() == SIZE * SIZE) {
                won = true;
                die();
                return;
            }
            placeFood();
        } else {
            body.removeLast();
        }
    }

    private void die() {
        state = State.DEAD;
        deadFor = 0;
    }

    private void placeFood() {
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < SIZE * SIZE; i++) {
            if (!body.contains(i)) free.add(i);
        }
        if (free.isEmpty()) return;
        int cell = free.get(random.nextInt(free.size()));
        foodX = cell % SIZE;
        foodY = cell / SIZE;
    }
}
