package com.example.gridburst;

import java.util.ArrayList;
import java.util.Random;

/** The rules of the game, with nothing from Android in them, so they can be tested anywhere. */
final class Puzzle {
    static final int N = 8, LEVELS = 50, COLOURS = 6;
    /** A combo survives this many placements in a row that clear nothing, minus one. */
    static final int COMBO_GRACE = 3;

    static final int GOOD = 0, GREAT = 1, PERFECT = 2, EXCELLENT = 3, UNBELIEVABLE = 4, UNEXPECTED = 5;

    // Each shape is a list of {row, column} cells. Easier shapes come first.
    static final int[][][] SHAPES = {
        {{0,0}},
        {{0,0},{0,1}}, {{0,0},{1,0}},
        {{0,0},{0,1},{0,2}}, {{0,0},{1,0},{2,0}},
        {{0,0},{0,1},{1,0},{1,1}},
        {{0,0},{1,0},{1,1}}, {{0,1},{1,0},{1,1}}, {{0,0},{0,1},{1,0}}, {{0,0},{0,1},{1,1}},
        {{0,0},{0,1},{0,2},{0,3}}, {{0,0},{1,0},{2,0},{3,0}},
        {{0,0},{0,1},{0,2},{1,0},{1,1},{1,2}}, {{0,0},{0,1},{1,0},{1,1},{2,0},{2,1}},
        {{0,0},{0,1},{0,2},{1,1}}, {{0,1},{1,0},{1,1},{1,2}},
        {{0,0},{1,0},{2,0},{2,1}}, {{0,1},{1,1},{2,0},{2,1}},
        {{0,0},{0,1},{1,1},{1,2}}, {{0,1},{0,2},{1,0},{1,1}},
        {{0,0},{0,1},{0,2},{0,3},{0,4}}, {{0,0},{1,0},{2,0},{3,0},{4,0}},
        {{0,0},{0,1},{0,2},{1,0},{2,0}}, {{0,0},{0,1},{0,2},{1,2},{2,2}},
        {{0,0},{1,1},{2,2}}, {{0,2},{1,1},{2,0}},
        {{0,0},{0,1},{0,2},{1,0},{1,1},{1,2},{2,0},{2,1},{2,2}}
    };
    // The awkward big ones after this point are kept away from a brand new game
    private static final int EASY_POOL = 20;

    /** What one placement did, so that the screen can animate it. */
    static final class Move {
        int[][] cells;
        int colour, lines, combo, tier = -1;
        final ArrayList<int[]> cleared = new ArrayList<>();   // row, column, colour
        final ArrayList<Integer> beams = new ArrayList<>();   // rows 0-7, columns 8-15
        long points, bonus;
        boolean allClear;
    }

    final int[][] board = new int[N][N];             // 0 = empty, else colour 1-6
    final boolean[][] star = new boolean[N][N];      // blocks a level asks you to clear
    final int[] piece = {-1, -1, -1};                // shape number, -1 = used up
    final int[] pieceColour = new int[3];
    final int[] dealt = new int[3];                  // counts up whenever a slot gets a new piece
    Random random = new Random();
    boolean levelMode, over, won;
    int level = 1, combo, misses, swaps, moves, starsLeft, starsTotal;
    long score;

    private void reset() {
        for (int r = 0; r < N; r++)
            for (int c = 0; c < N; c++) {
                board[r][c] = 0;
                star[r][c] = false;
            }
        for (int i = 0; i < 3; i++) piece[i] = -1;
        score = 0;
        combo = misses = moves = starsLeft = starsTotal = 0;
        swaps = 2;
        over = won = false;
    }

    void startClassic() {
        reset();
        levelMode = false;
        deal(true);
    }

    void startLevel(int number) {
        reset();
        levelMode = true;
        level = number;
        buildLevel();
        deal(true);
    }

