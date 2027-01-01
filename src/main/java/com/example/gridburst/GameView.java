package com.example.gridburst;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Random;

/** Every screen of the game: what it looks like, how it moves and what a touch does. */
final class GameView extends View {
    static final int MENU = 0, MAP = 1, PLAY = 2;

    // What the buttons do
    static final int NONE = 0, BACK = 1, GEAR = 2, CONTINUE = 3, CLASSIC = 4, LEVELS = 5, SWAP = 6,
            AGAIN = 7, LEAVE = 8, CLOSE = 9, MUSIC = 10, SOUND = 11, VIBRATION = 12, RESTART = 13,
            HOME = 14, LEVEL = 100;   // LEVEL + n is the tile for level n

    private static final int N = Puzzle.N;
    private static final String TAG = "BlasterTest";
    private static final int GREEN = 0xFF2FC457, ORANGE = 0xFFFF8F1F, PURPLE = 0xFF8655F0,
            BLUE = 0xFF2F9CF4, GREY = 0xFF6E6A93, GOLD = 0xFFFFDD55;
    private static final int[] CONFETTI = {0xFFFF3D6E, 0xFFFF8A1F, 0xFFFFD21F, 0xFF2ED158, 0xFF17C8E8, 0xFF9B5CFF};

    static final class Button {
        final int id;
        final float left, top, right, bottom;

        Button(int id, float cx, float cy, float width, float height) {
            this.id = id;
            left = cx - width / 2;
            right = cx + width / 2;
            top = cy - height / 2;
            bottom = cy + height / 2;
        }

        boolean contains(float x, float y) {
            return x >= left && x <= right && y >= top && y <= bottom;
        }
    }

    // A flying crystal splinter or sparkle
    private static final class Bit {
        Bitmap image;
        float x, y, vx, vy, size, angle, spin, gravity, life = 1, speed;
    }

    // A cleared block, waiting for its turn to burst
    private static final class Pop {
        int row, col, colour;
        long at;
        boolean burst;
    }

    private static final class Rise {
        float x, y;
        String text, combo;
        long at;
    }

    final Puzzle puzzle = new Puzzle();
    final ArrayList<Button> buttons = new ArrayList<>();
    final Audio audio;
    private final Art art;
    private final SharedPreferences prefs;
    private final Random random = new Random();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint picture = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private final HashMap<Long, LinearGradient> gradients = new HashMap<>();
    private final ArrayList<Bit> bits = new ArrayList<>();
    private final ArrayList<Pop> pops = new ArrayList<>();
    private final ArrayList<Rise> rises = new ArrayList<>();
    private final ArrayList<Integer> beams = new ArrayList<>();

    int screen = MENU;
    boolean settingsOpen;

    // Layout, in pixels
    private float w, h, insetTop, insetBottom;
    float bar, barY, cell, boardLeft, boardTop, trayTop, swapY;

    // Touch
    int dragging = -1;
    int[] spot;
    private int[] settled;                 // the last shadow the finger really rested on
    private long spotSince, leftSettled, liftStart;
    private int finger, pressed = NONE;
    private float dragX, dragY;
    private int returning = -1;
    private float returnX, returnY;
    private long returnStart;

    // Animation
    private float shownScore, shake, scorePulse;
    private long lastFrame, blastStart, bannerStart, dropStart, ringStart, confettiStart, nextTwinkle,
            twinkleStart, settingsSince;
    private long overStart, wonAt;
    long startBest;
    private int earned, starsShown, round;
    private int[][] dropped;
    private Bitmap banner;
    private boolean celebrated;
    private float ringX, ringY;
    private int twinkleRow = -1, twinkleCol;
    private final int[] seenDeal = new int[3];
    private final long[] dealtAt = new long[3];
    private final float[] knob = new float[3];
    private String lastLogged = "";
    private long drawTime, slowestDraw;
    private int drawn;

    GameView(Context context) {
        super(context);
        art = new Art(context);
        audio = new Audio(context);
        prefs = context.getSharedPreferences("gridburst", Context.MODE_PRIVATE);
        audio.musicOn = prefs.getInt("music", 1) == 1;
        audio.soundOn = prefs.getInt("sound", 1) == 1;
        audio.buzzOn = prefs.getInt("buzz", 1) == 1;
        knob[0] = audio.musicOn ? 1 : 0;
        knob[1] = audio.soundOn ? 1 : 0;
        knob[2] = audio.buzzOn ? 1 : 0;
        paint.setTypeface(art.font);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setStrokeJoin(Paint.Join.ROUND);
        setKeepScreenOn(true);
        audio.updateMusic();
    }

    // ---------- What the phone tells us ----------

    void setActive(boolean active) {
        if (!active) {
            dragging = -1;
            spot = null;
            pressed = NONE;
        }
        audio.setActive(active);
    }

    void release() {
        audio.release();
    }

    /** The phone's back button. False means: leave the app. */
    boolean back() {
        if (settingsOpen) {
            settingsOpen = false;
        } else if (screen == MENU) {
            return false;
        } else if (screen == PLAY) {
            leave(puzzle.levelMode ? MAP : MENU);
        } else {
            screen = MENU;
        }
        invalidate();
        return true;
    }

    void setInsets(int top, int bottom) {
        insetTop = top;
        insetBottom = bottom;
        arrange();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        w = width;
        h = height;
        arrange();
    }

    // Works out where everything goes on this screen
    private void arrange() {
        if (w == 0) return;
        float usable = h - insetTop - insetBottom;
        bar = Math.min(w * 0.125f, usable * 0.068f);
        barY = insetTop + bar * 0.78f;
        float head = bar * 1.35f, scoreArea = Math.max(usable * 0.1f, bar * 1.9f);
        // Below the score: the board, the three pieces and the swap button
        cell = Math.min(w * 0.94f / N, (usable - head - scoreArea) / 12.85f);
        float spare = Math.max(0, usable - head - scoreArea - cell * 12.85f);
        boardLeft = (w - cell * N) / 2f;
        boardTop = insetTop + head + scoreArea + spare * 0.4f + cell * 0.2f;
        trayTop = boardTop + cell * N + cell * 0.6f;
        swapY = Math.min(h - insetBottom - cell * 0.65f, trayTop + cell * 3.35f + spare * 0.3f);
        // Dragging a piece near the edge must not count as the phone's back swipe
        if (Build.VERSION.SDK_INT >= 29) {
            setSystemGestureExclusionRects(Collections.singletonList(
                    new Rect(0, (int) (trayTop - cell), (int) w, (int) (trayTop + cell * 2.8f))));
        }
        lastLogged = "";
    }

    // ---------- Starting and finishing ----------

    private void begin() {
        round++;
        audio.stopJingles();
        bits.clear();
        pops.clear();
        rises.clear();
        beams.clear();
        banner = null;
        dropped = null;
        dragging = -1;
        returning = -1;
        spot = null;
        overStart = 0;
        wonAt = 0;
        confettiStart = 0;
        ringStart = 0;
        blastStart = 0;
        shake = 0;
        shownScore = puzzle.score;
        screen = PLAY;
        settingsOpen = false;
        audio.setQuiet(false);
    }

    void startClassic() {
        puzzle.startClassic();
        startBest = prefs.getLong("top0", 0);
        celebrated = false;
        begin();
        persist();
        logState();
    }

    void resume() {
        if (!puzzle.load(prefs.getString("save", ""))) {
            startClassic();
            return;
        }
        startBest = prefs.getLong("startBest", prefs.getLong("top0", 0));
        celebrated = puzzle.score > startBest;
        begin();
        if (puzzle.over) finish();
        logState();
    }

    void startLevel(int number) {
        puzzle.startLevel(number);
        startBest = 0;
        begin();
        logState();
    }

    private void persist() {
        if (!puzzle.levelMode) {
            prefs.edit().putString("save", puzzle.save()).putLong("startBest", startBest).apply();
        }
    }

    private boolean hasSave() {
        return prefs.getString("save", "").length() > 0;
    }

