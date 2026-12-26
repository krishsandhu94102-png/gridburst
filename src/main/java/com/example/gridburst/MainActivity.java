package com.example.gridburst;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;

public class MainActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        setContentView(new GameView(this));
    }

    static class Spark {
        float x, y, vx, vy, life = 1f;
        int color;
    }

    // Sounds are generated in code, so the game needs no audio files
    static class Sounds {
        private static final int RATE = 22050;
        private final AudioTrack drop, blast, excellent;

        Sounds() {
            drop = make(tones(new double[]{220}, 0.07, 0.09, 0));
            blast = make(tones(new double[]{523, 659, 784, 1047}, 0.06, 0.35, 0.5));
            excellent = make(tones(new double[]{523, 659, 784, 1047, 1319, 1568}, 0.09, 0.6, 0.15));
        }

        // Notes start one after another; "noise" adds the crackle of an explosion
        private static short[] tones(double[] notes, double step, double ring, double noise) {
            double[] mix = new double[(int) (RATE * (step * notes.length + ring))];
            Random random = new Random(7);
            for (int n = 0; n < notes.length; n++) {
                int from = (int) (RATE * step * n);
                for (int i = 0; i < RATE * ring && from + i < mix.length; i++) {
                    double t = i / (double) RATE;
                    double fade = Math.exp(-4 * t / ring) * Math.min(1, t * 200);
                    mix[from + i] += fade * 0.28 * (Math.sin(2 * Math.PI * notes[n] * t)
                            + 0.3 * Math.sin(4 * Math.PI * notes[n] * t));
                }
            }
            double smooth = 0;
            for (int i = 0; i < mix.length; i++) {
                smooth += 0.25 * (random.nextDouble() * 2 - 1 - smooth);
                mix[i] += noise * 1.5 * smooth * Math.exp(-14.0 * i / RATE);
            }
            short[] out = new short[mix.length];
            for (int i = 0; i < mix.length; i++)
                out[i] = (short) (Math.max(-1, Math.min(1, mix[i])) * 30000);
            return out;
        }

        private static AudioTrack make(short[] data) {
            try {
                AudioTrack track = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_GAME).build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(RATE)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .setBufferSizeInBytes(data.length * 2)
                        .build();
                track.write(data, 0, data.length);
                return track;
            } catch (RuntimeException e) {
                return null;   // play silently if audio is not available
            }
        }

        private static void play(AudioTrack track) {
            if (track == null || track.getState() != AudioTrack.STATE_INITIALIZED) return;
            track.stop();
            track.reloadStaticData();
            track.play();
        }
    }

    static class GameView extends View {
        private static final int N = 8;
        private static final int CLASSIC = 0, STAGE = 1;

        // Each shape is a list of {row, column} cells. Easier shapes come first.
        private static final int[][][] SHAPES = {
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

        private static final int[] COLORS = {
            0xFFFF5C8A, 0xFFFF9F45, 0xFFE9D94A, 0xFF4FD67A, 0xFF35D0C0, 0xFFB07CFF
        };

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final ArrayList<Spark> sparks = new ArrayList<>();
        private final Sounds sounds = new Sounds();
        private final ArrayList<int[]> flashes = new ArrayList<>();   // cleared cells
        private long blastStart;
        private float shake;

        private final int[][] board = new int[N][N];   // 0 = empty, else color
        private final int[][][] pieces = new int[3][][];
        private final int[] pieceColors = new int[3];
        private final boolean[][] cracker = new boolean[N][N];
        private final int[] pieceCracker = new int[3];   // which cell holds a patakha, or -1
        private int blownExtra;

        private boolean menu = true, gameOver;
        private int mode, stage, swaps, combo;
        private long score, best, target, previousTarget;
        private int dragging = -1;
        private float dragX, dragY;
        private float cell, boardLeft, boardTop, trayTop, swapY;

        private String banner = "", subBanner = "";
        private long bannerStart;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("gridburst", Context.MODE_PRIVATE);
        }

        // ---------- Game logic ----------

        private void start(int newMode) {
            mode = newMode;
            for (int r = 0; r < N; r++)
                for (int c = 0; c < N; c++) {
                    board[r][c] = 0;
                    cracker[r][c] = false;
                }
            score = 0;
            combo = 0;
            stage = 1;
            previousTarget = 0;
            target = 1000;
            swaps = 3;
            best = prefs.getLong("top" + mode, 0);
            menu = false;
            gameOver = false;
            dragging = -1;
            banner = "";
            sparks.clear();
            flashes.clear();
            for (int i = 0; i < 3; i++) pieces[i] = null;
            deal(true);
        }

        // Fills empty slots (or replaces the remaining pieces), trying to give at least one that fits
        private void deal(boolean fillEmpty) {
            boolean[] change = new boolean[3];
            for (int i = 0; i < 3; i++) change[i] = fillEmpty || pieces[i] != null;

            int pool = SHAPES.length;
            if (mode == STAGE) pool = Math.min(SHAPES.length, 14 + stage * 3);

            for (int i = 0; i < 3; i++)
                if (change[i]) pieceCracker[i] = random.nextInt(7) == 0 ? 0 : -1;

            // Most of the time, pick pieces that reward careful placing
            if (random.nextInt(100) < 65) {
                smartDeal(change, pool);
                return;
            }

            for (int attempt = 0; attempt < 30; attempt++) {
                for (int i = 0; i < 3; i++) {
                    if (!change[i]) continue;
                    pieces[i] = SHAPES[random.nextInt(pool)];
                    pieceColors[i] = COLORS[random.nextInt(COLORS.length)];
                }
                if (anyMoveLeft()) return;
            }
        }

        // Plays each new piece on a copy of the board and prefers ones that clear lines,
        // or even empty the whole board. So the set can always be placed in some order.
        private void smartDeal(boolean[] change, int pool) {
            int[][] real = new int[N][];
            for (int r = 0; r < N; r++) real[r] = board[r].clone();

            for (int i = 0; i < 3; i++) {
                if (!change[i]) continue;
                double top = -1;
                int[][] chosen = null;
                int row = 0, col = 0;
                for (int k = 0; k < pool; k++) {
                    int[][] p = SHAPES[k];
                    double luck = random.nextDouble() * 25;
                    for (int r = 0; r < N; r++) {
                        for (int c = 0; c < N; c++) {
                            if (!fits(p, r, c)) continue;
                            double value = rate(p, r, c) + luck;
                            if (value > top) {
                                top = value;
                                chosen = p;
                                row = r;
                                col = c;
                            }
                        }
                    }
                }
                pieces[i] = chosen != null ? chosen : SHAPES[0];
                pieceColors[i] = COLORS[random.nextInt(COLORS.length)];
                if (chosen != null) {
                    for (int[] b : chosen) board[row + b[0]][col + b[1]] = 1;
                    removeFull();
                }
            }
            for (int r = 0; r < N; r++) board[r] = real[r];
        }

        private double rate(int[][] p, int row, int col) {
            int[][] saved = new int[N][];
            for (int r = 0; r < N; r++) saved[r] = board[r].clone();

            int touching = 0;
            int[][] sides = {{1,0},{-1,0},{0,1},{0,-1}};
            for (int[] b : p) {
                for (int[] d : sides) {
                    int r = row + b[0] + d[0], c = col + b[1] + d[1];
                    if (r < 0 || r >= N || c < 0 || c >= N || board[r][c] != 0) touching++;
                }
            }
            for (int[] b : p) board[row + b[0]][col + b[1]] = 1;
            int lines = removeFull();
            double value = lines * 100 + touching * 5 + p.length;
            if (lines > 0 && isEmpty()) value += 10000;

            for (int r = 0; r < N; r++) board[r] = saved[r];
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

        private boolean isEmpty() {
            for (int[] row : board)
                for (int value : row)
                    if (value != 0) return false;
            return true;
        }

        private boolean fits(int[][] p, int row, int col) {
            for (int[] b : p) {
                int r = row + b[0], c = col + b[1];
                if (r < 0 || r >= N || c < 0 || c >= N || board[r][c] != 0) return false;
            }
            return true;
        }

        private boolean anyMoveLeft() {
            for (int[][] p : pieces) {
                if (p == null) continue;
                for (int r = 0; r < N; r++)
                    for (int c = 0; c < N; c++)
                        if (fits(p, r, c)) return true;
            }
            return false;
        }

        private void place(int row, int col) {
            int[][] p = pieces[dragging];
            for (int[] b : p) board[row + b[0]][col + b[1]] = pieceColors[dragging];
            score += p.length * 10;
            if (pieceCracker[dragging] >= 0) {
                int[] b = p[pieceCracker[dragging]];
                cracker[row + b[0]][col + b[1]] = true;
            }
            pieces[dragging] = null;
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);

            flashes.clear();
            int lines = clearLines();
            if (lines > 0) {
                combo++;
                // Points grow with every combo, with no upper limit
                long bonus = 100L * lines * lines * combo;
                String word = lines >= 3 ? "Dhamaka!" : lines == 2 ? "Kamaal!" : "Badhiya!";
                if (blownExtra > 0) {
                    bonus += 150L * blownExtra * combo;
                    word = "Patakha!";
                }
                boolean allClear = isEmpty();
                if (allClear) {
                    bonus += 3000L * combo;
                    word = "Excellent!";
                }
                score += bonus;
                show(word, "+" + bonus + (combo > 1 ? "   Combo x" + combo : ""));
                blastStart = SystemClock.uptimeMillis();
                shake = cell * (allClear ? 0.3f : 0.07f * lines);
                Sounds.play(allClear ? sounds.excellent : sounds.blast);
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            } else {
                combo = 0;
                Sounds.play(sounds.drop);
            }

            if (mode == STAGE && score >= target) {
                stage++;
                swaps++;
                previousTarget = target;
                while (target <= score) target += 1000 + stage * 500L;
                show("Padaav " + stage, "+1 swap inaam");
            }

            if (score > best) {
                best = score;
                prefs.edit().putLong("top" + mode, best).apply();
            }
            if (pieces[0] == null && pieces[1] == null && pieces[2] == null) deal(true);
            checkOver();
        }

        private void checkOver() {
            gameOver = !anyMoveLeft() && swaps == 0;
        }

        private int clearLines() {
            boolean[] fullRow = new boolean[N];
            boolean[] fullCol = new boolean[N];
            int lines = 0;
            for (int i = 0; i < N; i++) {
                fullRow[i] = true;
                fullCol[i] = true;
                for (int j = 0; j < N; j++) {
                    if (board[i][j] == 0) fullRow[i] = false;
                    if (board[j][i] == 0) fullCol[i] = false;
                }
                if (fullRow[i]) lines++;
                if (fullCol[i]) lines++;
            }
            boolean[][] gone = new boolean[N][N];
            ArrayList<int[]> queue = new ArrayList<>();
            for (int r = 0; r < N; r++) {
                for (int c = 0; c < N; c++) {
                    if (!fullRow[r] && !fullCol[c]) continue;
                    gone[r][c] = true;
                    queue.add(new int[]{r, c});
                }
            }
            blownExtra = 0;
            for (int i = 0; i < queue.size(); i++) {
                int[] q = queue.get(i);
                if (!cracker[q[0]][q[1]]) continue;
                for (int r = Math.max(0, q[0] - 1); r <= Math.min(N - 1, q[0] + 1); r++) {
                    for (int c = Math.max(0, q[1] - 1); c <= Math.min(N - 1, q[1] + 1); c++) {
                        if (gone[r][c] || board[r][c] == 0) continue;
                        gone[r][c] = true;
                        blownExtra++;
                        queue.add(new int[]{r, c});
                    }
                }
            }
            for (int[] q : queue) {
                burst(q[0], q[1], board[q[0]][q[1]]);
                flashes.add(q);
                board[q[0]][q[1]] = 0;
                cracker[q[0]][q[1]] = false;
            }
            return lines;
        }

        private void burst(int r, int c, int color) {
            for (int i = 0; i < 12; i++) {
                Spark s = new Spark();
                s.x = boardLeft + (c + 0.5f) * cell;
                s.y = boardTop + (r + 0.5f) * cell;
                s.vx = (random.nextFloat() - 0.5f) * cell * 0.5f;
                s.vy = (random.nextFloat() - 0.7f) * cell * 0.5f;
                s.color = color;
                sparks.add(s);
            }
        }

        private void show(String big, String small) {
            banner = big;
            subBanner = small;
            bannerStart = SystemClock.uptimeMillis();
        }

        // ---------- Drawing ----------

        @Override
        protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            cell = Math.min(w * 0.94f / N, h * 0.50f / N);
            boardLeft = (w - cell * N) / 2f;
            boardTop = h * 0.24f;
            trayTop = boardTop + cell * N + cell * 0.6f;
            swapY = Math.min(h - cell * 1.1f, trayTop + cell * 3.4f);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            paint.setShader(new LinearGradient(0, 0, 0, h, 0xFF050718, 0xFF3A1430, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            Random stars = new Random(42);
            paint.setColor(0x66FFFFFF);
            for (int i = 0; i < 70; i++)
                canvas.drawCircle(stars.nextFloat() * w, stars.nextFloat() * h, 1 + stars.nextFloat() * 2.5f, paint);

            canvas.save();
            if (shake > 1) {
                canvas.translate((random.nextFloat() - 0.5f) * shake, (random.nextFloat() - 0.5f) * shake);
                shake *= 0.85f;
                postInvalidateOnAnimation();
            }

            if (menu) {
                canvas.restore();
                drawMenu(canvas, w, h);
                return;
            }

            button(canvas, cell * 1.1f, h * 0.07f, cell * 1.8f, cell * 0.8f, 0xFF4A3A6E, "Menu");
            text(canvas, "BEST " + best, w - cell * 1.5f, h * 0.07f + cell * 0.14f, cell * 0.4f, 0xFFFFD166);
            text(canvas, String.valueOf(score), w / 2f, boardTop - cell * 1.2f, cell * 1.2f, 0xFFFFFFFF);

            if (mode == STAGE) {
                float done = (score - previousTarget) / (float) (target - previousTarget);
                done = Math.max(0, Math.min(1, done));
                float left = w * 0.2f, right = w * 0.8f, top = boardTop - cell * 0.8f;
                round(canvas, left, top, right, top + cell * 0.45f, 0xFF1A1430);
                if (done > 0) round(canvas, left, top, left + (right - left) * done, top + cell * 0.45f, 0xFF35D0C0);
                text(canvas, "Padaav " + stage + "  •  Lakshya " + target, w / 2f, top + cell * 0.36f, cell * 0.32f, 0xFFFFFFFF);
            }

            round(canvas, boardLeft - cell * 0.1f, boardTop - cell * 0.1f,
                  boardLeft + cell * N + cell * 0.1f, boardTop + cell * N + cell * 0.1f, 0xFF4A3A6E);
            for (int r = 0; r < N; r++) {
                for (int c = 0; c < N; c++) {
                    float x = boardLeft + c * cell, y = boardTop + r * cell;
                    if (board[r][c] == 0) round(canvas, x + 2, y + 2, x + cell - 2, y + cell - 2, 0xFF17132B);
                    else {
                        gem(canvas, x, y, cell, board[r][c]);
                        if (cracker[r][c]) mark(canvas, x, y, cell);
                    }
                }
            }

            for (int i = 0; i < 3; i++) {
                if (pieces[i] == null || i == dragging) continue;
                float small = cell * 0.45f, slot = w / 3f;
                float x = slot * i + (slot - width(pieces[i]) * small) / 2f;
                drawPiece(canvas, pieces[i], x, trayTop, small, pieceColors[i]);
                if (pieceCracker[i] >= 0) {
                    int[] b = pieces[i][pieceCracker[i]];
                    mark(canvas, x + b[1] * small, trayTop + b[0] * small, small);
                }
            }

            button(canvas, w / 2f, swapY, cell * 3.2f, cell * 0.9f,
                   swaps > 0 ? 0xFFE0577F : 0xFF555066, "Swap (" + swaps + ")");

            if (dragging >= 0) drawDragged(canvas);
            drawEffects(canvas, w);
            canvas.restore();

            if (!gameOver && !anyMoveLeft()) {
                text(canvas, "Jagah nahi! Swap dabayein", w / 2f, swapY - cell * 0.8f, cell * 0.4f, 0xFFFFD166);
            }

            if (gameOver) {
                canvas.drawColor(0xD0000000);
                text(canvas, "Khel Khatam", w / 2f, h * 0.42f, cell, 0xFFFFFFFF);
                text(canvas, "Score " + score, w / 2f, h * 0.42f + cell * 1.1f, cell * 0.6f, 0xFFFFD166);
                text(canvas, "Dobara khelne ke liye chhuyein", w / 2f, h * 0.42f + cell * 2.2f, cell * 0.4f, 0xFFFFFFFF);
            }
        }

        private void drawMenu(Canvas canvas, float w, float h) {
            text(canvas, "PATAKHA GRID", w / 2f, h * 0.28f, w * 0.11f, 0xFFFFFFFF);
            for (int i = 0; i < COLORS.length; i++) {
                float s = w * 0.09f;
                gem(canvas, w / 2f - s * COLORS.length / 2f + i * s, h * 0.32f, s, COLORS[i]);
            }
            button(canvas, w / 2f, h * 0.52f, w * 0.62f, h * 0.08f, 0xFF2AA89B, "Anant");
            button(canvas, w / 2f, h * 0.64f, w * 0.62f, h * 0.08f, 0xFFE0577F, "Safar");
        }

        private void drawDragged(Canvas canvas) {
            int[][] p = pieces[dragging];
            int color = pieceColors[dragging];
            float left = dragLeft(p), top = dragTop(p);
            int row = Math.round((top - boardTop) / cell);
            int col = Math.round((left - boardLeft) / cell);

            if (fits(p, row, col)) {
                // Light up the lines that this move would clear
                for (int[] b : p) board[row + b[0]][col + b[1]] = color;
                for (int i = 0; i < N; i++) {
                    boolean fullRow = true, fullCol = true;
                    for (int j = 0; j < N; j++) {
                        if (board[i][j] == 0) fullRow = false;
                        if (board[j][i] == 0) fullCol = false;
                    }
                    if (fullRow) round(canvas, boardLeft, boardTop + i * cell, boardLeft + N * cell,
                                       boardTop + (i + 1) * cell, 0x88FFFFFF);
                    if (fullCol) round(canvas, boardLeft + i * cell, boardTop, boardLeft + (i + 1) * cell,
                                       boardTop + N * cell, 0x88FFFFFF);
                }
                for (int[] b : p) board[row + b[0]][col + b[1]] = 0;
                drawPiece(canvas, p, boardLeft + col * cell, boardTop + row * cell, cell,
                          (color & 0x00FFFFFF) | 0x55000000);
            }
            drawPiece(canvas, p, left, top, cell, color);
            if (pieceCracker[dragging] >= 0) {
                int[] b = p[pieceCracker[dragging]];
                mark(canvas, left + b[1] * cell, top + b[0] * cell, cell);
            }
        }

        private void drawEffects(Canvas canvas, float w) {
            boolean moving = false;
            long since = SystemClock.uptimeMillis() - blastStart;
            if (since < 450) {
                float t = since / 450f;
                int alpha = (int) (255 * (1 - t));
                for (int[] f : flashes) {
                    float cx = boardLeft + (f[1] + 0.5f) * cell, cy = boardTop + (f[0] + 0.5f) * cell;
                    float half = cell * 0.5f * (1 - t * 0.6f);
                    round(canvas, cx - half, cy - half, cx + half, cy + half, (alpha << 24) | 0x00FFFFFF);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(cell * 0.08f);
                    paint.setColor((alpha << 24) | 0x00FFD166);
                    canvas.drawCircle(cx, cy, cell * (0.3f + t), paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                moving = true;
            }

            Iterator<Spark> it = sparks.iterator();
            while (it.hasNext()) {
                Spark s = it.next();
                s.x += s.vx;
                s.y += s.vy;
                s.vy += cell * 0.012f;
                s.life -= 0.03f;
                if (s.life <= 0) {
                    it.remove();
                    continue;
                }
                paint.setColor((s.color & 0x00FFFFFF) | ((int) (s.life * 255) << 24));
                canvas.drawCircle(s.x, s.y, cell * 0.12f * s.life, paint);
                moving = true;
            }

            long age = SystemClock.uptimeMillis() - bannerStart;
            if (!banner.isEmpty() && age < 1100) {
                float y = boardTop + cell * 4 - age * cell / 1100f;
                int alpha = age < 700 ? 255 : (int) (255 * (1100 - age) / 400);
                paint.setShadowLayer(12, 0, 4, 0xFF000000);
                text(canvas, banner, w / 2f, y, cell * 1.1f, (alpha << 24) | 0x00FFD166);
                text(canvas, subBanner, w / 2f, y + cell * 0.8f, cell * 0.55f, (alpha << 24) | 0x00FFFFFF);
                paint.clearShadowLayer();
                moving = true;
            }
            if (moving) postInvalidateOnAnimation();
        }

        private void text(Canvas canvas, String value, float x, float y, float size, int color) {
            paint.setColor(color);
            paint.setTextSize(size);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(value, x, y, paint);
        }

        private void round(Canvas canvas, float left, float top, float right, float bottom, int color) {
            paint.setColor(color);
            rect.set(left, top, right, bottom);
            float radius = cell * 0.14f;
            canvas.drawRoundRect(rect, radius, radius, paint);
        }

        private void button(Canvas canvas, float cx, float cy, float bw, float bh, int color, String label) {
            round(canvas, cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2, color);
            text(canvas, label, cx, cy + bh * 0.17f, bh * 0.48f, 0xFFFFFFFF);
        }

        // A round "jewel" tile with a soft highlight
        private void gem(Canvas canvas, float x, float y, float size, int color) {
            float gap = size * 0.05f;
            paint.setColor(color);
            rect.set(x + gap, y + gap, x + size - gap, y + size - gap);
            canvas.drawRoundRect(rect, size * 0.3f, size * 0.3f, paint);
            paint.setColor((color >>> 24) == 0xFF ? 0x66FFFFFF : 0x22FFFFFF);
            canvas.drawCircle(x + size * 0.34f, y + size * 0.32f, size * 0.12f, paint);
        }

        // A patakha: dark shell with a fuse and a spark
        private void mark(Canvas canvas, float x, float y, float size) {
            paint.setColor(0xFF2A1420);
            canvas.drawCircle(x + size * 0.48f, y + size * 0.58f, size * 0.24f, paint);
            paint.setStrokeWidth(size * 0.07f);
            canvas.drawLine(x + size * 0.56f, y + size * 0.4f, x + size * 0.7f, y + size * 0.24f, paint);
            paint.setColor(0xFFFFF27A);
            canvas.drawCircle(x + size * 0.72f, y + size * 0.22f, size * 0.1f, paint);
        }

        private void drawPiece(Canvas canvas, int[][] p, float x, float y, float size, int color) {
            for (int[] b : p) gem(canvas, x + b[1] * size, y + b[0] * size, size, color);
        }

        // ---------- Touch ----------

        private int width(int[][] p) {
            int max = 0;
            for (int[] b : p) max = Math.max(max, b[1] + 1);
            return max;
        }

        private int height(int[][] p) {
            int max = 0;
            for (int[] b : p) max = Math.max(max, b[0] + 1);
            return max;
        }

        private float dragLeft(int[][] p) {
            return dragX - width(p) * cell / 2f;
        }

        // The piece floats above the finger so that it stays visible
        private float dragTop(int[][] p) {
            return dragY - height(p) * cell - cell;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            dragX = e.getX();
            dragY = e.getY();
            float w = getWidth(), h = getHeight();

            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (menu) {
                        if (Math.abs(dragX - w / 2f) < w * 0.31f) {
                            if (Math.abs(dragY - h * 0.52f) < h * 0.04f) start(CLASSIC);
                            else if (Math.abs(dragY - h * 0.64f) < h * 0.04f) start(STAGE);
                        }
                    } else if (gameOver) {
                        start(mode);
                    } else if (dragX < cell * 2.2f && Math.abs(dragY - h * 0.07f) < cell * 0.6f) {
                        menu = true;
                    } else if (Math.abs(dragY - swapY) < cell * 0.55f && Math.abs(dragX - w / 2f) < cell * 1.7f) {
                        if (swaps > 0) {
                            swaps--;
                            deal(false);
                            checkOver();
                        }
                    } else if (dragY >= trayTop - cell * 0.5f && dragY < trayTop + cell * 2.7f) {
                        int i = Math.max(0, Math.min(2, (int) (dragX / (w / 3f))));
                        if (pieces[i] != null) dragging = i;
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    if (dragging >= 0) {
                        int[][] p = pieces[dragging];
                        int row = Math.round((dragTop(p) - boardTop) / cell);
                        int col = Math.round((dragLeft(p) - boardLeft) / cell);
                        if (fits(p, row, col)) place(row, col);
                        dragging = -1;
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                    dragging = -1;
                    break;
            }
            invalidate();
            return true;
        }
    }
}