    // The same level number always gives the same starting blocks
    private void buildLevel() {
        Random layout = new Random(level * 7919L + 13);
        int wanted = 8 + (level - 1) / 2;
        int[] inRow = new int[N], inCol = new int[N];
        for (int attempt = 0; attempt < 2000 && starsTotal < wanted; attempt++) {
            int[][] p = SHAPES[layout.nextInt(10)];
            int row = layout.nextInt(N), col = layout.nextInt(N);
            if (!fits(p, row, col)) continue;
            int colour = 1 + layout.nextInt(COLOURS);
            for (int[] b : p) {
                int r = row + b[0], c = col + b[1];
                // At most 5 per line, so no line starts out nearly complete
                if (starsTotal >= wanted || inRow[r] >= 5 || inCol[c] >= 5) continue;
                board[r][c] = colour;
                star[r][c] = true;
                inRow[r]++;
                inCol[c]++;
                starsTotal++;
            }
        }
        starsLeft = starsTotal;
    }

    int[][] shape(int slot) {
        return piece[slot] < 0 ? null : SHAPES[piece[slot]];
    }

    boolean fits(int[][] p, int row, int col) {
        for (int[] b : p) {
            int r = row + b[0], c = col + b[1];
            if (r < 0 || r >= N || c < 0 || c >= N || board[r][c] != 0) return false;
        }
        return true;
    }

    boolean canPlace(int slot) {
        int[][] p = shape(slot);
        if (p == null) return false;
        for (int r = 0; r < N; r++)
            for (int c = 0; c < N; c++)
                if (fits(p, r, c)) return true;
        return false;
    }

    boolean anyMove() {
        return canPlace(0) || canPlace(1) || canPlace(2);
    }

    // Which word a clearing move has earned. Emptying the whole board is the rarest feat.
    // The bigger words can also be earned by a long run of clears, at set combo numbers.
    static int praise(int lines, int combo, boolean emptied, boolean bestOfFew) {
        if (emptied) return UNBELIEVABLE;
        if (lines >= 5 || (combo >= 12 && (combo - 12) % 8 == 0)) return UNEXPECTED;
        if (lines == 4 || combo == 8) return EXCELLENT;
        if (lines == 3 || combo == 4) return GREAT;
        if (bestOfFew) return PERFECT;
        return lines == 2 ? GOOD : -1;
    }

    /** Puts a piece down. Returns null when that is not allowed. */
    Move place(int slot, int row, int col) {
        int[][] p = shape(slot);
        if (p == null || over || won || !fits(p, row, col)) return null;
        boolean best = bestOfFew(slot, row, col);
        Move move = new Move();
        move.colour = pieceColour[slot];
        move.cells = new int[p.length][];
        for (int i = 0; i < p.length; i++) {
            int r = row + p[i][0], c = col + p[i][1];
            board[r][c] = move.colour;
            move.cells[i] = new int[]{r, c};
        }
        piece[slot] = -1;
        moves++;
        move.points = p.length * 10L;
        clearLines(move);
        if (move.lines > 0) {
            combo++;
            misses = 0;
            move.allClear = isEmpty();
            move.bonus = 100L * move.lines * move.lines * combo + (move.allClear ? 3000L * combo : 0);
            move.tier = praise(move.lines, combo, move.allClear, best);
        } else {
            if (combo > 0 && ++misses >= COMBO_GRACE) combo = misses = 0;
            if (best) move.tier = PERFECT;
        }
        move.combo = combo;
        score += move.points + move.bonus;
        if (levelMode && starsLeft == 0) {
            won = true;
            return move;
        }
        if (piece[0] < 0 && piece[1] < 0 && piece[2] < 0) deal(true);
        over = !anyMove() && swaps == 0;
        return move;
    }

    boolean swap() {
        if (swaps == 0 || over || won) return false;
        swaps--;
        deal(false);
        over = !anyMove() && swaps == 0;
        return true;
    }

    /** Stars earned for a finished level: fewer moves earn more. */
    int stars() {
        int par = 16 + starsTotal / 2;
        return moves <= par ? 3 : moves <= par * 17 / 10 ? 2 : 1;
    }

    // ---------- "Perfect": the best of very few places ----------