    private void leave(int where) {
        round++;
        audio.stopJingles();
        audio.setQuiet(false);
        dragging = -1;
        spot = null;
        settingsOpen = false;
        screen = where;
    }

    // Runs something a little later, unless that game has been left by then
    private void later(Runnable action, long millis) {
        int game = round;
        postDelayed(() -> {
            if (game == round && screen == PLAY) action.run();
        }, millis);
    }

    // The last piece has been placed and nothing else fits
    private void finish() {
        overStart = SystemClock.uptimeMillis() + 1900;
        if (!puzzle.levelMode) prefs.edit().remove("save").apply();
        later(() -> {
            audio.play(Audio.OVER);
            audio.rumble(0, 90, 70, 90, 70, 260);
        }, 250);
        later(() -> audio.play(Audio.AGAIN), 3700);
        if (!puzzle.levelMode && puzzle.score > startBest) later(() -> audio.play(Audio.BEST), 4400);
    }

    private void win() {
        wonAt = SystemClock.uptimeMillis();
        earned = puzzle.stars();
        starsShown = 0;
        SharedPreferences.Editor edit = prefs.edit();
        if (earned > prefs.getInt("stars" + puzzle.level, 0)) edit.putInt("stars" + puzzle.level, earned);
        if (puzzle.level < Puzzle.LEVELS && puzzle.level + 1 > unlocked()) {
            edit.putInt("unlocked", puzzle.level + 1);
        }
        edit.apply();
        later(() -> audio.play(Audio.WIN), 1100);
    }

    private int unlocked() {
        return Math.min(Puzzle.LEVELS, prefs.getInt("unlocked", 1));
    }

    // ---------- One turn ----------

    private void place(int slot, int row, int col) {
        Puzzle.Move move = puzzle.place(slot, row, col);
        if (move == null) return;
        long now = SystemClock.uptimeMillis();
        dropped = move.cells;
        dropStart = now;
        prefs.edit().putBoolean("played", true).apply();

        float cx = 0, cy = 0;
        for (int[] d : move.cells) {
            cx += boardLeft + (d[1] + 0.5f) * cell;
            cy += boardTop + (d[0] + 0.5f) * cell;
        }
        cx /= move.cells.length;
        cy /= move.cells.length;
        Rise rise = new Rise();
        rise.x = Math.max(cell, Math.min(w - cell, cx));
        rise.y = cy;
        rise.text = "+" + (move.points + move.bonus);
        rise.combo = move.lines > 0 && move.combo > 1 ? "COMBO " + move.combo : null;
        rise.at = now;
        rises.add(rise);
        scorePulse = 1;

        if (move.lines > 0) {
            blastStart = now;
            beams.clear();
            beams.addAll(move.beams);
            pops.clear();
            // The blocks burst one after another, spreading out from where the piece landed
            for (int[] gone : move.cleared) {
                Pop pop = new Pop();
                pop.row = gone[0];
                pop.col = gone[1];
                pop.colour = gone[2];
                float dx = boardLeft + (gone[1] + 0.5f) * cell - cx, dy = boardTop + (gone[0] + 0.5f) * cell - cy;
                pop.at = now + (long) (Math.sqrt(dx * dx + dy * dy) / cell * 32);
                pops.add(pop);
            }
            // Each clear in a combo rings a little higher
            float pitch = 1 + 0.06f * Math.min(6, Math.max(0, move.combo - 1));
            if (move.tier < 0 || move.tier == Puzzle.PERFECT) {
                audio.play(move.combo > 1 ? Audio.BLAST2 : Audio.BLAST, 1f, pitch);
            }
            shake = cell * (move.allClear ? 0.45f : move.lines > 1 ? 0.3f : 0.12f);
            if (move.lines > 1 || move.allClear) {
                ringStart = now;
                ringX = cx;
                ringY = cy;
            }
            if (move.allClear) audio.rumble(0, 60, 40, 60, 40, 60, 40, 200);
            else if (move.lines > 1) audio.rumble(0, 45, 50, 90);
            else audio.buzz(55, 190);
        } else {
            audio.play(Audio.PLACE);
            audio.buzz(24, 110);
        }
        // The points must not hide behind the praise word, so then they start below it
        if (!puzzle.over && move.tier >= 0 && rise.y > boardTop + cell * 1.6f) {
            rise.y = Math.max(rise.y, boardTop + cell * 6.3f);
        }
        // A last move that leaves no space gets no praise
        if (puzzle.over) {
            banner = null;
        } else if (move.tier >= 0) {
            banner = art.word[move.tier];
            bannerStart = now;
            audio.say(move.tier, now);
        }

        // Beating your own record is celebrated once, in the middle of the game
        if (!puzzle.levelMode && puzzle.score > prefs.getLong("top0", 0)) {
            prefs.edit().putLong("top0", puzzle.score).apply();
        }
        if (!puzzle.levelMode && !celebrated && startBest > 0 && puzzle.score > startBest) {
            celebrated = true;
            if (!puzzle.over) {
                later(() -> {
                    banner = art.newBest;
                    bannerStart = SystemClock.uptimeMillis();
                    confettiStart = bannerStart;
                    audio.play(Audio.BEST);
                }, move.tier >= 0 ? 1700 : 500);
            }
        }
        afterTurn();
    }

    private void afterTurn() {
        if (puzzle.won) win();
        else if (puzzle.over) finish();
        else persist();
        logState();
    }

    // ---------- Drawing ----------

    @Override
    protected void onDraw(Canvas canvas) {
        long started = System.nanoTime();
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.05f, (now - lastFrame) / 1000f);
        lastFrame = now;
        audio.setQuiet(screen == PLAY && (puzzle.over || puzzle.won));
        audio.update(now);
        buttons.clear();

        drawBackground(canvas, now);
        if (screen == MENU) drawMenu(canvas, now);
        else if (screen == MAP) drawMap(canvas);
        else drawGame(canvas, now, dt);
        if (settingsOpen) drawSettings(canvas, now, dt);
        else settingsSince = 0;

