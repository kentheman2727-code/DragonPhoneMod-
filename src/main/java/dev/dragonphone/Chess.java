package dev.dragonphone;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Chess with every rule that matters in a normal game: check, checkmate, stalemate, castling,
 * en passant and promotion (always to a queen). Squares count from 0 at a1 up to 63 at h8.
 * Positive numbers are white pieces, negative numbers are black.
 */
public final class Chess {
    public static final int PAWN = 1;
    public static final int KNIGHT = 2;
    public static final int BISHOP = 3;
    public static final int ROOK = 4;
    public static final int QUEEN = 5;
    public static final int KING = 6;

    public enum Status {PLAYING, CHECKMATE, STALEMATE, DRAW}

    private static final int[] VALUE = {0, 100, 320, 330, 500, 900, 0};
    private static final int[][] KNIGHT_JUMPS = {{1, 2}, {2, 1}, {2, -1}, {1, -2}, {-1, -2}, {-2, -1}, {-2, 1}, {-1, 2}};
    private static final int[][] KING_STEPS = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};
    private static final int[][] DIAGONALS = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
    private static final int[][] STRAIGHTS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

    public final int[] board = new int[64];
    public boolean whiteToMove = true;
    /** Castling rights: 1 white short, 2 white long, 4 black short, 8 black long. */
    private int castling = 15;
    /** The square a pawn can capture onto en passant, or -1. */
    private int enPassant = -1;
    private int quietMoves;
    /** The last move made, for showing it on the board, or -1. */
    public int lastMove = -1;

    public Chess() {
        int[] back = {ROOK, KNIGHT, BISHOP, QUEEN, KING, BISHOP, KNIGHT, ROOK};
        for (int file = 0; file < 8; file++) {
            board[file] = back[file];
            board[8 + file] = PAWN;
            board[48 + file] = -PAWN;
            board[56 + file] = -back[file];
        }
    }

    private Chess(Chess other) {
        System.arraycopy(other.board, 0, board, 0, 64);
        whiteToMove = other.whiteToMove;
        castling = other.castling;
        enPassant = other.enPassant;
        quietMoves = other.quietMoves;
        lastMove = other.lastMove;
    }

    public Chess copy() {
        return new Chess(this);
    }

    public static int from(int move) {
        return move & 63;
    }

    public static int to(int move) {
        return move >> 6 & 63;
    }

    private static int move(int from, int to) {
        return from | to << 6;
    }

    /** True if that player's king is under attack. */
    public boolean inCheck(boolean white) {
        int king = white ? KING : -KING;
        for (int i = 0; i < 64; i++) {
            if (board[i] == king) return attacked(i, !white);
        }
        return false;
    }

    /** Whether a square is attacked by the given side. */
    private boolean attacked(int square, boolean byWhite) {
        int file = square & 7;
        int rank = square >> 3;
        int sign = byWhite ? 1 : -1;
        // pawns attack forward, so look back toward where they would come from
        int pawnRank = rank - sign;
        if (pawnRank >= 0 && pawnRank < 8) {
            for (int df = -1; df <= 1; df += 2) {
                int f = file + df;
                if (f >= 0 && f < 8 && board[pawnRank * 8 + f] == sign * PAWN) return true;
            }
        }
        for (int[] j : KNIGHT_JUMPS) {
            int f = file + j[0];
            int r = rank + j[1];
            if (f >= 0 && f < 8 && r >= 0 && r < 8 && board[r * 8 + f] == sign * KNIGHT) return true;
        }
        for (int[] s : KING_STEPS) {
            int f = file + s[0];
            int r = rank + s[1];
            if (f >= 0 && f < 8 && r >= 0 && r < 8 && board[r * 8 + f] == sign * KING) return true;
        }
        for (int[] d : DIAGONALS) {
            if (rayHits(file, rank, d, sign * BISHOP, sign * QUEEN)) return true;
        }
        for (int[] d : STRAIGHTS) {
            if (rayHits(file, rank, d, sign * ROOK, sign * QUEEN)) return true;
        }
        return false;
    }

    private boolean rayHits(int file, int rank, int[] d, int a, int b) {
        int f = file + d[0];
        int r = rank + d[1];
        while (f >= 0 && f < 8 && r >= 0 && r < 8) {
            int piece = board[r * 8 + f];
            if (piece != 0) return piece == a || piece == b;
            f += d[0];
            r += d[1];
        }
        return false;
    }

    private void pseudoMoves(List<Integer> out) {
        int sign = whiteToMove ? 1 : -1;
        for (int from = 0; from < 64; from++) {
            int piece = board[from] * sign;
            if (piece <= 0) continue;
            int file = from & 7;
            int rank = from >> 3;
            switch (piece) {
                case PAWN -> {
                    int ahead = rank + sign;
                    if (ahead < 0 || ahead > 7) break;
                    if (board[ahead * 8 + file] == 0) {
                        out.add(move(from, ahead * 8 + file));
                        int start = whiteToMove ? 1 : 6;
                        if (rank == start && board[(rank + 2 * sign) * 8 + file] == 0) out.add(move(from, (rank + 2 * sign) * 8 + file));
                    }
                    for (int df = -1; df <= 1; df += 2) {
                        int f = file + df;
                        if (f < 0 || f > 7) continue;
                        int target = ahead * 8 + f;
                        if (board[target] * sign < 0 || target == enPassant) out.add(move(from, target));
                    }
                }
                case KNIGHT -> {
                    for (int[] j : KNIGHT_JUMPS) step(out, from, file + j[0], rank + j[1], sign);
                }
                case BISHOP -> slide(out, from, DIAGONALS, sign);
                case ROOK -> slide(out, from, STRAIGHTS, sign);
                case QUEEN -> {
                    slide(out, from, DIAGONALS, sign);
                    slide(out, from, STRAIGHTS, sign);
                }
                default -> {
                    for (int[] s : KING_STEPS) step(out, from, file + s[0], rank + s[1], sign);
                    castle(out, from);
                }
            }
        }
    }

    private void step(List<Integer> out, int from, int f, int r, int sign) {
        if (f < 0 || f > 7 || r < 0 || r > 7) return;
        if (board[r * 8 + f] * sign <= 0) out.add(move(from, r * 8 + f));
    }

    private void slide(List<Integer> out, int from, int[][] directions, int sign) {
        for (int[] d : directions) {
            int f = (from & 7) + d[0];
            int r = (from >> 3) + d[1];
            while (f >= 0 && f < 8 && r >= 0 && r < 8) {
                int piece = board[r * 8 + f];
                if (piece * sign > 0) break;
                out.add(move(from, r * 8 + f));
                if (piece != 0) break;
                f += d[0];
                r += d[1];
            }
        }
    }

    private void castle(List<Integer> out, int from) {
        int home = whiteToMove ? 4 : 60;
        if (from != home || attacked(home, !whiteToMove)) return;
        int shortBit = whiteToMove ? 1 : 4;
        int longBit = whiteToMove ? 2 : 8;
        if ((castling & shortBit) != 0 && board[home + 1] == 0 && board[home + 2] == 0
                && !attacked(home + 1, !whiteToMove) && !attacked(home + 2, !whiteToMove)) {
            out.add(move(from, home + 2));
        }
        if ((castling & longBit) != 0 && board[home - 1] == 0 && board[home - 2] == 0 && board[home - 3] == 0
                && !attacked(home - 1, !whiteToMove) && !attacked(home - 2, !whiteToMove)) {
            out.add(move(from, home - 2));
        }
    }

    /** Every legal move for the side to play. */
    public List<Integer> legalMoves() {
        List<Integer> pseudo = new ArrayList<>();
        pseudoMoves(pseudo);
        List<Integer> legal = new ArrayList<>();
        boolean mover = whiteToMove;
        for (int m : pseudo) {
            Chess next = copy();
            next.apply(m);
            if (!next.inCheck(mover)) legal.add(m);
        }
        return legal;
    }

    /** Legal moves for the piece standing on one square. */
    public List<Integer> movesFrom(int square) {
        List<Integer> out = new ArrayList<>();
        for (int m : legalMoves()) {
            if (from(m) == square) out.add(m);
        }
        return out;
    }

    /** Plays a move that is known to be legal. */
    public void apply(int m) {
        int from = from(m);
        int to = to(m);
        int piece = board[from];
        int kind = Math.abs(piece);
        boolean capture = board[to] != 0;
        if (kind == PAWN && to == enPassant && board[to] == 0) {
            board[to + (whiteToMove ? -8 : 8)] = 0;
            capture = true;
        }
        board[to] = piece;
        board[from] = 0;
        if (kind == PAWN && (to >> 3 == 7 || to >> 3 == 0)) board[to] = whiteToMove ? QUEEN : -QUEEN;
        if (kind == KING && Math.abs(to - from) == 2) {
            // the rook jumps over the king
            if (to > from) {
                board[from + 1] = board[from + 3];
                board[from + 3] = 0;
            } else {
                board[from - 1] = board[from - 4];
                board[from - 4] = 0;
            }
        }
        enPassant = kind == PAWN && Math.abs(to - from) == 16 ? (from + to) / 2 : -1;
        if (kind == KING) castling &= whiteToMove ? ~3 : ~12;
        // a rook that moves, or is taken, ends that castling
        for (int square : new int[]{from, to}) {
            if (square == 0) castling &= ~2;
            if (square == 7) castling &= ~1;
            if (square == 56) castling &= ~8;
            if (square == 63) castling &= ~4;
        }
        quietMoves = kind == PAWN || capture ? 0 : quietMoves + 1;
        whiteToMove = !whiteToMove;
        lastMove = m;
    }

    public Status status() {
        if (legalMoves().isEmpty()) return inCheck(whiteToMove) ? Status.CHECKMATE : Status.STALEMATE;
        if (quietMoves >= 100) return Status.DRAW;
        int pieces = 0;
        for (int p : board) {
            if (p != 0 && Math.abs(p) != KING) pieces++;
        }
        return pieces == 0 ? Status.DRAW : Status.PLAYING;
    }

    // ---- the computer player ----

    private static final int[] CENTRE = {
            0, 0, 0, 0, 0, 0, 0, 0,
            0, 1, 1, 1, 1, 1, 1, 0,
            0, 1, 2, 2, 2, 2, 1, 0,
            0, 1, 2, 4, 4, 2, 1, 0,
            0, 1, 2, 4, 4, 2, 1, 0,
            0, 1, 2, 2, 2, 2, 1, 0,
            0, 1, 1, 1, 1, 1, 1, 0,
            0, 0, 0, 0, 0, 0, 0, 0};

    /** How good the position is for the side to move, in hundredths of a pawn. */
    private int score() {
        int total = 0;
        for (int i = 0; i < 64; i++) {
            int p = board[i];
            if (p == 0) continue;
            int kind = Math.abs(p);
            int value = VALUE[kind] + (kind == KING ? 0 : CENTRE[i] * 4);
            if (kind == PAWN) value += (p > 0 ? i >> 3 : 7 - (i >> 3)) * 6;
            total += p > 0 ? value : -value;
        }
        return whiteToMove ? total : -total;
    }

    private int captureValue(int m) {
        int taken = Math.abs(board[to(m)]);
        return taken == 0 ? 0 : VALUE[taken] * 10 - VALUE[Math.abs(board[from(m)])];
    }

    private int search(int depth, int alpha, int beta) {
        List<Integer> moves = legalMoves();
        if (moves.isEmpty()) return inCheck(whiteToMove) ? -100000 - depth : 0;
        if (depth == 0) return score();
        moves.sort((a, b) -> captureValue(b) - captureValue(a));
        for (int m : moves) {
            Chess next = copy();
            next.apply(m);
            int value = -next.search(depth - 1, -beta, -alpha);
            if (value >= beta) return beta;
            if (value > alpha) alpha = value;
        }
        return alpha;
    }

    /** Picks a move. Level 0 is easy (mostly grabs what it can), level 1 looks three moves ahead. */
    public int bestMove(int level, Random random) {
        List<Integer> moves = legalMoves();
        if (moves.isEmpty()) return -1;
        if (level == 0) {
            if (random.nextInt(100) < 35) return moves.get(random.nextInt(moves.size()));
            int best = moves.get(0);
            int bestValue = Integer.MIN_VALUE;
            for (int m : moves) {
                int value = captureValue(m) * 10 + random.nextInt(60);
                if (value > bestValue) {
                    bestValue = value;
                    best = m;
                }
            }
            return best;
        }
        moves.sort((a, b) -> captureValue(b) - captureValue(a));
        int best = moves.get(0);
        int alpha = -1000000;
        for (int m : moves) {
            Chess next = copy();
            next.apply(m);
            int value = -next.search(2, -1000000, -alpha) + random.nextInt(5);
            if (value > alpha) {
                alpha = value;
                best = m;
            }
        }
        return best;
    }
}