    /** "Perfect" is possible only when a piece has at most this many places left. */
    static final int TIGHT = 3;
    // Places whose worth differs by no more than this count as equally good
    private static final double SAME = 10;

    /**
     * True when the piece in this slot had only one to three places to go and (row, col) is the
     * best of them. With plenty of room there is no "Perfect", and neither is there when all
     * the places are equally good.
     */
    boolean bestOfFew(int slot, int row, int col) {
        int[][] p = shape(slot);
        int places = 0;
        double best = -Double.MAX_VALUE, worst = Double.MAX_VALUE, chosen = 0;
        for (int r = 0; r < N; r++) {
            for (int c = 0; c < N; c++) {
                if (!fits(p, r, c)) continue;
                if (++places > TIGHT) return false;
                double worth = worth(slot, r, c);
                best = Math.max(best, worth);
                worst = Math.min(worst, worth);
                if (r == row && c == col) chosen = worth;
            }
        }
        return places == 1 || (chosen >= best - SAME && best - worst > SAME);
    }

    /**
     * How good the board would be after putting the piece here. What matters most comes first:
     * the other waiting pieces still fit, lines are cleared, and the space left stays usable.
     */
    double worth(int slot, int row, int col) {
        int[][] saved = copy();
        for (int[] b : shape(slot)) board[row + b[0]][col + b[1]] = 1;

        int stars = 0;
        for (int r = 0; r < N; r++) {
            for (int c = 0; c < N; c++) {
                if (!star[r][c]) continue;
                boolean fullRow = true, fullCol = true;
                for (int j = 0; j < N; j++) {
                    if (board[r][j] == 0) fullRow = false;
                    if (board[j][c] == 0) fullCol = false;
                }
                if (fullRow || fullCol) stars++;
            }
        }
        int lines = removeFull();

        int rest = 0;   // one bit for every other piece still waiting in the tray
        for (int i = 0; i < 3; i++)
            if (i != slot && piece[i] >= 0) rest |= 1 << i;
        int stillFit = mostThatFit(rest);

        int room = 0;   // places left for the big awkward shapes
        for (int big : new int[]{12, 13, 20, 21, 22, 23, 26}) {
            for (int r = 0; r < N; r++)
                for (int c = 0; c < N; c++)
                    if (fits(SHAPES[big], r, c)) room++;
        }
        int holes = 0, edges = 0;
        for (int r = 0; r < N; r++) {
            for (int c = 0; c < N; c++) {
                boolean empty = board[r][c] == 0;
                if (r + 1 < N && empty != (board[r + 1][c] == 0)) edges++;
                if (c + 1 < N && empty != (board[r][c + 1] == 0)) edges++;
                if (empty && (r == 0 || board[r - 1][c] != 0) && (r == N - 1 || board[r + 1][c] != 0)
                        && (c == 0 || board[r][c - 1] != 0) && (c == N - 1 || board[r][c + 1] != 0)) holes++;
            }
        }
        restore(saved);
        return 10000.0 * stillFit + 1000 * lines + 500 * stars + 4 * room - 30 * holes - 5 * edges;
    }

    // The largest number of the waiting pieces that could be placed one after another
    private int mostThatFit(int waiting) {
        int most = 0, all = Integer.bitCount(waiting);
        for (int i = 0; i < 3 && most < all; i++) {
            if ((waiting & (1 << i)) == 0) continue;
            int[][] p = shape(i);
            for (int r = 0; r < N && most < all; r++) {
                for (int c = 0; c < N && most < all; c++) {
                    if (!fits(p, r, c)) continue;
                    int[][] saved = copy();
                    for (int[] b : p) board[r + b[0]][c + b[1]] = 1;
                    removeFull();
                    most = Math.max(most, 1 + mostThatFit(waiting & ~(1 << i)));
                    restore(saved);
                }
            }
        }
        return most;
    }

    private int[][] copy() {
        int[][] out = new int[N][];
        for (int r = 0; r < N; r++) out[r] = board[r].clone();
        return out;
    }