        logButtons();
        logSpeed(System.nanoTime() - started);
        postInvalidateOnAnimation();   // keeps every animation smooth
    }

    private void drawBackground(Canvas canvas, long now) {
        float scale = Math.max(w / art.background.getWidth(), h / art.background.getHeight());
        float bw = art.background.getWidth() * scale, bh = art.background.getHeight() * scale;
        image(canvas, art.background, (w - bw) / 2, (h - bh) / 2, bw, bh, 255);
        // Soft lights drifting up, and a few stars that twinkle
        for (int i = 0; i < 7; i++) {
            float size = w * (0.16f + (i % 3) * 0.09f);
            float x = (i * 0.618f % 1f) * w + (float) Math.sin(now / 3400.0 + i) * w * 0.06f;
            float travel = h + size;
            float y = travel - ((now * (0.011f + (i % 3) * 0.005f) + i * travel / 7f) % travel) - size / 2;
            image(canvas, art.glow, x - size / 2, y - size / 2, size, size, 34);
        }
        for (int i = 0; i < 12; i++) {
            float shine = (float) Math.sin(now / 620.0 + i * 2.1);
            if (shine < 0.3f) continue;
            float size = w * 0.028f * shine;
            float x = (i * 0.381f + 0.07f) % 1f * w, y = (i * 0.217f + 0.11f) % 1f * h;
            image(canvas, art.spark, x - size / 2, y - size / 2, size, size, (int) (150 * shine));
        }
    }

    private void drawMenu(Canvas canvas, long now) {
        iconButton(canvas, GEAR, w - bar * 0.5f - w * 0.035f, barY, bar, art.gear, ORANGE);
        float usable = h - insetTop - insetBottom;
        float logoWidth = Math.min(w * 0.92f, usable * 0.5f);
        float logoHeight = logoWidth * art.logo.getHeight() / art.logo.getWidth();
        float logoY = insetTop + usable * 0.24f + (float) Math.sin(now / 700.0) * w * 0.008f;
        image(canvas, art.glow, w / 2 - logoWidth * 0.75f, logoY - logoWidth * 0.75f, logoWidth * 1.5f,
              logoWidth * 1.5f, 60);
        image(canvas, art.logo, (w - logoWidth) / 2, logoY - logoHeight / 2, logoWidth, logoHeight, 255);

        float gemSize = w * 0.1f, gemY = insetTop + usable * 0.425f;
        for (int i = 0; i < Puzzle.COLOURS; i++) {
            float hop = (float) Math.abs(Math.sin(now / 420.0 + i * 0.55)) * gemSize * 0.4f;
            image(canvas, art.gem[i], w / 2 + (i - 3) * gemSize * 1.08f, gemY - hop, gemSize, gemSize, 255);
        }

        long best = prefs.getLong("top0", 0);
        if (best > 0) scorePill(canvas, insetTop + usable * 0.52f, String.valueOf(best), usable * 0.052f);

        float width = w * 0.7f, height = Math.min(usable * 0.083f, w * 0.18f), gap = height * 1.3f;
        float y = insetTop + usable * 0.63f;
        float beat = 1 + 0.02f * (float) Math.sin(now / 330.0);
        if (hasSave()) {
            button(canvas, CONTINUE, w / 2, y, width, height, GREEN, "CONTINUE", null, beat);
            button(canvas, CLASSIC, w / 2, y + gap, width, height, ORANGE, "NEW GAME", art.restart, 1);
            button(canvas, LEVELS, w / 2, y + gap * 2, width, height, PURPLE, "LEVELS", null, 1);
        } else {
            button(canvas, CLASSIC, w / 2, y + gap * 0.3f, width, height * 1.08f, GREEN, "PLAY", null, beat);
            button(canvas, LEVELS, w / 2, y + gap * 1.55f, width, height, PURPLE, "LEVELS", null, 1);
        }
    }

    private void drawMap(Canvas canvas) {
        iconButton(canvas, BACK, bar * 0.5f + w * 0.035f, barY, bar, art.back, BLUE);
        text(canvas, "LEVELS", w / 2, barY, bar * 0.72f, 0xFFFFFFFF);
        float top = barY + bar * 0.8f;
        float size = Math.min(w * 0.185f, (h - insetBottom - top) / 10.15f);
        float left = (w - size * 5) / 2f;
        int open = unlocked();
        for (int i = 0; i < Puzzle.LEVELS; i++) {
            float x = left + (i % 5) * size, y = top + (i / 5) * size;
            boolean available = i < open;
            float s = size * 0.94f;
            if (i == open - 1) {
                float pulse = 1 + 0.06f * (float) Math.sin(SystemClock.uptimeMillis() / 220.0);
                s *= pulse;
                image(canvas, art.glow, x - size * 0.4f, y - size * 0.4f, size * 1.8f, size * 1.8f, 190);
            }
            float tx = x + (size - s) / 2, ty = y + (size - s) / 2;
            image(canvas, available ? art.gem[(i / 5) % Puzzle.COLOURS] : art.stone, tx, ty, s, s, 255);
            if (available) {
                text(canvas, String.valueOf(i + 1), x + size / 2, y + size * 0.42f, size * 0.42f, 0xFFFFFFFF);
                int won = prefs.getInt("stars" + (i + 1), 0);
                if (i < open - 1 || won > 0) {
                    for (int k = 0; k < 3; k++) {
                        float d = size * 0.25f;
                        image(canvas, k < won ? art.starOn : art.starOff, x + size / 2 + (k - 1.5f) * d * 0.95f,
                              y + size * 0.62f, d, d, 255);
                    }
                }
                buttons.add(new Button(LEVEL + i + 1, x + size / 2, y + size / 2, size, size));
            } else {
                image(canvas, art.lock, x + size * 0.27f, y + size * 0.25f, size * 0.46f, size * 0.46f, 220);
            }
        }
    }

    private void drawGame(Canvas canvas, long now, float dt) {
        canvas.save();
        if (shake > 1) {
            canvas.translate((random.nextFloat() - 0.5f) * shake, (random.nextFloat() - 0.5f) * shake);
            shake *= (float) Math.pow(0.0008, dt);
        }
        drawHeader(canvas, now, dt);
        drawBoard(canvas, now);
        drawTray(canvas, now);
        if (dragging >= 0) drawDragged(canvas, now);
        drawEffects(canvas, now, dt);
        canvas.restore();

        drawBanner(canvas, now);
        if (puzzle.over && overStart > 0) drawEnding(canvas, now);
        if (puzzle.won && wonAt > 0 && now - wonAt > 1100) drawLevelDone(canvas, now - wonAt - 1100);
        drawConfetti(canvas, now);
    }

    private void drawHeader(Canvas canvas, long now, float dt) {
        iconButton(canvas, BACK, bar * 0.5f + w * 0.035f, barY, bar, art.back, BLUE);
        iconButton(canvas, GEAR, w - bar * 0.5f - w * 0.035f, barY, bar, art.gear, ORANGE);
        if (puzzle.levelMode) {
            pill(canvas, w / 2, barY, w * 0.36f, bar * 0.72f);
            text(canvas, "LEVEL " + puzzle.level, w / 2, barY, bar * 0.46f, GOLD);
        } else {
            scorePill(canvas, barY, String.valueOf(prefs.getLong("top0", 0)), bar * 0.72f);
            if (startBest > 0) recordBar(canvas, barY + bar * 0.53f, Math.min(1, puzzle.score / (float) startBest));
        }

        shownScore += (puzzle.score - shownScore) * Math.min(1, dt * 9);
        if (Math.abs(puzzle.score - shownScore) < 1) shownScore = puzzle.score;
        scorePulse = Math.max(0, scorePulse - dt * 4);

        float chipY = boardTop - cell * 0.62f;
        float room = chipY - cell * 0.3f - (barY + bar / 2);
        float size = Math.min(cell * 1.4f, room * 0.95f);
        float scoreY = barY + bar / 2 + room / 2;
        image(canvas, art.glow, w / 2 - size * 1.5f, scoreY - size * 1.2f, size * 3, size * 2.4f, 46);
        text(canvas, String.valueOf((long) shownScore), w / 2, scoreY, size * (1 + 0.14f * scorePulse), 0xFFFFFFFF);

        if (puzzle.levelMode) {
            pill(canvas, w / 2, chipY, cell * 4.2f, cell * 0.66f);
            float d = cell * 0.5f;
            image(canvas, art.starOn, w / 2 - cell * 1.8f, chipY - d / 2, d, d, 255);
            String goal = puzzle.starsLeft > 0 ? "CLEAR " + puzzle.starsLeft + " MORE" : "ALL CLEARED!";
            text(canvas, goal, w / 2 + cell * 0.25f, chipY, cell * 0.36f, 0xFFFFFFFF);
        } else if (puzzle.combo > 1) {
            float pulse = 1 + 0.05f * (float) Math.sin(now / 130.0);
            pill(canvas, w / 2, chipY, cell * 3.5f * pulse, cell * 0.66f * pulse);
            text(canvas, "COMBO x" + puzzle.combo, w / 2 - cell * 0.35f, chipY, cell * 0.44f * pulse, GOLD);
            // The dots show how many more placements the combo can wait
            for (int i = 0; i < Puzzle.COMBO_GRACE; i++) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(i < Puzzle.COMBO_GRACE - puzzle.misses ? GOLD : 0x50FFFFFF);
                canvas.drawCircle(w / 2 + cell * (1.08f + i * 0.22f), chipY, cell * 0.075f, paint);
            }
        }
    }

    private void drawBoard(Canvas canvas, long now) {
        float pad = 48 * cell / 128f, side = cell * N;
        image(canvas, art.board, boardLeft - pad, boardTop - pad, side + pad * 2, side + pad * 2, 255);

        float ending = puzzle.over && overStart > 0 ? now - (overStart - 1900) : -1;
        for (int r = 0; r < N; r++) {
            for (int c = 0; c < N; c++) {
                int colour = puzzle.board[r][c];
                if (colour == 0) continue;
                float x = boardLeft + c * cell, y = boardTop + r * cell, size = cell;
                Bitmap gem = art.gem[colour - 1];
                if (ending >= 0) {
                    // The stones turn grey row by row, then drop away
                    if (ending > 300 + r * 80) gem = art.stone;
                    float t = (ending - 1250 - (N - 1 - r) * 60 - c * 18) / 1000f;
                    if (t > 0) {
                        x += (c - 3.5f) * cell * 0.5f * t;
                        y += cell * (22 * t * t - 4 * t);
                        if (y > h) continue;
                    }
                } else if (dropped != null && now - dropStart < 190) {
                    for (int[] d : dropped) {
                        if (d[0] != r || d[1] != c) continue;
                        size = cell * (1 + 0.16f * (float) Math.sin(Math.PI * (now - dropStart) / 190.0));
                        x -= (size - cell) / 2;
                        y -= (size - cell) / 2;
                    }
                }
                image(canvas, gem, x, y, size, size, 255);
                if (puzzle.star[r][c] && ending < 0) {
                    float d = cell * 0.62f;
                    image(canvas, art.starOn, boardLeft + c * cell + (cell - d) / 2,
                          boardTop + r * cell + (cell - d) / 2 - cell * 0.03f, d, d, 255);
                }
            }
        }
        // A bright flash where the last piece landed
        if (dropped != null && now - dropStart < 190) {
            int alpha = (int) (170 * (1 - (now - dropStart) / 190f));
            for (int[] d : dropped) {
                if (puzzle.board[d[0]][d[1]] == 0) continue;
                image(canvas, art.flash, boardLeft + d[1] * cell, boardTop + d[0] * cell, cell, cell, alpha);
            }
        }
        // Now and then one crystal catches the light
        if (now > nextTwinkle) {
            nextTwinkle = now + 500 + random.nextInt(900);
            int r = random.nextInt(N), c = random.nextInt(N);
            if (puzzle.board[r][c] != 0) {
                twinkleRow = r;
                twinkleCol = c;
                twinkleStart = now;
            }
        }
        if (twinkleRow >= 0 && now - twinkleStart < 520 && puzzle.board[twinkleRow][twinkleCol] != 0) {
            float t = (float) Math.sin(Math.PI * (now - twinkleStart) / 520.0);
            float d = cell * 0.75f * t;
            image(canvas, art.spark, boardLeft + (twinkleCol + 0.72f) * cell - d / 2,
                  boardTop + (twinkleRow + 0.28f) * cell - d / 2, d, d, (int) (255 * t));
        }
    }

    private float trayLeft(int slot, float size) {
        return w / 3f * slot + (w / 3f - width(puzzle.shape(slot)) * size) / 2f;
    }

    private float trayPieceTop(int slot, float size) {
        return trayTop + (cell * 2.7f - height(puzzle.shape(slot)) * size) / 2f;
    }

    private void drawTray(Canvas canvas, long now) {
        float small = cell * 0.52f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x26000030);
        rect.set(w * 0.025f, trayTop - cell * 0.05f, w * 0.975f, trayTop + cell * 2.75f);
        canvas.drawRoundRect(rect, cell * 0.45f, cell * 0.45f, paint);

        for (int i = 0; i < 3; i++) {
            if (seenDeal[i] != puzzle.dealt[i]) {
                seenDeal[i] = puzzle.dealt[i];
                dealtAt[i] = now + i * 80;
            }
            if (puzzle.shape(i) == null || i == dragging) continue;
            float in = Math.max(0, Math.min(1, (now - dealtAt[i]) / 260f));
            float grow = overshoot(in);
            float size = small * grow;
            if (size <= 0) continue;
            boolean fits = puzzle.canPlace(i);
            float bob = fits ? (float) Math.sin(now / 480.0 + i * 1.8) * cell * 0.045f : 0;
            float x = trayLeft(i, size), y = trayPieceTop(i, size) + bob;
            if (i == returning) {
                float t = Math.min(1, (now - returnStart) / 180f);
                x = returnX + (x - returnX) * t;
                y = returnY + (y - returnY) * t;
                size = cell + (size - cell) * t;
                if (t >= 1) returning = -1;
            }
            piece(canvas, i, x, y, size, fits ? 255 : 90);
        }

        boolean stuck = !puzzle.over && !puzzle.won && !puzzle.anyMove();
        float pulse = stuck ? 1 + 0.08f * (float) Math.sin(now / 110.0) : 1;
        button(canvas, SWAP, w / 2, swapY, cell * 3.7f, cell * 0.95f, puzzle.swaps > 0 ? BLUE : GREY,
               "SWAP " + puzzle.swaps, art.swap, pulse);
        if (stuck) {
            text(canvas, "NO SPACE! TAP SWAP", w / 2, swapY - cell * 0.88f,
                 cell * 0.5f * (1 + 0.05f * (float) Math.sin(now / 120.0)), GOLD);
        } else if (!prefs.getBoolean("played", false) && dragging < 0) {
            text(canvas, "Drag a block onto the board", w / 2, boardTop + cell * 3.6f
                 + (float) Math.sin(now / 260.0) * cell * 0.1f, cell * 0.48f, 0xFFFFFFFF);
        }
    }

    private void drawDragged(Canvas canvas, long now) {
        int[][] p = puzzle.shape(dragging);
        if (p == null) return;
        if (spot == null) {
            // No room here: the piece floats, see-through, with a red rim
            float lift = Math.min(1, (now - liftStart) / 90f);
            float size = cell * (0.55f + 0.45f * lift);
            float left = dragX - width(p) * size / 2f, top = dragTop(p) + height(p) * (cell - size);
            piece(canvas, dragging, left, top, size, 190);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(size * 0.07f);
            paint.setColor(0xFFFF4A5F);
            for (int[] b : p) {
                rect.set(left + b[1] * size + 3, top + b[0] * size + 3,
                         left + (b[1] + 1) * size - 3, top + (b[0] + 1) * size - 3);
                canvas.drawRoundRect(rect, size * 0.2f, size * 0.2f, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            return;
        }
        int row = spot[0], col = spot[1];
        // Lines that this move would clear light up in the colour of the held piece
        for (int[] b : p) puzzle.board[row + b[0]][col + b[1]] = puzzle.pieceColour[dragging];
        boolean[] fullRow = new boolean[N], fullCol = new boolean[N];
        for (int i = 0; i < N; i++) {
            fullRow[i] = fullCol[i] = true;
            for (int j = 0; j < N; j++) {
                if (puzzle.board[i][j] == 0) fullRow[i] = false;
                if (puzzle.board[j][i] == 0) fullCol[i] = false;
            }
        }
        for (int[] b : p) puzzle.board[row + b[0]][col + b[1]] = 0;
        float beat = (float) Math.sin(now / 100.0);
        int shine = 150 + (int) (60 * beat);
        for (int i = 0; i < N; i++) {
            if (fullRow[i]) image(canvas, art.beamH, boardLeft - cell * 0.25f, boardTop + (i - 0.3f) * cell,
                                  cell * (N + 0.5f), cell * 1.6f, shine);
            if (fullCol[i]) image(canvas, art.beamV, boardLeft + (i - 0.3f) * cell, boardTop - cell * 0.25f,
                                  cell * 1.6f, cell * (N + 0.5f), shine);
        }
        float swell = cell * (1.02f + 0.04f * beat);
        for (int r = 0; r < N; r++) {
            for (int c = 0; c < N; c++) {
                if (puzzle.board[r][c] == 0 || !(fullRow[r] || fullCol[c])) continue;
                image(canvas, art.gem[puzzle.pieceColour[dragging] - 1], boardLeft + c * cell - (swell - cell) / 2,
                      boardTop + r * cell - (swell - cell) / 2, swell, swell, 255);
            }
        }
        // The piece snaps onto the exact squares it will fill
        float left = boardLeft + col * cell, top = boardTop + row * cell;
        piece(canvas, dragging, left, top, cell, 235);
        for (int[] b : p) image(canvas, art.ghost, left + b[1] * cell, top + b[0] * cell, cell, cell, 255);
    }

    private void piece(Canvas canvas, int slot, float x, float y, float size, int alpha) {
        for (int[] b : puzzle.shape(slot)) {
            image(canvas, art.gem[puzzle.pieceColour[slot] - 1], x + b[1] * size, y + b[0] * size,
                  size, size, alpha);
        }
    }

    // ---------- Blasts ----------

    private void drawEffects(Canvas canvas, long now, float dt) {
        long since = now - blastStart;
        if (blastStart > 0 && since < 460) {
            // A beam of light runs along every cleared line
            float t = since / 460f, reach = Math.min(1, t * 3.5f);
            float thick = cell * 1.8f * (1 - t * 0.6f);
            int alpha = (int) (255 * (1 - t));
            for (int line : beams) {
                float mid = (line % N + 0.5f) * cell, half = (cell * N / 2f + cell * 0.4f) * reach;
                float centre = cell * N / 2f;
                if (line < N) image(canvas, art.beamH, boardLeft + centre - half, boardTop + mid - thick / 2,
                                    half * 2, thick, alpha);
                else image(canvas, art.beamV, boardLeft + mid - thick / 2, boardTop + centre - half,
                           thick, half * 2, alpha);
            }
        }

        Iterator<Pop> popping = pops.iterator();
        while (popping.hasNext()) {
            Pop pop = popping.next();
            float t = (now - pop.at) / 300f;
            float x = boardLeft + (pop.col + 0.5f) * cell, y = boardTop + (pop.row + 0.5f) * cell;
            if (t < 0) {
                image(canvas, art.gem[pop.colour - 1], x - cell / 2, y - cell / 2, cell, cell, 255);
                continue;
            }
            if (!pop.burst) {
                pop.burst = true;
                shatter(x, y, pop.colour);
            }
            if (t >= 1) {
                popping.remove();
                continue;
            }
            float grow = t < 0.3f ? 1 + t : 1.3f * (1 - (t - 0.3f) / 0.7f);
            float size = cell * grow, halo = cell * (1.4f + t * 1.6f);
            image(canvas, art.glow, x - halo / 2, y - halo / 2, halo, halo, (int) (230 * (1 - t)));
            image(canvas, art.gem[pop.colour - 1], x - size / 2, y - size / 2, size, size, 255);
            image(canvas, art.flash, x - size / 2, y - size / 2, size, size, (int) (240 * (1 - t)));
        }

        if (ringStart > 0 && now - ringStart < 520) {
            float t = (now - ringStart) / 520f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(cell * 0.3f * (1 - t));
            paint.setColor(((int) (210 * (1 - t)) << 24) | 0x00FFFFFF);
            canvas.drawCircle(ringX, ringY, cell * (0.6f + 5.5f * (float) Math.sqrt(t)), paint);
            paint.setStyle(Paint.Style.FILL);
        }

        Iterator<Bit> flying = bits.iterator();
        while (flying.hasNext()) {
            Bit bit = flying.next();
            bit.life -= dt * bit.speed;
            if (bit.life <= 0 || bit.y > h + cell) {
                flying.remove();
                continue;
            }
            bit.x += bit.vx * dt;
            bit.y += bit.vy * dt;
            bit.vy += bit.gravity * dt;
            bit.angle += bit.spin * dt;
            float size = bit.size * (0.45f + 0.55f * bit.life);
            int alpha = (int) (255 * Math.min(1, bit.life * 1.8f));
            canvas.save();
            canvas.translate(bit.x, bit.y);
            canvas.rotate(bit.angle);
            image(canvas, bit.image, -size / 2, -size / 2, size, size, alpha);
            canvas.restore();
        }

        Iterator<Rise> rising = rises.iterator();
        while (rising.hasNext()) {
            Rise rise = rising.next();
            float t = (now - rise.at) / 900f;
            if (t >= 1) {
                rising.remove();
                continue;
            }
            int alpha = t < 0.65f ? 255 : (int) (255 * (1 - t) / 0.35f);
            float size = cell * 0.62f * Math.min(1, 0.6f + t * 3);
            float y = rise.y - t * cell * 1.4f;
            text(canvas, rise.text, rise.x, y, size, (alpha << 24) | 0x00FFF3A0);
            if (rise.combo != null) {
                float cx = Math.max(cell * 1.6f, Math.min(w - cell * 1.6f, rise.x));
                text(canvas, rise.combo, cx, y + cell * 0.66f, size * 0.8f, (alpha << 24) | 0x007BFFD4);
            }
        }
    }

    // A block breaks into crystal splinters and a few sparkles
    private void shatter(float x, float y, int colour) {
        if (bits.size() > 420) return;
        for (int i = 0; i < 9; i++) {
            Bit bit = new Bit();
            boolean sparkle = i >= 7;
            bit.image = sparkle ? art.spark : art.shard[colour - 1];
            double direction = random.nextDouble() * Math.PI * 2;
            float force = cell * (2 + random.nextFloat() * (sparkle ? 5 : 8));
            bit.x = x + (float) Math.cos(direction) * cell * 0.22f;
            bit.y = y + (float) Math.sin(direction) * cell * 0.22f;
            bit.vx = (float) Math.cos(direction) * force;
            bit.vy = (float) Math.sin(direction) * force - cell * 3.5f;
            bit.size = cell * (sparkle ? 0.45f : 0.24f + random.nextFloat() * 0.34f);
            bit.angle = random.nextFloat() * 360;
            bit.spin = sparkle ? 0 : (random.nextFloat() - 0.5f) * 1100;
            bit.gravity = sparkle ? cell * 3 : cell * 24;
            bit.speed = sparkle ? 1.8f : 1.15f;
            bits.add(bit);
        }
    }

    private void drawConfetti(Canvas canvas, long now) {
        if (confettiStart == 0 || now - confettiStart > 2600) return;
        long age = now - confettiStart;
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 70; i++) {
            float size = w * (0.013f + (i % 4) * 0.004f);
            float y = age * (0.45f + (i % 7) * 0.08f) * h / 2400f - (i * 53 % 500) * h / 2400f;
            float x = (i * 0.618f % 1f) * w + (float) Math.sin(age / 260.0 + i) * w * 0.025f;
            float flat = size * (0.25f + 0.75f * (float) Math.abs(Math.sin(age / 150.0 + i)));
            paint.setColor(CONFETTI[i % CONFETTI.length]);
            canvas.drawRect(x, y, x + size, y + flat, paint);
        }
    }

    // The praise word jumps out over the middle of the board and always fits the screen
    private void drawBanner(Canvas canvas, long now) {
        if (banner == null) return;
        long age = now - bannerStart;
        if (age > 1500) {
            banner = null;
            return;
        }
        float fit = Math.min(w * 0.9f / banner.getWidth(), cell * 1.75f / banner.getHeight());
        float grow = age < 260 ? overshoot(age / 260f) : 1 + 0.02f * (float) Math.sin(age / 90.0);
        float fade = age < 1150 ? 1 : (1500 - age) / 350f;
        float width = banner.getWidth() * fit * grow, height = banner.getHeight() * fit * grow;
        float cy = boardTop + cell * 3.4f - Math.max(0, age - 1150) / 350f * cell;
        image(canvas, art.glow, w / 2 - width * 0.7f, cy - height * 1.3f, width * 1.4f, height * 2.6f,
              (int) (110 * fade));
        image(canvas, banner, w / 2 - width / 2, cy - height / 2, width, height, (int) (255 * fade));
    }

    // ---------- Game over and level done ----------

    private void drawEnding(Canvas canvas, long now) {
        if (now < overStart) {
            float age = now - (overStart - 1900);
            float in = Math.min(1, age / 300f);
            float width = w * 0.88f, height = width * art.noSpace.getHeight() / art.noSpace.getWidth();
            float cy = boardTop + cell * 4;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(((int) (190 * in) << 24) | 0x0012083C);
            canvas.drawRect(0, cy - height, w, cy + height, paint);
            float grow = overshoot(in);
            image(canvas, art.noSpace, w / 2 - width * grow / 2, cy - height * grow / 2, width * grow,
                  height * grow, 255);
            return;
        }
        long age = now - overStart;
        dim(canvas, Math.min(1, age / 250f));
        boolean record = !puzzle.levelMode && puzzle.score > startBest;
        if (record && confettiStart < overStart) confettiStart = overStart;
        if (record && now - confettiStart > 2600) confettiStart = now;

        float usable = h - insetTop - insetBottom;
        float cw = w * 0.9f, ch = Math.min(usable * 0.64f, w * 1.3f);
        float pop = overshoot(Math.min(1, age / 420f));
        float cx = w / 2, top = insetTop + (usable - ch) / 2, cy = top + ch / 2;
        canvas.save();
        canvas.scale(0.7f + 0.3f * pop, 0.7f + 0.3f * pop, cx, cy);
        card(canvas, cx, cy, cw, ch);
        title(canvas, record ? art.newBest : art.gameOver, cx, top + ch * 0.11f, cw * 0.86f);
        text(canvas, "SCORE", cx, top + ch * 0.245f, ch * 0.045f, 0xFFB9C2FF);
        long counted = (long) (puzzle.score * Math.min(1f, Math.max(0, age - 250) / 900f));
        fittedText(canvas, String.valueOf(counted), cx, top + ch * 0.345f, ch * 0.14f, cw * 0.82f, GOLD);
        String cheer;
        if (puzzle.levelMode) {
            cheer = "Only " + puzzle.starsLeft + " left. You can do it!";
        } else {
            scorePill(canvas, top + ch * 0.465f, String.valueOf(prefs.getLong("top0", 0)), ch * 0.075f);
            if (record) cheer = "Amazing! You beat your record!";
            else if (puzzle.score * 4 >= startBest * 3) cheer = "So close! Only " + (startBest - puzzle.score + 10) + " more!";
            else cheer = (startBest - puzzle.score + 10) + " more to beat your record";
        }
        fittedText(canvas, cheer, cx, top + ch * (puzzle.levelMode ? 0.49f : 0.565f), ch * 0.047f, cw * 0.88f,
                   0xFF8CFFD0);
        canvas.restore();
        if (age > 900) {
            float beat = 1 + 0.035f * (float) Math.sin(age / 170.0);
            button(canvas, AGAIN, cx, top + ch * 0.71f, cw * 0.74f, ch * 0.13f, GREEN,
                   puzzle.levelMode ? "TRY AGAIN" : "PLAY AGAIN", art.restart, beat);
            button(canvas, LEAVE, cx, top + ch * 0.875f, cw * 0.74f, ch * 0.12f, PURPLE,
                   puzzle.levelMode ? "LEVELS" : "MENU", art.home, 1);
        }
    }

    private void drawLevelDone(Canvas canvas, long age) {
        dim(canvas, Math.min(1, age / 250f));
        if (confettiStart < wonAt) confettiStart = SystemClock.uptimeMillis();
        float usable = h - insetTop - insetBottom;
        float cw = w * 0.9f, ch = Math.min(usable * 0.6f, w * 1.2f);
        float cx = w / 2, top = insetTop + (usable - ch) / 2, cy = top + ch / 2;
        float pop = overshoot(Math.min(1, age / 420f));
        canvas.save();
        canvas.scale(0.7f + 0.3f * pop, 0.7f + 0.3f * pop, cx, cy);
        card(canvas, cx, cy, cw, ch);
        title(canvas, art.levelDone, cx, top + ch * 0.13f, cw * 0.86f);
        for (int i = 0; i < 3; i++) {
            float size = cw * (i == 1 ? 0.3f : 0.24f);
            float x = cx + (i - 1) * cw * 0.29f, y = top + ch * (i == 1 ? 0.34f : 0.37f);
            image(canvas, art.starOff, x - size / 2, y - size / 2, size, size, 255);
            long mine = age - 450 - i * 320;
            if (i < earned && mine > 0) {
                if (starsShown <= i) {
                    starsShown = i + 1;
                    audio.play(Audio.PICK, 1f, 1 + i * 0.25f);
                    audio.buzz(30, 160);
                }
                float s = size * overshoot(Math.min(1, mine / 300f));
                image(canvas, art.glow, x - size, y - size, size * 2, size * 2, 120);
                image(canvas, art.starOn, x - s / 2, y - s / 2, s, s, 255);
            }
        }
        text(canvas, "SCORE " + puzzle.score, cx, top + ch * 0.54f, ch * 0.065f, GOLD);
        canvas.restore();
        if (age > 900) {
            float beat = 1 + 0.035f * (float) Math.sin(age / 170.0);
            button(canvas, AGAIN, cx, top + ch * 0.69f, cw * 0.74f, ch * 0.14f, GREEN,
                   puzzle.level < Puzzle.LEVELS ? "NEXT LEVEL" : "ALL DONE!", null, beat);
            button(canvas, LEAVE, cx, top + ch * 0.86f, cw * 0.74f, ch * 0.125f, PURPLE, "LEVELS", art.home, 1);
        }
    }

    // ---------- Settings ----------

    private void drawSettings(Canvas canvas, long now, float dt) {
        buttons.clear();   // nothing behind the box can be touched
        if (settingsSince == 0) settingsSince = now;
        float in = Math.min(1, (now - settingsSince) / 260f);
        dim(canvas, in);
        float usable = h - insetTop - insetBottom;
        boolean playing = screen == PLAY;
        float cw = w * 0.88f, row = Math.min(usable * 0.09f, w * 0.18f);
        float ch = row * (playing ? 6.0f : 4.7f);
        float cx = w / 2, cy = insetTop + usable / 2, top = cy - ch / 2;
        float scale = 0.8f + 0.2f * overshoot(in);
        canvas.save();
        canvas.scale(scale, scale, cx, cy);
        card(canvas, cx, cy, cw, ch);
        text(canvas, "SETTINGS", cx, top + row * 0.65f, row * 0.62f, 0xFFFFFFFF);
        iconButton(canvas, CLOSE, cx + cw / 2 - row * 0.2f, top + row * 0.1f, row * 0.72f, art.close, 0xFFFF3D5E);

        Bitmap[] icons = {art.music, art.sound, art.vibe};
        String[] names = {"Music", "Sound", "Vibration"};
        boolean[] on = {audio.musicOn, audio.soundOn, audio.buzzOn};
        for (int i = 0; i < 3; i++) {
            float y = top + row * (1.85f + i * 1.12f);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x33000028);
            rect.set(cx - cw * 0.44f, y - row * 0.48f, cx + cw * 0.44f, y + row * 0.48f);
            canvas.drawRoundRect(rect, row * 0.3f, row * 0.3f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2);
            paint.setColor(0x40FFFFFF);
            canvas.drawRoundRect(rect, row * 0.3f, row * 0.3f, paint);
            paint.setStyle(Paint.Style.FILL);
            float d = row * 0.6f;
            image(canvas, icons[i], cx - cw * 0.39f, y - d / 2, d, d, 255);
            text(canvas, names[i], cx - cw * 0.08f, y, row * 0.42f, 0xFFFFFFFF);
            knob[i] += ((on[i] ? 1 : 0) - knob[i]) * Math.min(1, dt * 16);
            toggle(canvas, cx + cw * 0.29f, y, row * 1.15f, row * 0.56f, on[i], knob[i]);
            buttons.add(new Button(MUSIC + i, cx, y, cw * 0.88f, row * 1.05f));
        }
        if (playing) {
            float y = top + row * 5.22f;
            button(canvas, RESTART, cx - cw * 0.225f, y, cw * 0.41f, row * 0.88f, ORANGE, "RESTART", null, 1);
            button(canvas, HOME, cx + cw * 0.225f, y, cw * 0.41f, row * 0.88f, PURPLE, "HOME", null, 1);
        }
        canvas.restore();
    }

    private void toggle(Canvas canvas, float cx, float cy, float width, float height, boolean on, float at) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(on ? GREEN : 0xFF55527A);
        rect.set(cx - width / 2, cy - height / 2, cx + width / 2, cy + height / 2);
        canvas.drawRoundRect(rect, height / 2, height / 2, paint);
        float x = cx - width / 2 + height / 2 + (width - height) * at;
        paint.setColor(0x50000020);
        canvas.drawCircle(x, cy + height * 0.07f, height * 0.46f, paint);
        paint.setColor(0xFFFFFFFF);
        canvas.drawCircle(x, cy, height * 0.44f, paint);
    }

    // ---------- Small building blocks ----------

    private void image(Canvas canvas, Bitmap bitmap, float x, float y, float width, float height, int alpha) {
        picture.setAlpha(Math.max(0, Math.min(255, alpha)));
        rect.set(x, y, x + width, y + height);
        canvas.drawBitmap(bitmap, null, rect, picture);
    }

    // Text centred on (x, y) with a dark edge so that it reads on any colour
    private void text(Canvas canvas, String value, float x, float y, float size, int colour) {
        paint.setTextSize(size);
        float base = y + size * 0.35f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(size * 0.16f);
        paint.setColor((colour & 0xFF000000) | 0x001C0E52);
        canvas.drawText(value, x, base + size * 0.04f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(colour);
        canvas.drawText(value, x, base, paint);
    }

    private void fittedText(Canvas canvas, String value, float x, float y, float size, float room, int colour) {
        paint.setTextSize(size);
        float wide = paint.measureText(value);
        text(canvas, value, x, y, wide > room ? size * room / wide : size, colour);
    }

    private void title(Canvas canvas, Bitmap word, float cx, float cy, float width) {
        float height = width * word.getHeight() / word.getWidth();
        float limit = width * 0.24f;
        if (height > limit) {
            width *= limit / height;
            height = limit;
        }
        image(canvas, word, cx - width / 2, cy - height / 2, width, height, 255);
    }

    private void dim(Canvas canvas, float amount) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(((int) (200 * Math.max(0, amount)) << 24) | 0x000B0630);
        canvas.drawRect(0, 0, w, h, paint);
    }

    // A vertical colour blend for a shape of the given height that starts at y = 0
    private LinearGradient blend(int from, int to, float height) {
        long key = ((long) (from ^ (to * 31)) << 20) ^ (long) height;
        LinearGradient gradient = gradients.get(key);
        if (gradient == null) {
            gradient = new LinearGradient(0, 0, 0, height, from, to, Shader.TileMode.CLAMP);
            gradients.put(key, gradient);
        }
        return gradient;
    }

    private void card(Canvas canvas, float cx, float cy, float width, float height) {
        float corner = width * 0.075f, edge = width * 0.018f;
        canvas.save();
        canvas.translate(cx - width / 2, cy - height / 2);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x70000018);
        rect.set(0, edge * 2, width, height + edge * 2);
        canvas.drawRoundRect(rect, corner, corner, paint);
        paint.setColor(0xFFFFFFFF);
        paint.setShader(blend(0xFFB9C8FF, 0xFF6A50D8, height));
        rect.set(0, 0, width, height);
        canvas.drawRoundRect(rect, corner, corner, paint);
        paint.setShader(blend(0xFF4535A8, 0xFF21175E, height));
        rect.set(edge, edge, width - edge, height - edge);
        canvas.drawRoundRect(rect, corner - edge, corner - edge, paint);
        paint.setShader(null);
        canvas.restore();
    }

    private void pill(Canvas canvas, float cx, float cy, float width, float height) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x70100850);
        rect.set(cx - width / 2, cy - height / 2, cx + width / 2, cy + height / 2);
        canvas.drawRoundRect(rect, height / 2, height / 2, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(height * 0.05f);
        paint.setColor(0x80A9B6FF);
        canvas.drawRoundRect(rect, height / 2, height / 2, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    // Fills up as this game gets nearer to the best score
    private void recordBar(Canvas canvas, float cy, float part) {
        float width = w * 0.3f, height = bar * 0.11f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x60100850);
        rect.set(w / 2 - width / 2, cy - height / 2, w / 2 + width / 2, cy + height / 2);
        canvas.drawRoundRect(rect, height / 2, height / 2, paint);
        if (part <= 0) return;
        paint.setColor(part >= 1 ? 0xFF6CFFB0 : GOLD);
        rect.set(w / 2 - width / 2, cy - height / 2, w / 2 - width / 2 + Math.max(height, width * part),
                 cy + height / 2);
        canvas.drawRoundRect(rect, height / 2, height / 2, paint);
    }

    // The best score with its crown
    private void scorePill(Canvas canvas, float cy, String value, float height) {
        paint.setTextSize(height * 0.66f);
        float width = paint.measureText(value) + height * 2.1f;
        pill(canvas, w / 2, cy, width, height);
        float icon = height * 0.95f;
        image(canvas, art.crown, w / 2 - width / 2 + height * 0.25f, cy - icon / 2, icon, icon, 255);
        text(canvas, value, w / 2 + height * 0.45f, cy, height * 0.66f, GOLD);
    }

    private void button(Canvas canvas, int id, float cx, float cy, float width, float height, int colour,
                        String label, Bitmap icon, float grow) {
        buttons.add(new Button(id, cx, cy, width, height * 1.1f));
        float press = pressed == id ? 0.94f : grow;
        width *= press;
        height *= press;
        float corner = height * 0.34f, drop = pressed == id ? height * 0.04f : height * 0.1f;
        canvas.save();
        canvas.translate(cx - width / 2, cy - height / 2 + (pressed == id ? height * 0.06f : 0));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x60000020);
        rect.set(0, drop * 1.7f, width, height + drop * 1.7f);
        canvas.drawRoundRect(rect, corner, corner, paint);
        paint.setColor(darker(colour, 0.6f));
        rect.set(0, drop, width, height + drop);
        canvas.drawRoundRect(rect, corner, corner, paint);
        paint.setColor(0xFFFFFFFF);
        paint.setShader(blend(lighter(colour, 0.35f), darker(colour, 0.93f), height));
        rect.set(0, 0, width, height);
        canvas.drawRoundRect(rect, corner, corner, paint);
        paint.setShader(null);
        paint.setColor(0x38FFFFFF);
        rect.set(width * 0.04f, height * 0.08f, width * 0.96f, height * 0.44f);
        canvas.drawRoundRect(rect, corner * 0.7f, corner * 0.7f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(height * 0.035f);
        paint.setColor(0x90FFFFFF);
        rect.set(2, 2, width - 2, height - 2);
        canvas.drawRoundRect(rect, corner, corner, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.restore();

        float size = height * 0.5f;
        paint.setTextSize(size);
        float wide = paint.measureText(label), mark = icon == null ? 0 : height * 0.62f;
        float room = width * 0.86f - mark;
        if (wide > room) {
            size *= room / wide;
            wide = room;
        }
        float middle = cy + (pressed == id ? height * 0.06f : 0);
        if (icon != null) {
            image(canvas, icon, cx - (wide + mark) / 2 - height * 0.04f, middle - mark / 2, mark, mark, 255);
        }
        text(canvas, label, cx + mark / 2 + height * 0.03f, middle, size, 0xFFFFFFFF);
    }

    // A square button with a picture, in its own bright box
    private void iconButton(Canvas canvas, int id, float cx, float cy, float size, Bitmap icon, int colour) {
        button(canvas, id, cx, cy, size, size, colour, "", null, 1);
        float d = size * (pressed == id ? 0.6f : 0.66f);
        image(canvas, icon, cx - d / 2, cy - d / 2 + (pressed == id ? size * 0.05f : 0), d, d, 255);
    }

    private static int lighter(int colour, float amount) {
        int r = (colour >> 16) & 255, g = (colour >> 8) & 255, b = colour & 255;
        return 0xFF000000 | ((int) (r + (255 - r) * amount) << 16) | ((int) (g + (255 - g) * amount) << 8)
                | (int) (b + (255 - b) * amount);
    }

    private static int darker(int colour, float factor) {
        int r = (colour >> 16) & 255, g = (colour >> 8) & 255, b = colour & 255;
        return 0xFF000000 | ((int) (r * factor) << 16) | ((int) (g * factor) << 8) | (int) (b * factor);
    }

    // Grows a little past full size, then settles
    private static float overshoot(float t) {
        float u = t - 1;
        return 1 + 2.7f * u * u * u + 1.7f * u * u;
    }

    private static int width(int[][] p) {
        int max = 0;
        for (int[] b : p) max = Math.max(max, b[1] + 1);
        return max;
    }

    private static int height(int[][] p) {
        int max = 0;
        for (int[] b : p) max = Math.max(max, b[0] + 1);
        return max;
    }

    // ---------- Touch ----------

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
        int[] before = spot;
        spot = null;
        float closest = 0.72f * 0.72f;
        for (int r = 0; r < N; r++) {
            for (int c = 0; c < N; c++) {
                float d = (r - row) * (r - row) + (c - col) * (c - col);
                if (d < closest && puzzle.fits(p, r, c)) {
                    closest = d;
                    spot = new int[]{r, c};
                }
            }
        }
        boolean same = before == null ? spot == null
                : spot != null && before[0] == spot[0] && before[1] == spot[1];
        if (same) return;
        long now = SystemClock.uptimeMillis();
        if (before != null && now - spotSince >= 120) {
            settled = before;
            leftSettled = now;
        }
        spotSince = now;
    }

    // A lifting fingertip rolls, which can push the piece one square over at the very
    // last moment. Such a late slip is undone.
    private void undoLiftSlip() {
        if (settled == null || SystemClock.uptimeMillis() - leftSettled > 90) return;
        if (spot != null && (Math.abs(spot[0] - settled[0]) > 1 || Math.abs(spot[1] - settled[1]) > 1)) return;
        if (puzzle.fits(puzzle.shape(dragging), settled[0], settled[1])) spot = settled;
    }

    // Places the piece on the shadow that was on screen, not where the lifting finger slid to
    private void drop() {
        int slot = dragging;
        if (puzzle.shape(slot) == null) {
            dragging = -1;
            return;
        }
        undoLiftSlip();
        int[] at = spot;
        dragging = -1;
        spot = null;
        if (at != null) {
            place(slot, at[0], at[1]);
        } else {
            returning = slot;
            returnX = dragLeft(puzzle.shape(slot));
            returnY = dragTop(puzzle.shape(slot));
            returnStart = SystemClock.uptimeMillis();
        }
    }

    private int buttonAt(float x, float y) {
        for (int i = buttons.size() - 1; i >= 0; i--) {
            if (buttons.get(i).contains(x, y)) return buttons.get(i).id;
        }
        return NONE;
    }

    private void touchDown() {
        pressed = buttonAt(dragX, dragY);
        if (pressed != NONE || screen != PLAY || settingsOpen || puzzle.over || puzzle.won) return;
        if (dragY < trayTop - cell * 0.4f || dragY > trayTop + cell * 2.8f) return;
        int slot = Math.max(0, Math.min(2, (int) (dragX / (w / 3f))));
        if (puzzle.shape(slot) == null) return;
        dragging = slot;
        returning = -1;
        spot = null;
        settled = null;
        liftStart = SystemClock.uptimeMillis();
        audio.play(Audio.PICK);
        audio.buzz(14, 70);
    }

    private void touchUp() {
        if (dragging >= 0) {
            drop();
        } else if (pressed != NONE && buttonAt(dragX, dragY) == pressed) {
            act(pressed);
        }
        pressed = NONE;
    }

    private void act(int id) {
        audio.play(Audio.PICK, 0.7f, 0.8f);
        audio.buzz(10, 70);
        if (id >= LEVEL) {
            if (id - LEVEL <= unlocked()) startLevel(id - LEVEL);
            return;
        }
        switch (id) {
            case BACK:
                back();
                break;
            case GEAR:
                settingsOpen = true;
                break;
            case CLOSE:
                settingsOpen = false;
                break;
            case CONTINUE:
                resume();
                break;
            case CLASSIC:
                startClassic();
                break;
            case LEVELS:
                screen = MAP;
                break;
            case SWAP:
                if (puzzle.swap()) afterTurn();
                break;
            case AGAIN:
                if (puzzle.won) {
                    if (puzzle.level < Puzzle.LEVELS) startLevel(puzzle.level + 1);
                    else leave(MAP);
                } else if (puzzle.levelMode) {
                    startLevel(puzzle.level);
                } else {
                    startClassic();
                }
                break;
            case LEAVE:
                leave(puzzle.levelMode ? MAP : MENU);
                break;
            case HOME:
                leave(MENU);
                break;
            case RESTART:
                if (puzzle.levelMode) startLevel(puzzle.level);
                else startClassic();
                break;
            case MUSIC:
                audio.musicOn = !audio.musicOn;
                saveSettings();
                break;
            case SOUND:
                audio.soundOn = !audio.soundOn;
                saveSettings();
                audio.play(Audio.PICK);
                break;
            case VIBRATION:
                audio.buzzOn = !audio.buzzOn;
                saveSettings();
                audio.buzz(60, 200);
                break;
        }
    }

    private void saveSettings() {
        prefs.edit().putInt("music", audio.musicOn ? 1 : 0).putInt("sound", audio.soundOn ? 1 : 0)
                .putInt("buzz", audio.buzzOn ? 1 : 0).apply();
        audio.updateMusic();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action != MotionEvent.ACTION_DOWN && e.getPointerId(0) != finger) return true;
        if (action == MotionEvent.ACTION_DOWN) finger = e.getPointerId(0);
        dragX = e.getX();
        dragY = e.getY();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                touchDown();
                break;
            case MotionEvent.ACTION_MOVE:
                if (dragging >= 0 && puzzle.shape(dragging) != null) aim(puzzle.shape(dragging));
                break;
            case MotionEvent.ACTION_UP:
                touchUp();
                break;
            case MotionEvent.ACTION_POINTER_UP:
                // The dragging finger lifted while another one is still down
                if (e.getActionIndex() == 0) touchUp();
                break;
            case MotionEvent.ACTION_CANCEL:
                dragging = -1;
                spot = null;
                pressed = NONE;
                break;
        }
        invalidate();
        return true;
    }

    // ---------- For automatic testing only ----------

    // These lines are written only after: adb shell setprop log.tag.BlasterTest DEBUG
    private void logState() {
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(TAG, "state over=" + puzzle.over + " won=" + puzzle.won + " game=" + puzzle.save());
        }
    }

    private void logSpeed(long nanos) {
        drawTime += nanos;
        slowestDraw = Math.max(slowestDraw, nanos);
        if (++drawn < 120) return;
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(TAG, "speed average=" + drawTime / drawn / 100000 / 10f + "ms slowest=" + slowestDraw / 1000000 + "ms");
        }
        drawTime = slowestDraw = 0;
        drawn = 0;
    }

    private void logButtons() {
        if (!Log.isLoggable(TAG, Log.DEBUG)) return;
        StringBuilder out = new StringBuilder("ui screen=" + screen + " cell=" + cell + " left=" + boardLeft
                + " top=" + boardTop + " tray=" + trayTop + " width=" + (int) w);
        for (Button b : buttons) {
            out.append(' ').append(b.id).append(':').append((int) ((b.left + b.right) / 2))
               .append(',').append((int) ((b.top + b.bottom) / 2));
        }
        String line = out.toString();
        if (!line.equals(lastLogged)) {
            lastLogged = line;
            Log.d(TAG, line);
        }
    }
}
