package dev.dragonphone;

import java.util.Random;

/** The Gem Grid puzzle: fit pieces on an 8 by 8 board; full rows and columns clear. */
public final class GemGrid {
    public static final int SIZE = 8;
    private static final String[] SHAPES = {
            "#", "##", "#|#", "###", "#|#|#", "####", "#|#|#|#", "#####", "#|#|#|#|#",
            "##|##", "###|###", "##|##|##", "###|###|###",
            "#.|##", ".#|##", "##|#.", "##|.#", "#..|###", "..#|###", "###|#..", "###|..#",
            "###|.#.", ".#.|###", "##.|.##", ".##|##."
    };

    /** 0 is empty, 1 to 5 is the colour of the gem. */
    public final int[][] board = new int[SIZE][SIZE];
    /** The three pieces on offer; a used one is null. */
    public final String[][] pieces = new String[3][];
    public final int[] colours = new int[3];
    public int score;
    public int streak;
    private final Random random;

    public GemGrid(Random random) {
        this.random = random;
        deal();
    }

    private void deal() {
        for (int i = 0; i < 3; i++) {
            pieces[i] = SHAPES[random.nextInt(SHAPES.length)].split("\\|");
            colours[i] = 1 + random.nextInt(5);
        }
    }

    /** Whether a piece fits with its top left corner on this square. */
    public boolean fits(String[] piece, int column, int row) {
        if (piece == null) return false;
        for (int y = 0; y < piece.length; y++) {
            for (int x = 0; x < piece[y].length(); x++) {
                if (piece[y].charAt(x) != '#') continue;
                int cx = column + x;
                int cy = row + y;
                if (cx < 0 || cy < 0 || cx >= SIZE || cy >= SIZE || board[cy][cx] != 0) return false;
            }
        }
        return true;
    }

    /** Puts a piece down. Returns how many lines it cleared, or -1 if it does not fit there. */
    public int place(int index, int column, int row) {
        String[] piece = pieces[index];
        if (!fits(piece, column, row)) return -1;
        for (int y = 0; y < piece.length; y++) {
            for (int x = 0; x < piece[y].length(); x++) {
                if (piece[y].charAt(x) == '#') {
                    board[row + y][column + x] = colours[index];
                    score++;
                }
            }
        }
        pieces[index] = null;

        boolean[] rows = new boolean[SIZE];
        boolean[] columns = new boolean[SIZE];
        int lines = 0;
        for (int i = 0; i < SIZE; i++) {
            rows[i] = true;
            columns[i] = true;
            for (int j = 0; j < SIZE; j++) {
                rows[i] &= board[i][j] != 0;
                columns[i] &= board[j][i] != 0;
            }
            if (rows[i]) lines++;
            if (columns[i]) lines++;
        }
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                if (rows[y] || columns[x]) board[y][x] = 0;
            }
        }
        // clearing more at once, or several turns in a row, is worth more
        streak = lines > 0 ? streak + 1 : 0;
        score += 10 * lines * lines + (lines > 0 ? 5 * (streak - 1) : 0);

        if (pieces[0] == null && pieces[1] == null && pieces[2] == null) deal();
        return lines;
    }

    public boolean over() {
        for (String[] piece : pieces) {
            for (int row = 0; row < SIZE; row++) {
                for (int column = 0; column < SIZE; column++) {
                    if (fits(piece, column, row)) return false;
                }
            }
        }
        return true;
    }
}
