package com.example.gridburst;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Bundle;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Locale;
import java.util.Random;

public class MainActivity extends Activity {

    private GameView game;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        game = new GameView(this);
        setContentView(game);
    }

    @Override
    public void onBackPressed() {
        if (!game.back()) super.onBackPressed();
    }

    @Override
    protected void onPause() {
        game.setActive(false);
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        game.setActive(true);
    }

    @Override
    protected void onDestroy() {
        game.release();
        super.onDestroy();
    }

    static class Spark {
        float x, y, vx, vy, life = 1f, size;
        int color;
    }

    // Sounds are generated in code, so the game needs no audio files
    static class Sounds {
        private static final int RATE = 44100;
        final AudioTrack drop = make(knock());
        final AudioTrack over = make(gameOver());
        final AudioTrack again = make(again());
        final AudioTrack blast = make(explosion(0.55, 1));
        // 0 Good, 1 Great, 2 Perfect, 3 Excellent, 4 Unbelievable, 5 Unexpected
        final AudioTrack[] praise = {
            make(good()), make(great()), make(perfect()),
            make(excellent()), make(unbelievable()), make(unexpected())
        };

        // Adds a note that can slide from one pitch to another
        private static void note(double[] mix, double at, double length, double from, double to, double loud) {
            int start = (int) (RATE * at), count = (int) (RATE * length);
            double phase = 0;
            for (int i = 0; i < count && start + i < mix.length; i++) {
                double t = i / (double) count;
                phase += 2 * Math.PI * (from + (to - from) * t) / RATE;
                double fade = Math.min(1, i / 120.0) * Math.exp(-3.5 * t);
                mix[start + i] += loud * fade * (Math.sin(phase) + 0.12 * Math.sin(2 * phase));
            }
        }

        private static double[] under(short[] boom, double seconds, double loud) {
            double[] mix = new double[(int) (RATE * seconds)];
            for (int i = 0; i < mix.length && i < boom.length; i++) mix[i] = loud * boom[i] / 30000.0;
            return mix;
        }

        // Two soft bubbles
        private static short[] good() {
            double[] mix = under(explosion(0.45, 8), 0.6, 0.65);
            note(mix, 0.05, 0.15, 500, 900, 0.4);
            note(mix, 0.17, 0.3, 750, 1300, 0.4);
            return pcm(mix);
        }

        // A blast with a rising pair of bells
        private static short[] great() {
            double[] mix = under(explosion(0.5, 1), 0.7, 0.7);
            note(mix, 0.08, 0.3, 784, 784, 0.3);
            note(mix, 0.2, 0.45, 1047, 1047, 0.3);
            return pcm(mix);
        }

        // Glassy sparkle
        private static short[] perfect() {
            double[] mix = under(explosion(0.55, 3), 1.0, 0.65);
            double[] notes = {523, 784, 1047, 1319, 1568};
            for (int i = 0; i < notes.length; i++)
                note(mix, 0.08 + i * 0.07, 0.4, notes[i], notes[i], 0.24);
            return pcm(mix);
        }

        // A short fanfare
        private static short[] excellent() {
            double[] mix = under(explosion(0.8, 4), 1.3, 0.7);
            note(mix, 0.05, 0.18, 523, 523, 0.3);
            note(mix, 0.2, 0.18, 659, 659, 0.3);
            note(mix, 0.35, 0.18, 784, 784, 0.3);
            for (double f : new double[]{1047, 1319, 1568}) note(mix, 0.52, 0.75, f, f, 0.18);
            return pcm(mix);
        }

        // Double boom, rising sweep and a big chord
        private static short[] unbelievable() {
            double[] mix = under(explosion(1.0, 5), 1.9, 0.75);
            short[] second = explosion(1.0, 6);
            int at = (int) (RATE * 0.45);
            for (int i = 0; i < second.length && at + i < mix.length; i++) mix[at + i] += 0.6 * second[i] / 30000.0;
            note(mix, 0, 0.6, 262, 1047, 0.2);
            for (double f : new double[]{262, 523, 784, 1047, 1319}) note(mix, 0.6, 1.25, f, f, 0.13);
            return pcm(mix);
        }

        // A surprise whistle that drops, then booms
        private static short[] unexpected() {
            double[] mix = new double[(int) (RATE * 1.4)];
            note(mix, 0, 0.3, 392, 784, 0.3);
            short[] boom = explosion(0.95, 2);
            int at = (int) (RATE * 0.3);
            for (int i = 0; i < boom.length && at + i < mix.length; i++) mix[at + i] += boom[i] / 30000.0;
            note(mix, 0.65, 0.5, 600, 1500, 0.25);
            return pcm(mix);
        }

        // A soft musical "pop", like a wooden xylophone
        private static short[] knock() {
            double[] mix = new double[RATE / 4];
            for (int i = 0; i < mix.length; i++) {
                double t = i / (double) RATE;
                double start = Math.min(1, t * 400);
                mix[i] = start * (0.42 * Math.sin(2 * Math.PI * 659 * t) * Math.exp(-18 * t)
                        + 0.16 * Math.sin(2 * Math.PI * 988 * t) * Math.exp(-24 * t)
                        + 0.07 * Math.sin(2 * Math.PI * 2637 * t) * Math.exp(-70 * t));
            }
            return pcm(mix);
        }

        // Happy bubble pops running upwards, a soft thump and a bright bell chord
        private static short[] explosion(double seconds, int seed) {
            double[] mix = new double[(int) (RATE * (seconds + 0.3))];
            double phase = 0;
            for (int i = 0; i < mix.length; i++) {
                double t = i / (double) RATE;
                phase += 2 * Math.PI * (90 + 90 * Math.exp(-20 * t)) / RATE;
                mix[i] = 0.3 * Math.min(1, t * 200) * Math.sin(phase) * Math.exp(-16 * t);
            }
            double key = Math.pow(2, (seed % 3) / 12.0);
            double[] pops = {392, 494, 587, 784, 988};
            for (int n = 0; n < pops.length; n++)
                note(mix, n * 0.04, 0.09, pops[n] * key, pops[n] * key * 1.5, 0.24);
            double[] chord = {1047, 1319, 1568};
            for (int n = 0; n < chord.length; n++) bell(mix, 0.19 + n * 0.02, chord[n] * key, 0.15);
            return pcm(mix);
        }

        // "Oh no!": a heavy thud, then "too too toooo" sliding and wobbling down
        private static short[] gameOver() {
            double[] mix = new double[(int) (RATE * 2.1)];
            note(mix, 0, 0.35, 160, 55, 0.7);
            note(mix, 0.3, 0.24, 466, 440, 0.45);
            note(mix, 0.58, 0.24, 415, 392, 0.45);
            double phase = 0;
            int from = (int) (RATE * 0.88);
            for (int i = 0; from + i < mix.length; i++) {
                double t = i / (double) RATE;
                double pitch = 370 - 150 * t / 1.2 + 14 * Math.sin(2 * Math.PI * 7 * t);
                phase += 2 * Math.PI * pitch / RATE;
                double fade = Math.min(1, t * 80) * Math.max(0, 1 - t / 1.2);
                mix[from + i] += 0.5 * fade * (Math.sin(phase) + 0.3 * Math.sin(2 * phase));
            }
            return pcm(mix);
        }

        // A bright "come on, try again" when the buttons appear
        private static short[] again() {
            double[] mix = new double[(int) (RATE * 0.8)];
            bell(mix, 0, 523, 0.25);
            bell(mix, 0.1, 659, 0.25);
            bell(mix, 0.2, 1047, 0.3);
            return pcm(mix);
        }

        private static void bell(double[] mix, double at, double pitch, double loud) {
            int start = (int) (RATE * at);
            for (int i = 0; start + i < mix.length; i++) {
                double t = i / (double) RATE;
                double ring = Math.min(1, t * 250) * Math.exp(-7 * t);
                mix[start + i] += loud * ring * (Math.sin(2 * Math.PI * pitch * t)
                        + 0.18 * Math.sin(4 * Math.PI * pitch * t) * Math.exp(-10 * t));
            }
        }

        private static short[] pcm(double[] mix) {
            double peak = 0.001;
            for (double v : mix) peak = Math.max(peak, Math.abs(v));
            short[] out = new short[mix.length];
            for (int i = 0; i < mix.length; i++) {
                double fade = Math.min(1, Math.min(i / 80.0, (mix.length - i) / 900.0));
                out[i] = (short) (mix[i] / peak * fade * 24000);
            }
            return out;
        }

        // A calm 8-bar loop: soft bass, plucked chords and a little melody
        static short[] music() {
            double beat = 0.6;
            double[] mix = new double[(int) (RATE * beat * 32)];
            double[][] chords = {
                {261.6, 329.6, 392.0}, {220.0, 261.6, 329.6}, {174.6, 220.0, 261.6}, {196.0, 246.9, 293.7},
                {261.6, 329.6, 392.0}, {164.8, 196.0, 246.9}, {174.6, 220.0, 261.6}, {196.0, 246.9, 293.7}
            };
            double[] tune = {
                659, 0, 784, 659,   523, 587, 659, 0,   698, 0, 880, 698,   587, 0, 494, 587,
                784, 0, 659, 523,   494, 587, 659, 0,   523, 698, 880, 784, 587, 0, 0, 0
            };
            for (int bar = 0; bar < 8; bar++) {
                pluck(mix, bar * 4 * beat, chords[bar][0] / 2, 0.30, 1.6);
                pluck(mix, (bar * 4 + 2) * beat, chords[bar][0] / 2, 0.22, 1.6);
                for (int step = 0; step < 8; step++)
                    pluck(mix, (bar * 4 + step * 0.5) * beat, chords[bar][step % 3], 0.09, 4);
            }
            for (int i = 0; i < tune.length; i++)
                if (tune[i] > 0) pluck(mix, i * beat, tune[i], 0.13, 3.5);
            return pcm(mix);
        }

        private static void pluck(double[] mix, double at, double pitch, double loud, double fade) {
            int start = (int) (RATE * at), count = (int) (RATE * 1.0);
            for (int i = 0; i < count && start + i < mix.length; i++) {
                double t = i / (double) RATE;
                double ring = Math.min(1, t * 120) * Math.exp(-fade * t) * Math.min(1, (count - i) / 2000.0);
                mix[start + i] += loud * ring * Math.sin(2 * Math.PI * pitch * t);
            }
        }

        static AudioTrack make(short[] data) {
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

        static void play(AudioTrack track) {
            if (track == null || track.getState() != AudioTrack.STATE_INITIALIZED) return;
            track.stop();
            track.reloadStaticData();
            track.play();
        }
    }

    static class GameView extends View {
        private static final int N = 8;
        private static final int LEVELS = 50;
        private static final int MENU = 0, MAP = 1, PLAY = 2;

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
            0xFFFF3D6E, 0xFFFF8A1F, 0xFFFFD21F, 0xFF2ED158, 0xFF17C8E8, 0xFF9B5CFF
        };

        private static final String[] WORDS = {
            "Good", "Great", "Perfect", "Excellent", "Unbelievable", "Unexpected"
        };
        private static final int[] WORD_COLORS = {
            0xFF7CFF9B, 0xFFFFE14D, 0xFF4DE8FF, 0xFFFF9F2E, 0xFFFF4FD8, 0xFFFF5A4D
        };
        private int praiseTier;
        private final Path path = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final ArrayList<Spark> sparks = new ArrayList<>();
        private final ArrayList<int[]> flashes = new ArrayList<>();   // cleared cells
        private final Sounds sounds = new Sounds();
        private AudioTrack music;
        private boolean musicOn, soundOn, buzzOn, settingsOpen, active = true;
        private TextToSpeech voice;
        private boolean voiceReady;

        private final int[][] board = new int[N][N];      // 0 = empty, else color
        private final boolean[][] bomb = new boolean[N][N];
        private final boolean[][] star = new boolean[N][N];  // blocks a level asks you to clear
        private final int[][][] pieces = new int[3][][];
        private final int[] pieceColors = new int[3];
        private final int[] pieceBomb = new int[3];       // which cell holds a bomb, or -1

        private int screen = MENU;
        private boolean levelMode, gameOver, levelWon;
        private int level = 1, combo, swaps, moves, starsLeft, starsTotal, earned, blown;
        private long score, best;
        private float shownScore;
        private int dragging = -1, finger;
        private int[] spot;
        private int returning = -1;
        private long overStart, startBest;
        private float returnX, returnY;
        private long returnStart;
        private final ArrayList<Integer> beams = new ArrayList<>();   // rows 0-7, columns 8-15
        private float dragX, dragY;
        private float cell, boardLeft, boardTop, trayTop, swapY;
        private float shake;
        private long lastFrame, blastStart, bannerStart, dropStart;
        private int[][] dropped;
        private String banner = "", subBanner = "";
        private LinearGradient sky;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("gridburst", Context.MODE_PRIVATE);
            musicOn = prefs.getInt("music", 1) == 1;
            soundOn = prefs.getInt("sound", 1) == 1;
            buzzOn = prefs.getInt("buzz", 1) == 1;
            // The tune takes a moment to build, so it is made in the background
            new Thread(() -> {
                short[] data = Sounds.music();
                post(() -> {
                    music = Sounds.make(data);
                    if (music == null) return;
                    music.setLoopPoints(0, data.length, -1);
                    music.setVolume(0.35f);
                    updateMusic();
                });
            }).start();
            voice = new TextToSpeech(context, status -> {
                if (status == TextToSpeech.SUCCESS && voice != null) {
                    voice.setLanguage(Locale.US);
                    voice.setPitch(1.15f);
                    voiceReady = true;
                }
            });
        }

        void setActive(boolean nowActive) {
            active = nowActive;
            updateMusic();
        }

        private void updateMusic() {
            if (music == null) return;
            if (musicOn && active) music.play();
            else music.pause();
        }

        private void buzz(int kind) {
            if (buzzOn) performHapticFeedback(kind);
        }

        void release() {
            if (music != null) music.release();
            music = null;
            if (voice != null) voice.shutdown();
            voice = null;
        }

        boolean back() {
            if (settingsOpen) {
                settingsOpen = false;
                return true;
            }
            if (screen == MENU) return false;
            screen = (screen == PLAY && levelMode) ? MAP : MENU;
            dragging = -1;
            invalidate();
            return true;
        }

        private int unlocked() {
            return Math.min(LEVELS, prefs.getInt("unlocked", 1));
        }

        // ---------- Game logic ----------

        private void reset() {
            for (int r = 0; r < N; r++)
                for (int c = 0; c < N; c++) {
                    board[r][c] = 0;
                    bomb[r][c] = false;
                    star[r][c] = false;
                }
            score = 0;
            shownScore = 0;
            combo = 0;
            moves = 0;
            swaps = 2;
            starsLeft = 0;
            starsTotal = 0;
            gameOver = false;
            levelWon = false;
            dragging = -1;
            returning = -1;
            overStart = 0;
            dropped = null;
            beams.clear();
            banner = "";
            sparks.clear();
            flashes.clear();
            for (int i = 0; i < 3; i++) pieces[i] = null;
            screen = PLAY;
        }

        private void startClassic() {
            reset();
            levelMode = false;
            best = prefs.getLong("top0", 0);
            startBest = best;
            deal(true);
        }

        private void startLevel(int number) {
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
                int color = COLORS[layout.nextInt(COLORS.length)];
                for (int[] b : p) {
                    int r = row + b[0], c = col + b[1];
                    // At most 5 per line, so no line starts out nearly complete
                    if (starsTotal >= wanted || inRow[r] >= 5 || inCol[c] >= 5) continue;
                    board[r][c] = color;
                    star[r][c] = true;
                    bomb[r][c] = level >= 4 && layout.nextInt(12) == 0;
                    inRow[r]++;
                    inCol[c]++;
                    starsTotal++;
                }
            }
            starsLeft = starsTotal;
        }

        // Fills empty slots, or replaces the remaining pieces after a swap
        private void deal(boolean fillEmpty) {
            boolean[] change = new boolean[3];
            for (int i = 0; i < 3; i++) change[i] = fillEmpty || pieces[i] != null;

            int pool = SHAPES.length;
            if (levelMode) pool = Math.min(SHAPES.length, 14 + level / 4);
            for (int i = 0; i < 3; i++)
                if (change[i]) pieceBomb[i] = random.nextInt(7) == 0 ? 0 : -1;

            // Most of the time, pick pieces that reward careful placing
            if (random.nextInt(100) < (levelMode ? 78 - level / 3 : 62)) {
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

        // Plays each new piece on a copy of the board and prefers ones that clear lines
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

        private int touching(int[][] p, int row, int col) {
            int count = 0;
            int[][] sides = {{1,0},{-1,0},{0,1},{0,-1}};
            for (int[] b : p) {
                for (int[] d : sides) {
                    int r = row + b[0] + d[0], c = col + b[1] + d[1];
                    if (r < 0 || r >= N || c < 0 || c >= N || board[r][c] != 0) count++;
                }
            }
            return count;
        }

        private double rate(int[][] p, int row, int col) {
            int[][] saved = new int[N][];
            for (int r = 0; r < N; r++) saved[r] = board[r].clone();

            double value = touching(p, row, col) * 5 + p.length;
            for (int[] b : p) board[row + b[0]][col + b[1]] = 1;
            for (int i = 0; i < N; i++) {
                boolean fullRow = true, fullCol = true;
                for (int j = 0; j < N; j++) {
                    if (board[i][j] == 0) fullRow = false;
                    if (board[j][i] == 0) fullCol = false;
                }
                for (int j = 0; j < N; j++) {
                    if (fullRow && star[i][j]) value += 30;
                    if (fullCol && star[j][i]) value += 30;
                }
            }
            int lines = removeFull();
            value += lines * 100;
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
            dropped = new int[p.length][];
            for (int i = 0; i < p.length; i++) {
                int r = row + p[i][0], c = col + p[i][1];
                board[r][c] = pieceColors[dragging];
                bomb[r][c] = pieceBomb[dragging] == i;
                dropped[i] = new int[]{r, c};
            }
            dropStart = SystemClock.uptimeMillis();
            pieces[dragging] = null;
            moves++;
            score += p.length * 10;
            buzz(HapticFeedbackConstants.VIRTUAL_KEY);

            flashes.clear();
            beams.clear();
            int lines = clearLines();
            if (lines > 0) {
                combo++;
                long bonus = 100L * lines * lines * combo + 150L * blown * combo;
                boolean allClear = isEmpty();
                if (allClear) bonus += 3000L * combo;
                score += bonus;

                // By lines cleared together: 2 Good, 3 Great, 4 Perfect, 5 or more Excellent.
                // By turns in a row: 3 Excellent, 4 Unbelievable, 5 or more Unexpected.
                int tier = Math.min(3, lines - 2);
                if (allClear) tier = Math.max(tier, 3);
                if (combo >= 3) tier = Math.max(tier, Math.min(5, combo));
                String detail = "+" + bonus + (combo > 1 ? "   Combo x" + combo : "");
                if (tier >= 0) praise(tier, detail);
                else {
                    show("", detail);
                    play(sounds.blast);
                }
                shake = cell * (lines > 1 || blown > 0 || allClear ? 0.3f : 0.14f);
                buzz(HapticFeedbackConstants.LONG_PRESS);
            } else {
                combo = 0;
                play(sounds.drop);
            }

            if (!levelMode && score > best) {
                best = score;
                prefs.edit().putLong("top0", best).apply();
            }
            if (levelMode && starsLeft == 0) {
                win();
                return;
            }
            if (pieces[0] == null && pieces[1] == null && pieces[2] == null) deal(true);
            gameOver = !anyMoveLeft() && swaps == 0;
        }

        private void win() {
            levelWon = true;
            int par = 6 + starsTotal / 2;
            earned = moves <= par ? 3 : moves <= par * 2 ? 2 : 1;
            SharedPreferences.Editor edit = prefs.edit();
            if (earned > prefs.getInt("stars" + level, 0)) edit.putInt("stars" + level, earned);
            if (level < LEVELS && level + 1 > unlocked()) edit.putInt("unlocked", level + 1);
            edit.apply();
        }

        // Clears full lines. A cleared bomb also takes its neighbours, in a chain.
        private int clearLines() {
            boolean[][] gone = new boolean[N][N];
            ArrayList<int[]> queue = new ArrayList<>();
            int lines = 0;
            for (int i = 0; i < N; i++) {
                boolean fullRow = true, fullCol = true;
                for (int j = 0; j < N; j++) {
                    if (board[i][j] == 0) fullRow = false;
                    if (board[j][i] == 0) fullCol = false;
                }
                if (fullRow) {
                    lines++;
                    beams.add(i);
                }
                if (fullCol) {
                    lines++;
                    beams.add(N + i);
                }
                for (int j = 0; j < N; j++) {
                    if (fullRow && !gone[i][j]) {
                        gone[i][j] = true;
                        queue.add(new int[]{i, j});
                    }
                    if (fullCol && !gone[j][i]) {
                        gone[j][i] = true;
                        queue.add(new int[]{j, i});
                    }
                }
            }
            blown = 0;
            for (int i = 0; i < queue.size(); i++) {
                int[] q = queue.get(i);
                if (!bomb[q[0]][q[1]]) continue;
                for (int r = Math.max(0, q[0] - 1); r <= Math.min(N - 1, q[0] + 1); r++) {
                    for (int c = Math.max(0, q[1] - 1); c <= Math.min(N - 1, q[1] + 1); c++) {
                        if (gone[r][c] || board[r][c] == 0) continue;
                        gone[r][c] = true;
                        blown++;
                        queue.add(new int[]{r, c});
                    }
                }
            }
            for (int[] q : queue) {
                int r = q[0], c = q[1];
                burst(r, c, board[r][c]);
                flashes.add(new int[]{r, c, board[r][c],
                        35 * (Math.abs(r - dropped[0][0]) + Math.abs(c - dropped[0][1]))});
                if (star[r][c]) starsLeft--;
                board[r][c] = 0;
                bomb[r][c] = false;
                star[r][c] = false;
            }
            return lines;
        }

        private void burst(int r, int c, int color) {
            for (int i = 0; i < 4; i++) {
                Spark s = new Spark();
                s.x = boardLeft + (c + 0.5f) * cell;
                s.y = boardTop + (r + 0.5f) * cell;
                s.vx = (random.nextFloat() - 0.5f) * cell * 14;
                s.vy = (random.nextFloat() - 0.7f) * cell * 14;
                s.size = cell * (0.1f + random.nextFloat() * 0.18f);
                s.color = color;
                sparks.add(s);
            }
        }

        private void play(AudioTrack track) {
            if (soundOn) Sounds.play(track);
        }

        private void show(String word, String detail) {
            praiseTier = 0;
            banner = word;
            subBanner = detail;
            bannerStart = SystemClock.uptimeMillis();
        }

        private void praise(int tier, String detail) {
            show(WORDS[tier] + "!", detail);
            praiseTier = tier;
            play(sounds.praise[tier]);
            say(WORDS[tier]);
        }

        // The voice comes in just after the music hits
        private void say(String word) {
            if (!soundOn) return;
            postDelayed(() -> {
                if (!voiceReady || voice == null) return;
                voice.setPitch(1.55f);
                voice.setSpeechRate(1.15f);
                voice.speak(word + "!", TextToSpeech.QUEUE_FLUSH, null, "praise");
            }, 420);
        }

        // ---------- Drawing ----------

        @Override
        protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            cell = Math.min(w * 0.95f / N, h * 0.50f / N);
            boardLeft = (w - cell * N) / 2f;
            boardTop = h * 0.22f;
            trayTop = boardTop + cell * N + cell * 0.55f;
            swapY = Math.min(h - cell * 0.9f, trayTop + cell * 3.3f);
            sky = new LinearGradient(0, 0, 0, h, 0xFF123A6B, 0xFF0B7A75, Shader.TileMode.CLAMP);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            long now = SystemClock.uptimeMillis();
            float dt = Math.min(0.05f, (now - lastFrame) / 1000f);
            lastFrame = now;
            drawBackground(canvas, w, h, now);

            if (screen == MENU) drawMenu(canvas, w, h, now);
            else if (screen == MAP) drawMap(canvas, w, h);
            else drawGame(canvas, w, h, now, dt);

            if (screen != MAP) gear(canvas, gearX(), h * 0.07f, w * 0.05f);
            if (settingsOpen) drawSettings(canvas, w, h);

            postInvalidateOnAnimation();   // keeps every animation smooth
        }

        private void drawBackground(Canvas canvas, float w, float h, long now) {
            paint.setShader(sky);
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // Big soft lights drifting slowly
            for (int i = 0; i < 14; i++) {
                float radius = w * (0.05f + (i % 4) * 0.03f);
                float x = (i * 0.618f % 1f) * w + (float) Math.sin(now / 3200.0 + i) * w * 0.05f;
                float travel = h + radius * 2;
                float y = travel - ((now * (0.008f + (i % 3) * 0.004f) + i * travel / 14f) % travel) - radius;
                paint.setColor((COLORS[i % COLORS.length] & 0x00FFFFFF) | 0x12000000);
                canvas.drawCircle(x, y, radius, paint);
                canvas.drawCircle(x, y, radius * 0.6f, paint);
            }
        }

        private void drawMenu(Canvas canvas, float w, float h, long now) {
            paint.setColor(0x14FFFFFF);
            for (int i = 3; i >= 1; i--) canvas.drawCircle(w / 2f, h * 0.19f, w * 0.17f * i, paint);
            logo(canvas, "BLASTER", w / 2f, h * 0.14f, w * 0.16f, now);
            logo(canvas, "BLOCK", w / 2f, h * 0.23f, w * 0.19f, now + 900);
            float s = w * 0.11f;
            for (int i = 0; i < COLORS.length; i++) {
                float bounce = (float) Math.abs(Math.sin(now / 420.0 + i * 0.5)) * s * 0.35f;
                tile(canvas, w / 2f - s * 3 + i * s, h * 0.33f - bounce, s, COLORS[i], 255);
            }
            float beat = 1 + 0.025f * (float) Math.sin(now / 350.0);
            button(canvas, w / 2f, h * 0.50f, w * 0.68f * beat, h * 0.09f * beat, 0xFFFF8A1F, "CLASSIC");
            button(canvas, w / 2f, h * 0.63f, w * 0.68f, h * 0.09f, 0xFF2ED158, "LEVELS");
        }

        // Big bouncing letters in different colors with a dark outline
        private void logo(Canvas canvas, String word, float cx, float y, float size, long now) {
            paint.setTextSize(size);
            float step = size * 0.78f, x = cx - step * (word.length() - 1) / 2f;
            float edge = size * 0.05f;
            for (int i = 0; i < word.length(); i++) {
                String letter = word.substring(i, i + 1);
                float up = (float) Math.sin(now / 300.0 + i * 0.6) * size * 0.05f;
                for (int dx = -1; dx <= 1; dx++)
                    for (int dy = -1; dy <= 1; dy++)
                        text(canvas, letter, x + i * step + dx * edge, y + up + dy * edge, size, 0xFF1B0F4A);
                text(canvas, letter, x + i * step, y + up + edge * 2, size, 0xFF1B0F4A);
                text(canvas, letter, x + i * step, y + up, size, COLORS[i % COLORS.length]);
            }
        }

        // Top right on the first screen, top middle while playing
        private float gearX() {
            return screen == MENU ? getWidth() * 0.89f : getWidth() * 0.5f;
        }

        private void gear(Canvas canvas, float cx, float cy, float r) {
            paint.setColor(0xFFFFFFFF);
            for (int i = 0; i < 8; i++)
                canvas.drawCircle(cx + (float) Math.cos(i * Math.PI / 4) * r * 0.85f,
                                  cy + (float) Math.sin(i * Math.PI / 4) * r * 0.85f, r * 0.24f, paint);
            canvas.drawCircle(cx, cy, r * 0.8f, paint);
            paint.setColor(0xFF1D5C8F);
            canvas.drawCircle(cx, cy, r * 0.34f, paint);
        }

        private void drawSettings(Canvas canvas, float w, float h) {
            box(canvas, 0, 0, w, h, 0xD0060D1F);
            box(canvas, w * 0.08f, h * 0.26f, w * 0.92f, h * 0.76f, 0xFF35D0C0);
            box(canvas, w * 0.095f, h * 0.268f, w * 0.905f, h * 0.752f, 0xFF14305A);
            text(canvas, "SETTINGS", w / 2f, h * 0.34f, w * 0.09f, 0xFFFFFFFF);
            toggle(canvas, w, h * 0.42f, "MUSIC", musicOn);
            toggle(canvas, w, h * 0.52f, "SOUND", soundOn);
            toggle(canvas, w, h * 0.62f, "VIBRATION", buzzOn);
            button(canvas, w / 2f, h * 0.71f, w * 0.40f, h * 0.055f, 0xFF9B5CFF, "CLOSE");
        }

        private void toggle(Canvas canvas, float w, float y, String name, boolean on) {
            button(canvas, w / 2f, y, w * 0.68f, getHeight() * 0.07f, on ? 0xFF2ED158 : 0xFF6B6788,
                   name + (on ? ":  ON" : ":  OFF"));
        }

        private void settingsTap(float w, float h) {
            if (hit(w / 2f, h * 0.42f, w * 0.68f, h * 0.07f)) musicOn = !musicOn;
            else if (hit(w / 2f, h * 0.52f, w * 0.68f, h * 0.07f)) soundOn = !soundOn;
            else if (hit(w / 2f, h * 0.62f, w * 0.68f, h * 0.07f)) buzzOn = !buzzOn;
            else if (hit(w / 2f, h * 0.71f, w * 0.40f, h * 0.06f)) settingsOpen = false;
            else return;
            prefs.edit().putInt("music", musicOn ? 1 : 0).putInt("sound", soundOn ? 1 : 0)
                    .putInt("buzz", buzzOn ? 1 : 0).apply();
            updateMusic();
            play(sounds.drop);
        }

        private float mapSize() {
            return Math.min(getWidth() * 0.18f, getHeight() * 0.077f);
        }

        private void drawMap(Canvas canvas, float w, float h) {
            backButton(canvas, h);
            text(canvas, "LEVELS", w / 2f, h * 0.085f, w * 0.08f, 0xFFFFFFFF);
            float size = mapSize(), left = (w - size * 5) / 2f, top = h * 0.13f;
            int open = unlocked();
            for (int i = 0; i < LEVELS; i++) {
                float x = left + (i % 5) * size, y = top + (i / 5) * size;
                boolean available = i < open;
                tile(canvas, x + size * 0.04f, y + size * 0.04f, size * 0.92f,
                     available ? COLORS[(i / 5) % COLORS.length] : 0xFF4B4B6A, 255);
                text(canvas, String.valueOf(i + 1), x + size / 2, y + size * 0.55f, size * 0.36f,
                     available ? 0xFFFFFFFF : 0xFF9A9AB8);
                int won = prefs.getInt("stars" + (i + 1), 0);
                if (won > 0) text(canvas, "★★★".substring(0, won), x + size / 2, y + size * 0.84f,
                                  size * 0.22f, 0xFFFFFFFF);
            }
        }

        private void drawGame(Canvas canvas, float w, float h, long now, float dt) {
            canvas.save();
            if (shake > 1) {
                canvas.translate((random.nextFloat() - 0.5f) * shake, (random.nextFloat() - 0.5f) * shake);
                shake *= (float) Math.pow(0.0005, dt);
            }

            backButton(canvas, h);
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 1) shownScore = score;
            paint.setShadowLayer(8, 0, 4, 0x80000000);
            text(canvas, String.valueOf((long) shownScore), w / 2f, boardTop - cell * 1.15f, cell * 1.1f, 0xFFFFFFFF);
            paint.clearShadowLayer();

            if (levelMode) {
                text(canvas, "LEVEL " + level, w - cell * 1.5f, h * 0.07f + cell * 0.14f, cell * 0.4f, 0xFFFFE066);
                float left = w * 0.18f, right = w * 0.82f, top = boardTop - cell * 0.85f;
                box(canvas, left, top, right, top + cell * 0.5f, 0x80000000);
                float done = starsTotal == 0 ? 0 : (starsTotal - starsLeft) / (float) starsTotal;
                box(canvas, left, top, left + (right - left) * done, top + cell * 0.5f, 0xFF2ED158);
                text(canvas, "Clear the ★ blocks: " + starsLeft + " left", w / 2f, top + cell * 0.37f,
                     cell * 0.32f, 0xFFFFFFFF);
            } else {
                text(canvas, "BEST " + best, w - cell * 1.6f, h * 0.07f + cell * 0.14f, cell * 0.4f, 0xFFFFE066);
            }

            box(canvas, boardLeft - cell * 0.1f, boardTop - cell * 0.1f,
                boardLeft + cell * N + cell * 0.1f, boardTop + cell * N + cell * 0.1f, 0xFFFFFFFF);
            box(canvas, boardLeft, boardTop, boardLeft + cell * N, boardTop + cell * N, 0xFF10243F);
            for (int r = 0; r < N; r++) {
                for (int c = 0; c < N; c++) {
                    float x = boardLeft + c * cell, y = boardTop + r * cell;
                    if (board[r][c] == 0) {
                        box(canvas, x + 2, y + 2, x + cell - 2, y + cell - 2, 0xFF0A1830);
                    } else {
                        if (gameOver && overStart > 0) {
                            // Time since this block let go; lower rows drop first
                            float t = (now - (overStart - 900) - (N - 1 - r) * 70 - c * 20) / 1000f;
                            if (t > 0) {
                                float fx = x + (c - 3.5f) * cell * 0.5f * t, fy = y + cell * (22 * t * t - 5 * t);
                                box(canvas, x + 2, y + 2, x + cell - 2, y + cell - 2, 0xFF0A1830);
                                if (fy < getHeight()) tile(canvas, fx, fy, cell, board[r][c], 255);
                                continue;
                            }
                        }
                        tile(canvas, x, y, cell, board[r][c], 255);
                        if (star[r][c]) text(canvas, "★", x + cell / 2, y + cell * 0.7f, cell * 0.55f, 0xFFFFFFFF);
                        if (bomb[r][c]) bombMark(canvas, x, y, cell);
                    }
                }
            }
            // A quick white flash where the last piece landed
            if (dropped != null && now - dropStart < 180) {
                int alpha = (int) (150 * (1 - (now - dropStart) / 180f));
                for (int[] d : dropped) {
                    float x = boardLeft + d[1] * cell, y = boardTop + d[0] * cell;
                    box(canvas, x, y, x + cell, y + cell, (alpha << 24) | 0x00FFFFFF);
                }
            }

            float small = cell * 0.52f, slot = w / 3f;
            for (int i = 0; i < 3; i++) {
                if (pieces[i] == null || i == dragging) continue;
                float x = slot * i + (slot - width(pieces[i]) * small) / 2f;
                float t = i == returning ? Math.min(1, (now - returnStart) / 180f) : 1;
                drawPiece(canvas, i, returnX + (x - returnX) * t, returnY + (trayTop - returnY) * t,
                          cell + (small - cell) * t, 255);
            }

            button(canvas, w / 2f, swapY, cell * 3.4f, cell * 0.9f,
                   swaps > 0 ? 0xFFFF3D6E : 0xFF6B6788, "SWAP  " + swaps);

            if (dragging >= 0) drawDragged(canvas);
            drawEffects(canvas, w, now, dt);
            canvas.restore();

            if (!gameOver && !levelWon && !anyMoveLeft())
                text(canvas, "NO SPACE!  Tap SWAP", w / 2f, swapY - cell * 0.75f,
                     cell * (0.55f + 0.05f * (float) Math.sin(now / 120.0)), 0xFFFFE066);
            // No space and no swaps left: play the sound, then pop up the panel
            if (gameOver && overStart == 0) {
                overStart = now + 1700;
                postDelayed(() -> play(sounds.over), 150);
                postDelayed(() -> play(sounds.again), 2950);
                if (!levelMode && score > startBest) postDelayed(() -> praise(3, ""), 3700);
            }
            if (gameOver && now < overStart) {
                float in = Math.min(1, (now - overStart + 1700) / 220f);
                float mid = boardTop + cell * 4, x = w / 2f - w * (1 - in);
                box(canvas, x - w / 2f, mid - cell, x + w / 2f, mid + cell, 0xEEC4163F);
                text(canvas, "OH NO! NO SPACE!", x, mid + cell * 0.22f, w * 0.085f, 0xFFFFFFFF);
            }
            if (gameOver && now >= overStart) drawGameOver(canvas, w, h, now - overStart);
            if (levelWon && now - dropStart > 700) drawResult(canvas, w, h);
        }

        private void drawGameOver(Canvas canvas, float w, float h, long age) {
            box(canvas, 0, 0, w, h, ((int) (215 * Math.min(1, age / 250f)) << 24) | 0x00121046);
            boolean newBest = !levelMode && score > startBest;

            // Confetti keeps raining
            for (int i = 0; i < 70; i++) {
                float size = w * (0.012f + (i % 4) * 0.004f);
                float fall = (age * (0.18f + (i % 7) * 0.035f) + i * 97) % (h + 100) - 50;
                float x = (i * 0.618f % 1f) * w + (float) Math.sin(age / 300.0 + i) * w * 0.02f;
                float flat = size * (0.25f + 0.75f * (float) Math.abs(Math.sin(age / 160.0 + i)));
                box(canvas, x, fall, x + size, fall + flat, COLORS[i % COLORS.length]);
            }

            // The panel jumps in, a little too big, then settles
            float t = Math.min(1, age / 450f) - 1;
            float pop = 1 + 2.7f * t * t * t + 1.7f * t * t;
            float cx = w / 2f, cy = h * 0.34f;
            box(canvas, cx - w * 0.44f * pop, cy - h * 0.16f * pop, cx + w * 0.44f * pop, cy + h * 0.16f * pop,
                newBest ? 0xFFFFD21F : 0xFFFF3D6E);
            box(canvas, cx - w * 0.42f * pop, cy - h * 0.15f * pop, cx + w * 0.42f * pop, cy + h * 0.15f * pop,
                0xFF1C1A6B);

            for (int i = 0; i < 6; i++) {
                float size = w * 0.09f * pop;
                float hop = (float) Math.abs(Math.sin(age / 260.0 + i * 0.6)) * size * 0.45f;
                tile(canvas, cx - size * 3 + i * size, cy - h * 0.16f * pop - size * 0.6f - hop, size, COLORS[i], 255);
            }

            String title = newBest ? "NEW BEST!" : "GAME OVER";
            text(canvas, title, cx, cy - h * 0.06f, w * 0.12f * pop, newBest ? 0xFFFFE066 : 0xFFFFFFFF);
            // The score counts up from zero
            long counted = (long) (score * Math.min(1f, Math.max(0, age - 300) / 1000f));
            text(canvas, String.valueOf(counted), cx, cy + h * 0.045f, w * 0.17f * pop, 0xFFFFE066);

            String cheer;
            if (newBest) cheer = "Amazing! You beat your record!";
            else if (levelMode) cheer = "Only " + starsLeft + " stars left. You can do it!";
            else if (score * 2 >= startBest) cheer = "So close! " + (startBest - score) + " more for a record!";
            else cheer = "Nice run! One more?";
            text(canvas, cheer, cx, cy + h * 0.11f, w * 0.043f * pop, 0xFF7CFFCB);

            if (age > 1200) {
                float beat = 1 + 0.045f * (float) Math.sin(age / 170.0);
                button(canvas, cx, h * 0.60f, w * 0.65f * beat, h * 0.08f * beat, 0xFF2ED158, "PLAY AGAIN");
                button(canvas, cx, h * 0.71f, w * 0.65f, h * 0.08f, 0xFF9B5CFF, levelMode ? "LEVELS" : "MENU");
            }
        }

        private void drawResult(Canvas canvas, float w, float h) {
            box(canvas, 0, 0, w, h, 0xD9100A2A);
            if (levelWon) {
                text(canvas, "LEVEL COMPLETE", w / 2f, h * 0.32f, w * 0.085f, 0xFFFFFFFF);
                text(canvas, "★★★".substring(0, earned), w / 2f, h * 0.42f, w * 0.18f, 0xFFFFD21F);
            } else {
                text(canvas, "GAME OVER", w / 2f, h * 0.35f, w * 0.11f, 0xFFFFFFFF);
            }
            text(canvas, "Score " + score, w / 2f, h * 0.49f, w * 0.065f, 0xFFFFE066);
            String main = levelWon ? (level < LEVELS ? "NEXT LEVEL" : "ALL DONE") : "PLAY AGAIN";
            button(canvas, w / 2f, h * 0.60f, w * 0.65f, h * 0.08f, 0xFF2ED158, main);
            button(canvas, w / 2f, h * 0.71f, w * 0.65f, h * 0.08f, 0xFF9B5CFF, levelMode ? "LEVELS" : "MENU");
        }

        private void drawDragged(Canvas canvas) {
            int[][] p = pieces[dragging];
            int color = pieceColors[dragging];

            if (spot == null) {
                // No room here: the piece floats, see-through, with a red frame
                float left = dragLeft(p), top = dragTop(p);
                drawPiece(canvas, dragging, left, top, cell, 150);
                for (int[] b : p) frame(canvas, left + b[1] * cell, top + b[0] * cell, cell, 0xFFFF4040);
                return;
            }
            int row = spot[0], col = spot[1];
            // Light up the lines that this move would clear
            for (int[] b : p) board[row + b[0]][col + b[1]] = color;
            for (int i = 0; i < N; i++) {
                boolean fullRow = true, fullCol = true;
                for (int j = 0; j < N; j++) {
                    if (board[i][j] == 0) fullRow = false;
                    if (board[j][i] == 0) fullCol = false;
                }
                if (fullRow) box(canvas, boardLeft, boardTop + i * cell, boardLeft + N * cell,
                                 boardTop + (i + 1) * cell, 0x66FFFFFF);
                if (fullCol) box(canvas, boardLeft + i * cell, boardTop, boardLeft + (i + 1) * cell,
                                 boardTop + N * cell, 0x66FFFFFF);
            }
            for (int[] b : p) board[row + b[0]][col + b[1]] = 0;
            // The piece snaps onto the exact squares it will fill
            float left = boardLeft + col * cell, top = boardTop + row * cell;
            drawPiece(canvas, dragging, left, top, cell, 255);
            for (int[] b : p) frame(canvas, left + b[1] * cell, top + b[0] * cell, cell, 0xFFFFFFFF);
        }

        private void frame(Canvas canvas, float x, float y, float size, int color) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(size * 0.07f);
            paint.setColor(color);
            canvas.drawRect(x + 2, y + 2, x + size - 2, y + size - 2, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawEffects(Canvas canvas, float w, long now, float dt) {
            long since = now - blastStart;
            if (since < 420) {
                // A glowing beam runs along every cleared line
                float t = since / 420f;
                for (int line : beams) {
                    float thick = cell * (0.5f * (1 - t));
                    float mid = (line % N + 0.5f) * cell, reach = N * cell / 2f * Math.min(1, t * 3);
                    for (int layer = 0; layer < 3; layer++) {
                        float half = thick * (1 - layer * 0.3f);
                        int color = ((int) ((90 + layer * 70) * (1 - t)) << 24) | (layer == 2 ? 0x00FFFFFF : 0x0066F0FF);
                        float center = N * cell / 2f;
                        if (line < N) box(canvas, boardLeft + center - reach, boardTop + mid - half,
                                          boardLeft + center + reach, boardTop + mid + half, color);
                        else box(canvas, boardLeft + mid - half, boardTop + center - reach,
                                 boardLeft + mid + half, boardTop + center + reach, color);
                    }
                }
            }
            if (since < 900) {
                // Blocks pop one after another, spreading out from where you placed
                for (int[] f : flashes) {
                    float t = (since - f[3]) / 300f;
                    if (t >= 1) continue;
                    float cx = boardLeft + (f[1] + 0.5f) * cell, cy = boardTop + (f[0] + 0.5f) * cell;
                    float grow = t < 0 ? 1 : t < 0.3f ? 1 + t : 1.3f * (1 - (t - 0.3f) / 0.7f);
                    float size = cell * grow;
                    tile(canvas, cx - size / 2, cy - size / 2, size, f[2], 255);
                    if (t >= 0) {
                        box(canvas, cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2,
                            ((int) (220 * (1 - t)) << 24) | 0x00FFFFFF);
                        frame(canvas, cx - cell * (0.5f + t / 2), cy - cell * (0.5f + t / 2), cell * (1 + t),
                              ((int) (200 * (1 - t)) << 24) | (f[2] & 0x00FFFFFF));
                    }
                }
            }

            Iterator<Spark> it = sparks.iterator();
            while (it.hasNext()) {
                Spark s = it.next();
                s.x += s.vx * dt;
                s.y += s.vy * dt;
                s.vy += cell * 24 * dt;
                s.life -= dt * 1.4f;
                if (s.life <= 0) {
                    it.remove();
                    continue;
                }
                float radius = s.size * s.life * 0.6f;
                paint.setColor((s.color & 0x00FFFFFF) | ((int) (s.life * 255) << 24));
                canvas.drawCircle(s.x, s.y, radius, paint);
                paint.setColor(0x00FFFFFF | ((int) (s.life * 230) << 24));
                canvas.drawCircle(s.x, s.y, radius * 0.45f, paint);
            }

            long age = now - bannerStart;
            if ((!banner.isEmpty() || !subBanner.isEmpty()) && age < 1200) {
                float pop = age < 160 ? 0.5f + age / 320f : 1f;
                float y = boardTop + cell * 4 - age * cell / 1500f;
                int alpha = age < 800 ? 255 : (int) (255 * (1200 - age) / 400);
                paint.setShadowLayer(14, 0, 6, 0xFF000000);
                float size = cell * (banner.length() > 10 ? 1.05f : 1.4f) * pop;
                paint.setTextSize(size);
                float step = size * 0.66f, x = w / 2f - step * (banner.length() - 1) / 2f;
                for (int i = 0; i < banner.length(); i++) {
                    float hop = (float) Math.abs(Math.sin(age / 130.0 - i * 0.55)) * size * 0.22f;
                    text(canvas, banner.substring(i, i + 1), x + i * step, y - hop, size,
                         (alpha << 24) | (COLORS[(i + praiseTier) % COLORS.length] & 0x00FFFFFF));
                }
                if (!subBanner.isEmpty())
                    text(canvas, subBanner, w / 2f, y + cell * 0.85f, cell * 0.55f, (alpha << 24) | 0x00FFFFFF);
                paint.clearShadowLayer();
            }
            if (praiseTier > 0 && age < 600) {
                float t = age / 600f;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(cell * 0.14f * (1 - t));
                for (int i = 0; i < praiseTier; i++) {
                    float half = cell * (1 + i * 0.7f + t * 3);
                    paint.setColor((WORD_COLORS[(praiseTier + i) % WORD_COLORS.length] & 0x00FFFFFF)
                            | ((int) (220 * (1 - t)) << 24));
                    float cx = w / 2f, cy = boardTop + cell * 4;
                    canvas.drawRect(cx - half, cy - half, cx + half, cy + half, paint);
                }
                paint.setStyle(Paint.Style.FILL);
            }
        }

        private void text(Canvas canvas, String value, float x, float y, float size, int color) {
            paint.setColor(color);
            paint.setTextSize(size);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(value, x, y, paint);
        }

        private void box(Canvas canvas, float left, float top, float right, float bottom, int color) {
            paint.setColor(color);
            canvas.drawRect(left, top, right, bottom, paint);
        }

        private void button(Canvas canvas, float cx, float cy, float bw, float bh, int color, String label) {
            box(canvas, cx - bw / 2, cy - bh / 2 + bh * 0.1f, cx + bw / 2, cy + bh / 2 + bh * 0.1f, shade(color, 0.6f));
            box(canvas, cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2, color);
            text(canvas, label, cx, cy + bh * 0.17f, bh * 0.45f, 0xFFFFFFFF);
        }

        private void backButton(Canvas canvas, float h) {
            button(canvas, getWidth() * 0.11f, h * 0.07f, getWidth() * 0.16f, getWidth() * 0.09f, 0xFF1D5C8F, "◀");
        }

        private static int shade(int color, float factor) {
            int r = Math.min(255, (int) (((color >> 16) & 255) * factor));
            int g = Math.min(255, (int) (((color >> 8) & 255) * factor));
            int b = Math.min(255, (int) ((color & 255) * factor));
            return (color & 0xFF000000) | (r << 16) | (g << 8) | b;
        }

        // A square block bevelled on all four sides
        private void tile(Canvas canvas, float x, float y, float size, int color, int alpha) {
            float gap = size * 0.02f, edge = size * 0.16f;
            float l = x + gap, t = y + gap, r = x + size - gap, b = y + size - gap;
            face(canvas, shade(color, 1.45f), alpha, l, t, r, t, r - edge, t + edge, l + edge, t + edge);
            face(canvas, shade(color, 1.15f), alpha, l, t, l + edge, t + edge, l + edge, b - edge, l, b);
            face(canvas, shade(color, 0.78f), alpha, r, t, r, b, r - edge, b - edge, r - edge, t + edge);
            face(canvas, shade(color, 0.58f), alpha, l, b, l + edge, b - edge, r - edge, b - edge, r, b);
            box(canvas, l + edge, t + edge, r - edge, b - edge, (color & 0x00FFFFFF) | (alpha << 24));
        }

        private void face(Canvas canvas, int color, int alpha, float... points) {
            path.reset();
            path.moveTo(points[0], points[1]);
            for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
            path.close();
            paint.setColor((color & 0x00FFFFFF) | (alpha << 24));
            canvas.drawPath(path, paint);
        }

        private void bombMark(Canvas canvas, float x, float y, float size) {
            paint.setColor(0xFF2A1420);
            canvas.drawCircle(x + size * 0.5f, y + size * 0.56f, size * 0.24f, paint);
            paint.setColor(0xFFFFF27A);
            canvas.drawCircle(x + size * 0.7f, y + size * 0.3f, size * 0.11f, paint);
        }

        private void drawPiece(Canvas canvas, int index, float x, float y, float size, int alpha) {
            int[][] p = pieces[index];
            for (int i = 0; i < p.length; i++) {
                float left = x + p[i][1] * size, top = y + p[i][0] * size;
                tile(canvas, left, top, size, pieceColors[index], alpha);
                if (pieceBomb[index] == i) bombMark(canvas, left, top, size);
            }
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

        // The free spot right under the held piece. The current spot is kept until the piece
        // has clearly moved away, so a shaking finger cannot make the shadow jump.
        private void aim(int[][] p) {
            float row = (dragTop(p) - boardTop) / cell, col = (dragLeft(p) - boardLeft) / cell;
            if (spot != null && Math.abs(spot[0] - row) < 0.52f && Math.abs(spot[1] - col) < 0.52f) return;
            spot = null;
            float closest = 0.72f * 0.72f;
            for (int r = 0; r < N; r++) {
                for (int c = 0; c < N; c++) {
                    float d = (r - row) * (r - row) + (c - col) * (c - col);
                    if (d < closest && fits(p, r, c)) {
                        closest = d;
                        spot = new int[]{r, c};
                    }
                }
            }
        }

        // Places the piece on the shadow that was on screen, not where the lifting finger slid to
        private void drop() {
            if (spot != null) {
                place(spot[0], spot[1]);
            } else if (pieces[dragging] != null) {
                returning = dragging;
                returnX = dragLeft(pieces[dragging]);
                returnY = dragTop(pieces[dragging]);
                returnStart = SystemClock.uptimeMillis();
            }
            dragging = -1;
            spot = null;
        }

        private boolean hit(float cx, float cy, float bw, float bh) {
            return Math.abs(dragX - cx) <= bw / 2 && Math.abs(dragY - cy) <= bh / 2;
        }

        private void tap() {
            float w = getWidth(), h = getHeight();
            boolean onBack = hit(w * 0.11f, h * 0.07f, w * 0.18f, w * 0.12f);
            if (settingsOpen) {
                settingsTap(w, h);
                return;
            }
            if (screen != MAP && !gameOver && !levelWon && hit(gearX(), h * 0.07f, w * 0.14f, w * 0.12f)) {
                settingsOpen = true;
                play(sounds.drop);
                return;
            }
            if (screen == MENU && hit(gearX(), h * 0.07f, w * 0.14f, w * 0.12f)) {
                settingsOpen = true;
                return;
            }
            if (screen == MENU) {
                if (hit(w / 2f, h * 0.50f, w * 0.68f, h * 0.09f)
                        || hit(w / 2f, h * 0.63f, w * 0.68f, h * 0.09f)) play(sounds.drop);
                if (hit(w / 2f, h * 0.50f, w * 0.68f, h * 0.09f)) startClassic();
                else if (hit(w / 2f, h * 0.63f, w * 0.68f, h * 0.09f)) screen = MAP;
            } else if (screen == MAP) {
                float size = mapSize(), left = (w - size * 5) / 2f, top = h * 0.13f;
                if (onBack) {
                    screen = MENU;
                } else if (dragX >= left && dragX < left + size * 5 && dragY >= top) {
                    int number = (int) ((dragY - top) / size) * 5 + (int) ((dragX - left) / size) + 1;
                    if (number <= unlocked()) startLevel(number);
                }
            } else if (gameOver || levelWon) {
                if (levelWon && SystemClock.uptimeMillis() - dropStart <= 700) return;
                if (gameOver && (overStart == 0 || SystemClock.uptimeMillis() - overStart <= 1200)) return;
                if (hit(w / 2f, h * 0.60f, w * 0.65f, h * 0.08f)) {
                    if (!levelMode) startClassic();
                    else if (!levelWon) startLevel(level);
                    else if (level < LEVELS) startLevel(level + 1);
                    else screen = MAP;
                } else if (hit(w / 2f, h * 0.71f, w * 0.65f, h * 0.08f)) {
                    screen = levelMode ? MAP : MENU;
                }
            } else if (onBack) {
                back();
            } else if (hit(w / 2f, swapY, cell * 3.4f, cell * 1.1f)) {
                if (swaps > 0) {
                    swaps--;
                    deal(false);
                    gameOver = !anyMoveLeft() && swaps == 0;
                }
            } else if (dragY >= trayTop - cell * 0.5f && dragY < trayTop + cell * 2.6f) {
                int i = Math.max(0, Math.min(2, (int) (dragX / (w / 3f))));
                if (pieces[i] != null) {
                    dragging = i;
                    returning = -1;
                    spot = null;
                }
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_DOWN && e.getPointerId(0) != finger) return true;
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) finger = e.getPointerId(0);
            dragX = e.getX();
            dragY = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    tap();
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (dragging >= 0) aim(pieces[dragging]);
                    break;
                case MotionEvent.ACTION_UP:
                    if (dragging >= 0) drop();
                    break;
                case MotionEvent.ACTION_POINTER_UP:
                    // The dragging finger lifted while another one is still down
                    if (e.getActionIndex() == 0 && dragging >= 0) drop();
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