    private void restore(int[][] saved) {
        for (int r = 0; r < N; r++) System.arraycopy(saved[r], 0, board[r], 0, N);
    }

    private void clearLines(Move move) {
        boolean[][] gone = new boolean[N][N];
        for (int i = 0; i < N; i++) {
            boolean fullRow = true, fullCol = true;
            for (int j = 0; j < N; j++) {
                if (board[i][j] == 0) fullRow = false;
                if (board[j][i] == 0) fullCol = false;
            }
            if (fullRow) {
                move.lines++;
                move.beams.add(i);
                for (int j = 0; j < N; j++) gone[i][j] = true;
            }
            if (fullCol) {
                move.lines++;
                move.beams.add(N + i);
                for (int j = 0; j < N; j++) gone[j][i] = true;
            }
        }
        for (int r = 0; r < N; r++)
            for (int c = 0; c < N; c++) {
                if (!gone[r][c]) continue;
                move.cleared.add(new int[]{r, c, board[r][c]});
                if (star[r][c]) starsLeft--;
                board[r][c] = 0;
                star[r][c] = false;
            }
    }

    boolean isEmpty() {
        for (int[] row : board)
            for (int value : row)
                if (value != 0) return false;
        return true;
    }

    // ---------- Dealing new pieces ----------

    // Fills empty slots, or replaces the remaining pieces after a swap
    private void deal(boolean fillEmpty) {
        boolean[] change = new boolean[3];
        for (int i = 0; i < 3; i++) change[i] = fillEmpty || piece[i] >= 0;

        // Gentle at first, then slowly harder
        int pool, helpful;
        if (levelMode) {
            pool = Math.min(SHAPES.length, 14 + level / 4);
            helpful = 78 - level / 3;
        } else {
            pool = score < 1500 ? EASY_POOL : SHAPES.length;
            helpful = score < 2000 ? 85 : score < 10000 ? 68 : score < 40000 ? 52 : score < 150000 ? 40 : 30;
        }
        for (int i = 0; i < 3; i++) if (change[i]) dealt[i]++;

        if (random.nextInt(100) >= helpful) {
            for (int attempt = 0; attempt < 30; attempt++) {
                for (int i = 0; i < 3; i++) {
                    if (!change[i]) continue;
                    piece[i] = random.nextInt(pool);
                    pieceColour[i] = 1 + random.nextInt(COLOURS);
                }
                if (anyMove()) return;
            }
        }
        helpfulDeal(change, pool);
    }

    // Plays each new piece on a copy of the board and prefers ones that clear lines
    private void helpfulDeal(boolean[] change, int pool) {
        int[][] real = new int[N][];
        for (int r = 0; r < N; r++) real[r] = board[r].clone();

        for (int i = 0; i < 3; i++) {
            if (!change[i]) continue;
            double top = -1;
            int chosen = -1, row = 0, col = 0;
            for (int k = 0; k < pool; k++) {
                int[][] p = SHAPES[k];
                double luck = random.nextDouble() * 25;
                for (int r = 0; r < N; r++) {
                    for (int c = 0; c < N; c++) {
                        if (!fits(p, r, c)) continue;
                        double value = rate(p, r, c) + luck;
                        if (value > top) {
                            top = value;
                            chosen = k;
                            row = r;
                            col = c;
                        }
                    }
                }
            }
            piece[i] = Math.max(0, chosen);
            pieceColour[i] = 1 + random.nextInt(COLOURS);
            if (chosen >= 0) {
                for (int[] b : SHAPES[chosen]) board[row + b[0]][col + b[1]] = 1;
                removeFull();
            }
        }
        for (int r = 0; r < N; r++) board[r] = real[r];
    }

    // How good a spot is for a piece. Creates no objects, so dealing never makes the game stutter.
    double rate(int[][] p, int row, int col) {
        int touching = 0;
        for (int[] b : p) {
            int r = row + b[0], c = col + b[1];
            if (r == 0 || board[r - 1][c] != 0) touching++;
            if (r == N - 1 || board[r + 1][c] != 0) touching++;
            if (c == 0 || board[r][c - 1] != 0) touching++;
            if (c == N - 1 || board[r][c + 1] != 0) touching++;
        }
        double value = touching * 5 + p.length;
        for (int[] b : p) board[row + b[0]][col + b[1]] = 1;

        int rows = 0, cols = 0;   // one bit for every full line
        for (int i = 0; i < N; i++) {
            boolean fullRow = true, fullCol = true;
            for (int j = 0; j < N; j++) {
                if (board[i][j] == 0) fullRow = false;
                if (board[j][i] == 0) fullCol = false;
            }
            if (fullRow) rows |= 1 << i;
            if (fullCol) cols |= 1 << i;
        }
        int lines = Integer.bitCount(rows) + Integer.bitCount(cols);
        if (lines > 0) {
            // Emptying the board gets no extra push here, so that doing it stays special
            for (int r = 0; r < N; r++) {
                for (int c = 0; c < N; c++) {
                    boolean goes = (rows & (1 << r)) != 0 || (cols & (1 << c)) != 0;
                    if (goes && star[r][c]) value += 30;
                }
            }
            value += lines * 100;
        }
        for (int[] b : p) board[row + b[0]][col + b[1]] = 0;
        return value;
    }

    private int removeFull() {
        boolean[] fullRow = new boolean[N], fullCol = new boolean[N];
        int lines = 0;
        for (int i = 0; i < N; i++) {
            fullRow[i] = fullCol[i] = true;
            for (int j = 0; j < N; j++) {
                if (board[i][j] == 0) fullRow[i] = false;
                if (board[j][i] == 0) fullCol[i] = false;
            }
            if (fullRow[i]) lines++;
            if (fullCol[i]) lines++;
        }
        for (int r = 0; r < N; r++)
            for (int c = 0; c < N; c++)
                if (fullRow[r] || fullCol[c]) board[r][c] = 0;
        return lines;
    }

    // ---------- Keeping an unfinished game ----------

    String save() {
        StringBuilder out = new StringBuilder("1;");
        for (int[] row : board)
            for (int value : row) out.append(value);
        for (int i = 0; i < 3; i++) out.append(';').append(piece[i]).append(';').append(pieceColour[i]);
        out.append(';').append(score).append(';').append(combo).append(';').append(misses)
           .append(';').append(swaps).append(';').append(moves);
        return out.toString();
    }

    /** Brings back a saved classic game. Returns false, changing nothing, if the text is damaged. */
    boolean load(String saved) {
        try {
            String[] f = saved.split(";");
            if (f.length != 13 || !f[0].equals("1") || f[1].length() != N * N) return false;
            int[] cells = new int[N * N];
            for (int i = 0; i < cells.length; i++) {
                cells[i] = f[1].charAt(i) - '0';
                if (cells[i] < 0 || cells[i] > COLOURS) return false;
            }
            int[] p = new int[3], colour = new int[3];
            for (int i = 0; i < 3; i++) {
                p[i] = Integer.parseInt(f[2 + i * 2]);
                colour[i] = Integer.parseInt(f[3 + i * 2]);
                if (p[i] < -1 || p[i] >= SHAPES.length) return false;
                if (p[i] >= 0 && (colour[i] < 1 || colour[i] > COLOURS)) return false;
            }
            long points = Long.parseLong(f[8]);
            int c = Integer.parseInt(f[9]), m = Integer.parseInt(f[10]);
            int s = Integer.parseInt(f[11]), n = Integer.parseInt(f[12]);
            if (points < 0 || s < 0 || s > 2 || (p[0] < 0 && p[1] < 0 && p[2] < 0)) return false;

            reset();
            levelMode = false;
            for (int i = 0; i < cells.length; i++) board[i / N][i % N] = cells[i];
            for (int i = 0; i < 3; i++) {
                piece[i] = p[i];
                pieceColour[i] = colour[i];
                dealt[i]++;
            }
            score = points;
            combo = c;
            misses = m;
            swaps = s;
            moves = n;
            over = !anyMove() && swaps == 0;
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
